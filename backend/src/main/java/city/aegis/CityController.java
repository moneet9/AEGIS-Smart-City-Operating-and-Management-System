package city.aegis;

import static city.aegis.CityModels.*;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api")
public class CityController {
    private final CityService city;
    private final TelemetryEventBus telemetry;
    private final TelemetryForecastService forecasts;

    public CityController(CityService city, TelemetryEventBus telemetry, TelemetryForecastService forecasts) {
        this.city = city;
        this.telemetry = telemetry;
        this.forecasts = forecasts;
    }

    public record EventBody(String eventId, String assetId, double value, String unit, String status, Instant observedAt) {}

    @GetMapping("/health")
    public Map<String, Object> health() {
        return Map.of(
            "status", "UP",
            "assets", city.count("city_assets"),
            "alerts", city.count("city_alerts"),
            "workOrders", city.count("work_orders"),
            "approvals", city.count("command_approvals"),
            "acceptedSensorEvents", city.count("sensor_events"),
            "deadLetterEvents", city.count("sensor_dead_letters")
        );
    }

    @GetMapping("/assets")
    public List<Asset> assets() {
        return city.assets();
    }

    @GetMapping("/assets/{id}")
    public ResponseEntity<Asset> asset(@PathVariable String id) {
        Asset asset = city.asset(id);
        return asset == null ? ResponseEntity.notFound().build() : ResponseEntity.ok(asset);
    }

    @PutMapping("/assets/{id}")
    public ResponseEntity<Asset> update(@PathVariable String id, @RequestBody Asset asset) {
        Asset pathAsset = new Asset(
            id,
            asset.name(),
            asset.department(),
            asset.ward(),
            asset.type(),
            asset.status(),
            asset.reading(),
            asset.updatedAt(),
            asset.health()
        );
        return city.updateAsset(id, pathAsset)
            ? ResponseEntity.ok(pathAsset)
            : ResponseEntity.notFound().build();
    }

    @GetMapping("/alerts")
    public List<Alert> alerts() {
        return city.alerts();
    }

    @GetMapping("/work-orders")
    public List<WorkOrder> workOrders() {
        return city.workOrders();
    }

    @GetMapping("/approvals")
    public List<Approval> approvals() {
        return city.approvals();
    }

    @PostMapping("/assets/{id}/commands")
    public ResponseEntity<?> command(@PathVariable String id, @RequestBody CommandRequest request) {
        if (city.asset(id) == null) {
            return ResponseEntity.notFound().build();
        }
        if (request.command() == null || request.command().isBlank()
            || request.reason() == null || request.reason().isBlank()) {
            return ResponseEntity.badRequest().body(Map.of("error", "command and reason are required"));
        }

        Approval approval = city.requestCommand(id, request);
        return ResponseEntity.status(HttpStatus.ACCEPTED)
            .body(new CommandResponse(approval.id(), approval.status()));
    }

    @PostMapping("/sensors/events")
    public ResponseEntity<Map<String, Object>> ingest(@RequestBody EventBody body) {
        SensorEvent event = new SensorEvent(
            body.eventId(), body.assetId(), body.value(), body.unit(), body.status(), body.observedAt()
        );
        Map<String, Object> result = city.accept(event);
        if ("accepted".equals(result.get("status"))) telemetry.publish(event);
        HttpStatus status = "accepted".equals(result.get("status"))
            ? HttpStatus.ACCEPTED
            : HttpStatus.OK;
        return ResponseEntity.status(status).body(result);
    }

    @GetMapping("/sensors/events/replay")
    public List<SensorEventRecord> replay(@RequestParam(required = false) Instant since) {
        return city.replay(since == null ? Instant.EPOCH : since);
    }

    @GetMapping("/assets/{id}/forecast")
    public ResponseEntity<?> forecast(@PathVariable String id, @RequestParam(defaultValue = "12") int horizon) {
        if (city.asset(id) == null) return ResponseEntity.notFound().build();
        try {
            return ResponseEntity.ok(forecasts.forecast(id, horizon));
        } catch (IllegalArgumentException invalid) {
            return ResponseEntity.badRequest().body(Map.of("error", invalid.getMessage()));
        } catch (TelemetryForecastService.InsufficientHistoryException insufficient) {
            return ResponseEntity.unprocessableEntity().body(Map.of("error", insufficient.getMessage()));
        }
    }

    @GetMapping("/sensors/dead-letters")
    public List<Map<String, Object>> deadLetters() {
        return city.deadLetters();
    }
}
