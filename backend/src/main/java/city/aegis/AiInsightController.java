package city.aegis;

import java.util.Map;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/ai")
@ConditionalOnProperty(prefix = "aegis.ai", name = "enabled", havingValue = "true")
@ConditionalOnProperty(name = "spring.ai.model.chat", havingValue = "openai")
public class AiInsightController {
    private final AiInsightService insights;

    public AiInsightController(AiInsightService insights) { this.insights = insights; }

    public record Question(String question, String assetId) {}

    @PostMapping("/insights")
    public ResponseEntity<?> ask(@RequestBody Question request) {
        if (request == null || request.question() == null || request.question().isBlank()) {
            return ResponseEntity.badRequest().body(Map.of("error", "question is required"));
        }
        if (request.question().length() > 1000) {
            return ResponseEntity.badRequest().body(Map.of("error", "question must be 1000 characters or fewer"));
        }
        try {
            return ResponseEntity.ok(insights.answer(request.assetId(), 12, request.question()));
        } catch (AiInsightService.AssetNotFoundException missing) {
            return ResponseEntity.notFound().build();
        } catch (IllegalArgumentException invalid) {
            return ResponseEntity.badRequest().body(Map.of("error", invalid.getMessage()));
        }
    }

    @PostMapping("/assets/{id}/insights")
    public ResponseEntity<?> insight(@PathVariable String id,
                                     @RequestParam(defaultValue = "12") int horizon,
                                     @RequestBody Question request) {
        if (request == null || request.question() == null || request.question().isBlank()) {
            return ResponseEntity.badRequest().body(Map.of("error", "question is required"));
        }
        if (request.question().length() > 1000) {
            return ResponseEntity.badRequest().body(Map.of("error", "question must be 1000 characters or fewer"));
        }
        try {
            return ResponseEntity.ok(insights.answer(id, horizon, request.question()));
        } catch (AiInsightService.AssetNotFoundException missing) {
            return ResponseEntity.notFound().build();
        } catch (TelemetryForecastService.InsufficientHistoryException insufficient) {
            return ResponseEntity.unprocessableEntity().body(Map.of("error", insufficient.getMessage()));
        } catch (IllegalArgumentException invalid) {
            return ResponseEntity.badRequest().body(Map.of("error", invalid.getMessage()));
        }
    }
}
