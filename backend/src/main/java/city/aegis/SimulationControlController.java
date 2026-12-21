package city.aegis;

import java.util.Map;
import java.util.List;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/simulation/targets")
public class SimulationControlController {
    private final SimulationControlService controls;
    private final CityRepository repository;
    private final JdbcTemplate jdbc;

    public SimulationControlController(SimulationControlService controls, CityRepository repository, JdbcTemplate jdbc) {
        this.controls = controls;
        this.repository = repository;
        this.jdbc = jdbc;
    }

    public record Change(String mode, double percent) {}

    @GetMapping
    public Map<String, SimulationControlService.Target> targets() { return controls.all(); }

    public record Reading(String eventId, String assetId, double value, String unit, String status, String observedAt) {}

    @GetMapping("/readings")
    public List<Reading> readings() {
        return jdbc.query(
            "select event_id, asset_id, reading_value, reading_unit, operational_status, observed_at from "
            + "(select e.*, row_number() over (partition by substr(asset_id,1,2) order by observed_at desc, event_id desc) rn "
            + "from sensor_events e where reading_value is not null) where rn=1",
            (rs, row) -> new Reading(rs.getString("event_id"), rs.getString("asset_id"),
                rs.getDouble("reading_value"), rs.getString("reading_unit"), rs.getString("operational_status"),
                rs.getTimestamp("observed_at").toInstant().toString()));
    }

    @PutMapping("/{code}")
    public ResponseEntity<?> update(@PathVariable String code, @RequestBody Change change) {
        try {
            return ResponseEntity.ok(controls.update(code, change.mode(), change.percent()));
        } catch (IllegalArgumentException invalid) {
            return ResponseEntity.badRequest().body(Map.of("error", invalid.getMessage()));
        }
    }

    @PostMapping("/{code}/optimize")
    public ResponseEntity<?> optimize(@PathVariable String code) {
        var target = controls.all().get(code);
        if (target == null) return ResponseEntity.notFound().build();
        // Fit a short linear trend to recent synthetic department readings.
        List<Double> points = jdbc.query(
            "select reading_value from (select reading_value from sensor_events "
            + "where substr(asset_id,1,2)=? and reading_value is not null "
            + "order by observed_at desc, event_id desc) where rownum <= 8",
            (rs, row) -> rs.getDouble(1), code);
        if (points.isEmpty()) return ResponseEntity.unprocessableEntity().body(Map.of("error", "No telemetry yet"));
        double baseline = SimulationBaselines.value(code);
        double meanX = (points.size() - 1) / 2.0;
        double meanY = points.stream().mapToDouble(Double::doubleValue).average().orElse(0);
        double covariance = 0, variance = 0;
        for (int i = 0; i < points.size(); i++) {
            double x = -i;
            covariance += (x + meanX) * (points.get(i) - meanY);
            variance += (x + meanX) * (x + meanX);
        }
        double slope = variance == 0 ? 0 : covariance / variance;
        double forecast = meanY + slope * (1 + meanX);
        double observed = Math.abs(baseline) < 1e-9 ? 0 : forecast / baseline * 100;
        controls.adjust(code, observed);
        return ResponseEntity.ok(controls.all().get(code));
    }
}
