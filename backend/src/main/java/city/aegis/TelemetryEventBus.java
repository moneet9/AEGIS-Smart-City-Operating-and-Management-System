package city.aegis;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.stereotype.Component;
import org.springframework.data.elasticsearch.core.ElasticsearchOperations;

@Component
public class TelemetryEventBus {
    private final KafkaTemplate<String, String> kafka;
    private final ObjectMapper mapper;
    private final TelemetrySocketHandler sockets;
    private final String topic;
    private final ObjectProvider<ElasticsearchOperations> search;
    private final boolean searchEnabled;

    public TelemetryEventBus(KafkaTemplate<String, String> kafka, ObjectMapper mapper,
            TelemetrySocketHandler sockets, ObjectProvider<ElasticsearchOperations> search,
            @Value("${aegis.kafka.telemetry-topic:city.telemetry.v1}") String topic,
            @Value("${aegis.search.enabled:false}") boolean searchEnabled) {
        this.kafka = kafka;
        this.mapper = mapper;
        this.sockets = sockets;
        this.topic = topic;
        this.search = search;
        this.searchEnabled = searchEnabled;
    }

    public void publish(CityModels.SensorEvent event) {
        try {
            kafka.send(topic, event.eventId(), mapper.writeValueAsString(event));
        } catch (JsonProcessingException error) {
            throw new IllegalStateException("Could not serialize telemetry event", error);
        }
    }

    @KafkaListener(topics = "${aegis.kafka.telemetry-topic:city.telemetry.v1}")
    public void consume(String payload) {
        sockets.broadcast(payload);
        if (searchEnabled) {
            try {
                CityModels.SensorEvent event = mapper.readValue(payload, CityModels.SensorEvent.class);
                search.getObject().save(new TelemetryDocument(event.eventId(), event.assetId(),
                    String.format(java.util.Locale.ROOT, "%.2f %s", event.value(), event.unit()),
                    event.value(), event.unit(), event.status(), event.observedAt()));
            } catch (Exception ignored) {
                // Search indexing must not hold up live telemetry delivery.
            }
        }
    }
}
