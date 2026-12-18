package city.aegis;

import static city.aegis.CityModels.*;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.UUID;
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
        rs.getString("updated_at"),
        rs.getInt("health")
    );

    private static final RowMapper<Alert> ALERT_ROW_MAPPER = (rs, row) -> new Alert(
        rs.getString("alert_id"),
        rs.getString("title"),
        rs.getString("department"),
        rs.getString("ward"),
        rs.getString("severity"),
        rs.getString("status"),
        rs.getString("event_time"),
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
        rs.getString("requested_at"),
        rs.getString("request_reason"),
        rs.getString("risk"),
        rs.getString("status")
    );

    private final JdbcTemplate jdbc;

    public CityRepository(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public List<Asset> assets() {
        return jdbc.query("select * from city_assets order by asset_id", ASSET_ROW_MAPPER);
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
            asset.updatedAt(),
            asset.health(),
            id
        );
    }

    public record TelemetryPoint(Instant observedAt, double value, String unit) {}

    public List<Alert> alerts() {
        return jdbc.query("select * from city_alerts order by alert_id desc", ALERT_ROW_MAPPER);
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

    public Approval requestCommand(String assetId, CommandRequest request) {
        String id = "APR-" + UUID.randomUUID().toString().substring(0, 8).toUpperCase();
        String requestedBy = request.requestedBy() == null || request.requestedBy().isBlank()
            ? "Local operator"
            : request.requestedBy();
        jdbc.update(
            "insert into command_approvals "
                + "(approval_id, command, asset_id, requested_by, requested_at, request_reason, risk, status) "
                + "values (?, ?, ?, ?, ?, ?, ?, ?)",
            id,
            request.command(),
            assetId,
            requestedBy,
            "just now",
            request.reason(),
            "Medium",
            "Pending"
        );
        return new Approval(
            id, request.command(), assetId, requestedBy, "just now", request.reason(), "Medium", "Pending"
        );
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

        if (asset(event.assetId()) == null) {
            deadLetter(event, "unknown asset");
            return Map.of("status", "dead-lettered", "reason", "unknown asset");
        }

        try {
            jdbc.update(
                "insert into sensor_events "
                    + "(event_id, asset_id, reading, reading_value, reading_unit, operational_status, observed_at, received_at) values (?, ?, ?, ?, ?, ?, ?, ?)",
                event.eventId(),
                event.assetId(),
                String.format(java.util.Locale.ROOT, "%.2f %s", event.value(), event.unit()),
                event.value(),
                event.unit(),
                event.status(),
                Timestamp.from(event.observedAt()),
                Timestamp.from(Instant.now())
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
        jdbc.update(
            "update city_assets set reading=?, status=?, updated_at=? where asset_id=?",
            String.format(java.util.Locale.ROOT, "%.2f %s", event.value(), event.unit()),
            assetStatus,
            "just now",
            event.assetId()
        );
        return Map.of("status", "accepted", "eventId", event.eventId());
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
}
