package city.aegis;

import static city.aegis.CityModels.*;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.Set;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

@Repository
public class CityRepository {
    private static final RowMapper<Asset> ASSET_ROW_MAPPER = (rs, row) -> new Asset(
        rs.getString("asset_id"),
        rs.getString("name"),
        rs.getString("department"),
        rs.getString("ward"),
        rs.getString("asset_type"),
        rs.getString("status"),
        rs.getString("reading"),
        rs.getTimestamp("updated_at").toInstant().toString(),
        rs.getInt("health")
    );

    private static final RowMapper<Alert> ALERT_ROW_MAPPER = (rs, row) -> new Alert(
        rs.getString("alert_id"),
        rs.getString("title"),
        rs.getString("department"),
        rs.getString("ward"),
        rs.getString("severity"),
        rs.getString("status"),
        rs.getTimestamp("event_time").toInstant().toString(),
        rs.getString("asset_id"),
        rs.getString("owner")
    );

    private static final RowMapper<WorkOrder> WORK_ORDER_ROW_MAPPER = (rs, row) -> new WorkOrder(
        rs.getString("work_order_id"),
        rs.getString("title"),
        rs.getString("asset_id"),
        rs.getString("ward"),
        rs.getString("priority"),
        rs.getString("status"),
        rs.getString("assignee"),
        rs.getString("due")
    );

    private static final RowMapper<Approval> APPROVAL_ROW_MAPPER = (rs, row) -> new Approval(
        rs.getString("approval_id"),
        rs.getString("command"),
        rs.getString("asset_id"),
        rs.getString("requested_by"),
        rs.getTimestamp("requested_at").toInstant().toString(),
        rs.getString("request_reason"),
        rs.getString("risk"),
        rs.getString("status"),
        rs.getString("decided_by"),
        rs.getTimestamp("decided_at") == null ? null : rs.getTimestamp("decided_at").toInstant().toString()
    );

    private final JdbcTemplate jdbc;
    private final CityOutbox outbox;

    public CityRepository(JdbcTemplate jdbc, CityOutbox outbox) {
        this.jdbc = jdbc;
        this.outbox = outbox;
    }

    public List<Asset> assets() {
        return jdbc.query("select * from city_assets order by asset_id", ASSET_ROW_MAPPER);
    }
    public List<Asset> assetsPage(String after,int limit) {
        return after == null ? jdbc.query("select * from city_assets order by asset_id fetch first ? rows only",ASSET_ROW_MAPPER,limit)
            : jdbc.query("select * from city_assets where asset_id>? order by asset_id fetch first ? rows only",ASSET_ROW_MAPPER,after,limit);
    }

    public Asset asset(String id) {
        return jdbc.query("select * from city_assets where asset_id = ?", ASSET_ROW_MAPPER, id)
            .stream()
            .findFirst()
            .orElse(null);
    }

    public List<TelemetryPoint> telemetryHistory(String assetId, int limit) {
        List<TelemetryPoint> points = jdbc.query(
            "select observed_at, reading_value, reading_unit from "
                + "(select observed_at, reading_value, reading_unit from sensor_events "
                + "where asset_id=? and reading_value is not null order by observed_at desc) "
                + "where rownum <= ?",
            (rs, row) -> new TelemetryPoint(
                rs.getTimestamp("observed_at").toInstant(),
                rs.getDouble("reading_value"),
                rs.getString("reading_unit")
            ), assetId, limit
        );
        Collections.reverse(points);
        return points;
    }

    public int updateAsset(String id, Asset asset) {
        return jdbc.update(
            "update city_assets set name=?, department=?, ward=?, asset_type=?, status=?, "
                + "reading=?, updated_at=?, health=? where asset_id=?",
            asset.name(),
            asset.department(),
            asset.ward(),
            asset.type(),
            asset.status(),
            asset.reading(),
            Timestamp.from(Instant.now()),
            asset.health(),
            id
        );
    }

    public record TelemetryPoint(Instant observedAt, double value, String unit) {}

    public List<Alert> alerts() {
        return jdbc.query("select * from city_alerts order by alert_id desc", ALERT_ROW_MAPPER);
    }
    public List<Alert> alertsPage(String after,int limit) {
        return after == null ? jdbc.query("select * from city_alerts order by alert_id desc fetch first ? rows only",ALERT_ROW_MAPPER,limit)
            : jdbc.query("select * from city_alerts where alert_id<? order by alert_id desc fetch first ? rows only",ALERT_ROW_MAPPER,after,limit);
    }

    public List<WorkOrder> workOrders() {
        return jdbc.query("select * from work_orders order by work_order_id desc", WORK_ORDER_ROW_MAPPER);
    }

    public List<Approval> approvals() {
        return jdbc.query(
            "select * from command_approvals order by requested_at desc",
            APPROVAL_ROW_MAPPER
        );
    }

