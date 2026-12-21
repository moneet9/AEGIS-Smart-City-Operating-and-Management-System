package city.aegis;

import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.Map;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** Optional model advice for the fictional simulation. Applying it is a separate action. */
@RestController
@RequestMapping("/api/simulation/suggestions")
@ConditionalOnProperty(prefix = "aegis.ai", name = "enabled", havingValue = "true")
@ConditionalOnProperty(name = "spring.ai.model.chat", havingValue = "openai")
public class SimulationSuggestionController {
    private final ChatClient chat;
    private final SimulationControlService controls;
    private final CityRepository repository;
    private final ObjectMapper mapper;
    private final SimulationQueryRepository queries;
    public SimulationSuggestionController(ChatClient.Builder builder, SimulationControlService controls,
            CityRepository repository, ObjectMapper mapper, SimulationQueryRepository queries) {
        this.chat = builder.build();
        this.controls = controls;
        this.repository = repository;
        this.mapper = mapper;
        this.queries = queries;
    }
    public record Suggestion(double percent, String reason) {}

    @PostMapping("/{code}")
    public ResponseEntity<?> suggest(@PathVariable String code) {
        var target = controls.all().get(code);
        if (target == null) return ResponseEntity.notFound().build();
        var recentAssets = queries.latestAsset(code);
        var history = recentAssets.isEmpty() ? java.util.List.of()
            : repository.telemetryHistory(recentAssets.getFirst(), 20);
        try {
            String result = chat.prompt()
                .system("For a fictional sensor simulation, suggest an output percentage from 0 to 100. "
                    + "Return only JSON with numeric percent and a short reason. This is advisory.")
                .user("Department code: " + code + "\nCurrent target: " + target.percent()
                    + "\nReference baseline: " + SimulationBaselines.value(code) + "\nRecent readings: " + history)
                .call().content();
            var suggestion = mapper.readValue(result, Suggestion.class);
            if (!Double.isFinite(suggestion.percent()) || suggestion.percent() < 0 || suggestion.percent() > 100
                || suggestion.reason() == null) throw new IllegalArgumentException("Invalid model response");
            return ResponseEntity.ok(suggestion);
        } catch (Exception failure) {
            return ResponseEntity.status(503).body(Map.of("error", "Local model unavailable or invalid response"));
        }
    }
}
