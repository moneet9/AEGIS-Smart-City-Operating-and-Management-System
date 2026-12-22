package city.aegis;

import java.util.List;
import java.util.Map;
import java.sql.Timestamp;
import java.sql.Types;
import java.time.Instant;
import java.util.ArrayList;
import org.springframework.jdbc.core.ConnectionCallback;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

@Repository
public class SimulationQueryRepository {
    private final JdbcTemplate jdbc;
    public SimulationQueryRepository(JdbcTemplate jdbc) { this.jdbc=jdbc; }
    public List<SimulationControlController.Reading> readings() {
        List<SimulationControlController.Reading> result=new ArrayList<>();
        for (var department:city.aegis.shared.Department.values()) result.addAll(jdbc.query(
            "select event_id, asset_id, reading_value, reading_unit, operational_status, observed_at from "
            + "(select event_id,asset_id,reading_value,reading_unit,operational_status,observed_at from sensor_events "
            + "where department_code=? and reading_value is not null order by observed_at desc,event_id desc) where rownum=1",
            (rs, row) -> new SimulationControlController.Reading(rs.getString("event_id"), rs.getString("asset_id"),
                rs.getDouble("reading_value"), rs.getString("reading_unit"), rs.getString("operational_status"),
                rs.getTimestamp("observed_at").toInstant().toString()),department.name()));
        return result;
    }
    public List<Double> recentValues(String code) {
        record Point(double value,String unit) {}
        List<Point> points=jdbc.query(
            "select reading_value,reading_unit from (select reading_value,reading_unit from sensor_events "
            + "where department_code=? and reading_value is not null "
            + "order by observed_at desc, event_id desc) where rownum <= 32",
            (rs,row)->new Point(rs.getDouble(1),rs.getString(2)),code);
        if(points.isEmpty()) return List.of();
        String unit=points.getFirst().unit();
        return points.stream().filter(p->java.util.Objects.equals(unit,p.unit())).limit(8)
            // Normalize flood depth to the WF rainfall baseline for the demo controller.
            .map(p->code.equals("WF") && "m".equals(unit) ? p.value()*1.5 : p.value()).toList();
    }
    public List<String> latestAsset(String code) {
        return jdbc.query(
            "select asset_id from (select asset_id from sensor_events where department_code=? "
            + "order by observed_at desc, event_id desc) where rownum=1",
            (rs, row) -> rs.getString(1), code);
    }
    public List<Map<String,Object>> departmentSummary() {
        return jdbc.query("select department,status,asset_count,avg_health from mv_aegis_asset_status order by department,status",
            (rs,n)->Map.of("department",rs.getString(1),"status",rs.getString(2),
                "assetCount",rs.getLong(3),"averageHealth",rs.getDouble(4)));
    }
    public List<Map<String,Object>> replayWindow(Instant since,int limit) {
        return jdbc.execute((ConnectionCallback<List<Map<String,Object>>>) connection -> {
            try (var call=connection.prepareCall("{call aegis_event_ops.replay_window(?,?,?)}")) {
                call.setTimestamp(1,Timestamp.from(since)); call.setInt(2,limit);
                call.registerOutParameter(3,Types.REF_CURSOR); call.execute();
                List<Map<String,Object>> result=new ArrayList<>();
                try (var rows=(java.sql.ResultSet)call.getObject(3)) {
                    while (rows.next()) result.add(Map.of("eventId",rows.getString("event_id"),
                        "assetId",rows.getString("asset_id"),"reading",rows.getString("reading"),
                        "observedAt",rows.getTimestamp("observed_at").toInstant().toString(),
                        "receivedAt",rows.getTimestamp("received_at").toInstant().toString()));
                }
                return result;
            }
        });
    }
    @org.springframework.scheduling.annotation.Scheduled(fixedDelayString="${aegis.summary.refresh-ms:300000}",initialDelay=30000)
    public void refreshSummary() {
        jdbc.execute("begin dbms_mview.refresh('MV_AEGIS_ASSET_STATUS','C'); end;");
    }
}