    public long count(String table) {
        String safeTable = switch (table) {
            case "city_assets", "city_alerts", "work_orders", "command_approvals",
                 "sensor_events", "sensor_dead_letters" -> table;
            default -> throw new IllegalArgumentException("Unsupported table");
        };
        return jdbc.queryForObject("select count(*) from " + safeTable, Long.class);
    }

    @Transactional
    public Approval requestCommand(String assetId, CommandRequest request) {
        String id = "APR-" + UUID.randomUUID().toString().substring(0, 8).toUpperCase();
        String requestedBy = request.requestedBy() == null || request.requestedBy().isBlank()
            ? "Local operator"
            : request.requestedBy();
        Instant requestedAt=Instant.now();
        jdbc.update(
            "insert into command_approvals "
                + "(approval_id, command, asset_id, requested_by, requested_at, request_reason, risk, status) "
                + "values (?, ?, ?, ?, ?, ?, ?, ?)",
            id,
            request.command(),
            assetId,
            requestedBy,
            Timestamp.from(requestedAt),
            request.reason(),
            "Medium",
            "Pending"
        );
        Approval approval=new Approval(id,request.command(),assetId,requestedBy,requestedAt.toString(),
            request.reason(),"Medium","Pending");
        outbox.enqueue(outbox.operationsTopic(),id,Map.of("eventType","approval-created","approval",approval));
        return approval;
    }

    private record LockedAsset(Asset asset,Instant observed) {}

    @Transactional
    public BatchIngestionService.Result acceptBatch(List<SensorEvent> input,List<BatchIngestionService.Rejection> invalid) {
        List<BatchIngestionService.Rejection> rejected=new ArrayList<>(invalid);
        if(input.isEmpty()) {
            recordRejections(rejected);
            return new BatchIngestionService.Result(new BatchIngestionService.Counts(0,0,rejected.size()),Set.of());
        }
        String[] assetIds=input.stream().map(SensorEvent::assetId).distinct().sorted().toArray(String[]::new);
        String placeholders=String.join(",",Collections.nCopies(assetIds.length,"?"));
        List<LockedAsset> locked=jdbc.query(
            "select * from city_assets where asset_id in ("+placeholders+") order by asset_id for update",
            (rs,n)->new LockedAsset(ASSET_ROW_MAPPER.mapRow(rs,n),
                rs.getTimestamp("last_observed_at")==null?null:rs.getTimestamp("last_observed_at").toInstant()),
            (Object[])assetIds);
        Map<String,Asset> snapshots=new HashMap<>();
        Map<String,Instant> times=new HashMap<>();
        for(var row:locked) { snapshots.put(row.asset().id(),row.asset()); times.put(row.asset().id(),row.observed()); }
        String[] eventIds=input.stream().map(SensorEvent::eventId).distinct().toArray(String[]::new);
        Set<String> existing=new HashSet<>(jdbc.query(
            "select event_id from sensor_events where event_id in ("+String.join(",",Collections.nCopies(eventIds.length,"?"))+")",
            (rs,n)->rs.getString(1),(Object[])eventIds));
        Map<String,SensorEvent> accepted=new LinkedHashMap<>();
        int duplicates=0;
        for(var e:input) {
            if(!snapshots.containsKey(e.assetId())) {
                rejected.add(new BatchIngestionService.Rejection(e.eventId(),e.assetId(),"Unknown asset"));
            } else if(existing.contains(e.eventId()) || accepted.putIfAbsent(e.eventId(),e)!=null) duplicates++;
        }
        List<SensorEvent> ordered=accepted.values().stream()
            .sorted(java.util.Comparator.comparing(SensorEvent::observedAt).thenComparing(SensorEvent::eventId)).toList();
        if(!ordered.isEmpty()) jdbc.batchUpdate(
            "insert into sensor_events(event_id,asset_id,reading,reading_value,reading_unit,operational_status,observed_at,received_at,department_code) "
            +"values(?,?,?,?,?,?,?,?,?)",ordered.stream().map(e->new Object[]{e.eventId(),e.assetId(),
                formatReading(e),e.value(),e.unit(),e.status(),Timestamp.from(e.observedAt()),Timestamp.from(Instant.now()),
                e.assetId().substring(0,2)}).toList());
        Map<String,SensorEvent> latest=new HashMap<>();
        Set<String> received=new HashSet<>();
        for(var e:ordered) {
            received.add(e.assetId());
            Asset old=snapshots.get(e.assetId());
            Instant last=times.get(e.assetId());
            if(last==null || !e.observedAt().isBefore(last)) {
                String status=assetStatus(e.status());
                if(!old.status().equals(status)) updateTelemetryAlert(old,status);
                snapshots.put(e.assetId(),new Asset(old.id(),old.name(),old.department(),old.ward(),old.type(),
                    status,formatReading(e),old.updatedAt(),healthFor(status)));
                times.put(e.assetId(),e.observedAt());
                latest.put(e.assetId(),e);
            }
            outbox.enqueue(outbox.telemetryTopic(),e.eventId(),e);
        }
        if(!latest.isEmpty()) jdbc.batchUpdate(
            "update city_assets set reading=?,status=?,health=?,last_observed_at=?,updated_at=systimestamp,last_received_at=systimestamp where asset_id=?",
            latest.values().stream().map(e->new Object[]{formatReading(e),assetStatus(e.status()),healthFor(assetStatus(e.status())),
                Timestamp.from(e.observedAt()),e.assetId()}).toList());
        var lateOnly=received.stream().filter(id->!latest.containsKey(id)).toList();
        if(!lateOnly.isEmpty()) jdbc.batchUpdate("update city_assets set last_received_at=systimestamp where asset_id=?",
            lateOnly.stream().map(id->new Object[]{id}).toList());
        recordRejections(rejected);
        return new BatchIngestionService.Result(new BatchIngestionService.Counts(ordered.size(),duplicates,rejected.size()),received);
    }
    private static String formatReading(SensorEvent e) {
        return String.format(java.util.Locale.ROOT,"%.2f %s",e.value(),e.unit());
    }
    private static String assetStatus(String status) {
        return switch(status.toUpperCase(java.util.Locale.ROOT)) {
            case "NORMAL" -> "Operational"; case "WARNING" -> "Warning"; default -> "Critical";
        };
    }
    private static int healthFor(String status) {
        return switch(status) { case "Operational" -> 95; case "Warning" -> 65; default -> 30; };
    }
    @Transactional
    public void recordRejections(List<BatchIngestionService.Rejection> rejected) {
        if(rejected.isEmpty()) return;
        jdbc.batchUpdate("insert into sensor_dead_letters(dead_letter_id,event_id,asset_id,reason,received_at) values(?,?,?,?,systimestamp)",
            rejected.stream().map(r->new Object[]{UUID.randomUUID().toString(),r.eventId(),r.assetId(),r.reason()}).toList());
    }

