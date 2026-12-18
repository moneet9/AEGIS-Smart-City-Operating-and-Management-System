package city.aegis;

import org.springframework.ai.chat.client.ChatClient;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Service;
import java.util.Comparator;
import java.util.List;
import java.util.stream.Collectors;
import org.springframework.beans.factory.ObjectProvider;

@Service
@ConditionalOnProperty(prefix = "aegis.ai", name = "enabled", havingValue = "true")
@ConditionalOnProperty(name = "spring.ai.model.chat", havingValue = "openai")
public class AiInsightService {
    private final ChatClient chatClient;
    private final TelemetryForecastService forecasts;
    private final CityService city;
    private final RagKnowledgeService knowledge;

    public AiInsightService(ChatClient.Builder chatClientBuilder, TelemetryForecastService forecasts, CityService city,
                            ObjectProvider<RagKnowledgeService> knowledgeProvider) {
        this.chatClient = chatClientBuilder.build();
        this.forecasts = forecasts;
        this.city = city;
        this.knowledge = knowledgeProvider.getIfAvailable();
    }

    public Insight answer(String assetId, int horizon, String question) {
        TelemetryForecastService.Forecast forecast = null;
        String context;
        if (assetId != null && !assetId.isBlank()) {
            var asset = city.asset(assetId);
            if (asset == null) throw new AssetNotFoundException(assetId);
            context = "Selected asset: " + asset.id() + " (" + asset.name() + "), department=" + asset.department()
                + ", ward=" + asset.ward() + ", current displayed reading=" + asset.reading()
                + ", recorded asset status=" + asset.status() + ".";
            try {
                forecast = forecasts.forecast(assetId, horizon);
                context += "\nForecast data (computed from telemetry history): " + forecast;
            } catch (TelemetryForecastService.InsufficientHistoryException insufficient) {
                context += "\nForecast unavailable: " + insufficient.getMessage();
            }
        } else {
            var assets = city.assets();
            var statusCounts = assets.stream().collect(Collectors.groupingBy(a -> a.status(), Collectors.counting()));
            var alerts = city.alerts();
            var openAlerts = alerts.stream().filter(a -> "Open".equalsIgnoreCase(a.status())).toList();
            var importantAssets = assets.stream()
                .filter(a -> "Critical".equalsIgnoreCase(a.status()) || "Warning".equalsIgnoreCase(a.status()))
                .sorted(Comparator.comparingInt(a -> a.health()))
                .limit(12).toList();
            context = "Current database snapshot: asset count=" + assets.size() + ", status counts=" + statusCounts
                + ", open alerts=" + openAlerts + ", lowest-health warning/critical assets=" + importantAssets;
        }
        List<RagKnowledgeService.RetrievedChunk> sources = knowledge == null
            ? List.of()
            : knowledge.retrieve(question, null, 6, 0.35);
        StringBuilder groundedContext = new StringBuilder(context);
        if (!sources.isEmpty()) {
            groundedContext.append("\nRetrieved reference passages (cite as [1], [2], etc.):");
            for (int i = 0; i < sources.size(); i++) {
                var source = sources.get(i);
                groundedContext.append("\n[").append(i + 1).append("] ")
                    .append(source.title()).append(" | ").append(source.source())
                    .append(" | category=").append(source.category())
                    .append(" | chunk ").append(source.chunk()).append(" of ").append(source.chunks())
                    .append("\n").append(source.text());
            }
        }
        groundedContext.append("\nOperator question: ").append(question);
        String answer = chatClient.prompt()
            .system("You are AEGIS, an assistant for smart-city operators. Explain only the provided city data and retrieved reference passages. "
                + "Clearly distinguish measured history from statistical forecast. Mention uncertainty and the forecast caveat. "
                + "Do not invent causes, sensor specifications, thresholds, incidents, or recommended control actions. "
                + "When retrieved reference passages are supplied, use only those passages for policy or technical claims and cite them with their [number]. "
                + "If the supplied data cannot answer the question, say what information is missing. Keep the answer concise and practical.")
            .user(groundedContext.toString())
            .call()
            .content();
        List<SourceReference> references = java.util.stream.IntStream.range(0, sources.size())
            .mapToObj(i -> {
                var source = sources.get(i);
                return new SourceReference(i + 1, source.title(), source.source(), source.category(), source.chunk(), source.chunks());
            }).toList();
        return new Insight(assetId, answer, forecast, references);
    }

    public record Insight(String assetId, String answer, TelemetryForecastService.Forecast forecast,
                          List<SourceReference> sources) {}
    public record SourceReference(int citation, String title, String source, String category, int chunk, int chunks) {}
    public static class AssetNotFoundException extends RuntimeException {
        public AssetNotFoundException(String id) { super("Unknown asset: " + id); }
    }
}
