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
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;

@RestController
@RequestMapping("/api")
public class CityController {
    private final CityService city;
    private final TelemetryForecastService forecasts;
    private final SimulationQueryRepository queries;
    private final org.springframework.boot.actuate.health.HealthEndpoint healthEndpoint;
    private final BatchIngestionService batches;

    public CityController(CityService city, TelemetryForecastService forecasts, SimulationQueryRepository queries, BatchIngestionService batches,
            org.springframework.boot.actuate.health.HealthEndpoint healthEndpoint) {
        this.city = city;
        this.forecasts = forecasts;
        this.queries = queries;
        this.batches=batches;
        this.healthEndpoint=healthEndpoint;
    }
    @GetMapping("/departments/summary")
    public List<Map<String,Object>> summary() { return queries.departmentSummary(); }
    @GetMapping("/sensors/events/replay/window")
    public List<Map<String,Object>> replayWindow(@RequestParam Instant since,@RequestParam(defaultValue="100") int limit) {
        return queries.replayWindow(since,pageSize(limit));
    }

    public record EventBody(String eventId, String assetId, double value, String unit, String status, Instant observedAt) {}
    public record Decision(@NotBlank String decidedBy) {}
    public record EventBatch(List<com.fasterxml.jackson.databind.JsonNode> events) {}
    @PostMapping("/sensors/events/batch")
    public BatchIngestionService.Counts ingestBatch(@RequestBody EventBatch batch) {
        if(batch.events()==null || batch.events().size()>1000)
            throw new org.springframework.web.server.ResponseStatusException(HttpStatus.BAD_REQUEST,"events must contain at most 1000 items");
        return batches.ingest(batch.events());
    }

    @GetMapping("/health")
    public ResponseEntity<?> health() {
        var health=healthEndpoint.health();
        return ResponseEntity.status("UP".equals(health.getStatus().getCode()) ? 200 : 503).body(health);
    }

    @PostMapping("/approvals/{id}/approve")
    public Approval approve(@PathVariable String id, @Valid @RequestBody Decision decision) {
        return city.decide(id, "Approved", decision.decidedBy());
    }

    @PostMapping("/approvals/{id}/reject")
    public Approval reject(@PathVariable String id, @Valid @RequestBody Decision decision) {
        return city.decide(id, "Rejected", decision.decidedBy());
    }

    @GetMapping("/assets")
    public List<Asset> assets(@RequestParam(required=false) String after,@RequestParam(defaultValue="500") int limit) {
        return city.assetsPage(after,pageSize(limit));
    }

    @GetMapping("/assets/{id}")
    public ResponseEntity<Asset> asset(@PathVariable String id) {
        Asset asset = city.asset(id);
        return asset == null ? ResponseEntity.notFound().build() : ResponseEntity.ok(asset);
    }

    @PutMapping("/assets/{id}")
    public ResponseEntity<Asset> update(@PathVariable String id, @Valid @RequestBody Asset asset) {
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
            ? ResponseEntity.ok(city.asset(id))
            : ResponseEntity.notFound().build();
    }

    @GetMapping("/alerts")
    public List<Alert> alerts(@RequestParam(required=false) String after,@RequestParam(defaultValue="500") int limit) {
        return city.alertsPage(after,pageSize(limit));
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
        HttpStatus status = "accepted".equals(result.get("status"))
            ? HttpStatus.ACCEPTED
            : HttpStatus.OK;
        return ResponseEntity.status(status).body(result);
    }

    @GetMapping("/sensors/events/replay")
    public List<SensorEventRecord> replay(@RequestParam(required=false) Instant since,
            @RequestParam(required=false) String afterId,@RequestParam(defaultValue="500") int limit) {
        return city.replayPage(since == null ? Instant.EPOCH : since, afterId == null ? "" : afterId,pageSize(limit));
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
    public List<Map<String, Object>> deadLetters(@RequestParam(required=false) String after,
            @RequestParam(defaultValue="500") int limit) {
        return city.deadLettersPage(after,pageSize(limit));
    }
    private int pageSize(int limit) {
        if (limit<1 || limit>1000) throw new org.springframework.web.server.ResponseStatusException(HttpStatus.BAD_REQUEST,"limit must be 1 to 1000");
        return limit;
    }
}