    @Transactional
    public Map<String, Object> accept(SensorEvent event) {
        if (event.eventId() == null || event.eventId().isBlank()
            || event.assetId() == null || event.assetId().isBlank()
            || !Double.isFinite(event.value())
            || event.unit() == null || event.unit().isBlank() || event.unit().length() > 24
            || event.status() == null || !java.util.Set.of("NORMAL", "WARNING", "CRITICAL").contains(event.status().toUpperCase(java.util.Locale.ROOT))
            || event.observedAt() == null) {
            deadLetter(event, "eventId, assetId, finite value, unit, status and observedAt are required");
            return Map.of("status", "dead-lettered", "reason", "invalid event");
        }

        List<Asset> locked=jdbc.query("select * from city_assets where asset_id=? for update",ASSET_ROW_MAPPER,event.assetId());
        if (locked.isEmpty()) {
            deadLetter(event, "unknown asset");
            return Map.of("status", "dead-lettered", "reason", "unknown asset");
        }

        try {
            jdbc.update(
                "insert into sensor_events "
                    + "(event_id, asset_id, reading, reading_value, reading_unit, operational_status, observed_at, received_at, department_code) values (?, ?, ?, ?, ?, ?, ?, ?, ?)",
                event.eventId(),
                event.assetId(),
                String.format(java.util.Locale.ROOT, "%.2f %s", event.value(), event.unit()),
                event.value(),
                event.unit(),
                event.status(),
                Timestamp.from(event.observedAt()),
                Timestamp.from(Instant.now()),
                event.assetId().substring(0, 2)
            );
        } catch (DuplicateKeyException duplicate) {
            return Map.of("status", "duplicate", "eventId", event.eventId());
        }

        String assetStatus = switch (event.status().toUpperCase(java.util.Locale.ROOT)) {
            case "NORMAL" -> "Operational";
            case "WARNING" -> "Warning";
            case "CRITICAL" -> "Critical";
            default -> event.status();
        };
        // Serialize snapshot transitions for this asset across API instances.
        Asset current = locked.getFirst();
        Timestamp last = jdbc.queryForObject("select last_observed_at from city_assets where asset_id=?",
            Timestamp.class, event.assetId());
        jdbc.update("update city_assets set last_received_at=systimestamp where asset_id=?",event.assetId());
        if (last == null || !event.observedAt().isBefore(last.toInstant())) {
            int health = switch (assetStatus) { case "Operational" -> 95; case "Warning" -> 65; default -> 30; };
            jdbc.update("update city_assets set reading=?, status=?, updated_at=systimestamp, health=?, last_observed_at=? where asset_id=?",
                String.format(java.util.Locale.ROOT, "%.2f %s", event.value(), event.unit()),
                assetStatus, health, Timestamp.from(event.observedAt()), event.assetId());
            if (!current.status().equals(assetStatus)) updateTelemetryAlert(current, assetStatus);
        }
        outbox.enqueue(outbox.telemetryTopic(), event.eventId(), event);
        return Map.of("status", "accepted", "eventId", event.eventId());
    }

    private void updateTelemetryAlert(Asset asset, String status) {
        jdbc.update("update city_alerts set status='Resolved', resolved_at=systimestamp "
            + "where asset_id=? and alert_id like 'TEL-%' and status='Open'", asset.id());
        if (!status.equals("Operational")) {
            String id="TEL-"+UUID.randomUUID().toString().substring(0, 8).toUpperCase(java.util.Locale.ROOT);
            String severity=status.equals("Critical") ? "critical" : status.equals("Offline") ? "offline" : "warning";
            jdbc.update("insert into city_alerts(alert_id,title,department,ward,severity,status,event_time,asset_id) "
                + "values(?,?,?,?,?,'Open',systimestamp,?)", id, asset.name()+" reported "+status,
                asset.department(), asset.ward(), severity, asset.id());
        }
        outbox.enqueue(outbox.operationsTopic(), asset.id(),
            Map.of("eventType","asset-status-changed","assetId",asset.id(),"status",status));
    }

    @Transactional
    public List<String> markOffline(Instant cutoff) {
        List<Asset> stale=jdbc.query(
            "select * from city_assets where status <> 'Offline' and coalesce(last_received_at,updated_at) < ? "
            + "for update skip locked", ASSET_ROW_MAPPER, Timestamp.from(cutoff));
        for (Asset asset:stale) {
            jdbc.update("update city_assets set status='Offline',health=0,updated_at=systimestamp where asset_id=?",asset.id());
            updateTelemetryAlert(asset,"Offline");
        }
        return stale.stream().map(Asset::id).toList();
    }

    @Transactional
    public Approval decide(String id, String status, String actor) {
        int changed=jdbc.update("update command_approvals set status=?, decided_by=?, decided_at=systimestamp "
            + "where approval_id=? and status='Pending'", status, actor, id);
        if (changed == 0) {
            boolean exists=jdbc.queryForObject("select count(*) from command_approvals where approval_id=?", Integer.class, id)>0;
            throw new org.springframework.web.server.ResponseStatusException(
                exists ? org.springframework.http.HttpStatus.CONFLICT : org.springframework.http.HttpStatus.NOT_FOUND);
        }
        Approval approval=jdbc.queryForObject("select * from command_approvals where approval_id=?", APPROVAL_ROW_MAPPER, id);
        outbox.enqueue(outbox.operationsTopic(), id, Map.of("eventType","approval-decided","approval",approval));
        return approval;
    }

    private void deadLetter(SensorEvent event, String reason) {
        String eventId = event.eventId() == null ? "" : event.eventId();
        String assetId = event.assetId() == null ? "" : event.assetId();
        jdbc.update(
            "insert into sensor_dead_letters "
                + "(dead_letter_id, event_id, asset_id, reason, received_at) values (?, ?, ?, ?, ?)",
            UUID.randomUUID().toString(),
            eventId,
            assetId,
            reason,
            Timestamp.from(Instant.now())
        );
    }

    public List<Map<String, Object>> deadLetters() {
        return jdbc.query(
            "select dead_letter_id, event_id, asset_id, reason, received_at "
                + "from sensor_dead_letters order by received_at desc",
            (rs, row) -> Map.of(
                "id", rs.getString("dead_letter_id"),
                "eventId", rs.getString("event_id") == null ? "" : rs.getString("event_id"),
                "assetId", rs.getString("asset_id") == null ? "" : rs.getString("asset_id"),
                "reason", rs.getString("reason"),
                "receivedAt", rs.getTimestamp("received_at").toInstant().toString()
            )
        );
    }
    public List<Map<String,Object>> deadLettersPage(String after,int limit) {
        String sql="select dead_letter_id,event_id,asset_id,reason,received_at from sensor_dead_letters "
            +(after==null ? "" : "where dead_letter_id<? ")+"order by dead_letter_id desc fetch first ? rows only";
        org.springframework.jdbc.core.RowMapper<Map<String,Object>> mapper=(rs,n)->Map.of(
            "id",rs.getString(1),"eventId",java.util.Objects.toString(rs.getString(2),""),
            "assetId",java.util.Objects.toString(rs.getString(3),""),"reason",rs.getString(4),
            "receivedAt",rs.getTimestamp(5).toInstant().toString());
        return after==null ? jdbc.query(sql,mapper,limit) : jdbc.query(sql,mapper,after,limit);
    }
}
