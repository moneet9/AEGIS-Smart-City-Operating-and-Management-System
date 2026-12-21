package city.aegis;

import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.TimeUnit;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

@Component
public class CityOutbox {
    private static final Logger log = LoggerFactory.getLogger(CityOutbox.class);
    private final JdbcTemplate jdbc;
    private final ObjectMapper mapper;
    private final KafkaTemplate<String,String> kafka;
    public final String telemetryTopic;
    public final String operationsTopic;
    public CityOutbox(JdbcTemplate jdbc, ObjectMapper mapper, KafkaTemplate<String,String> kafka,
            @Value("${aegis.kafka.telemetry-topic:city.telemetry.v1}") String telemetryTopic,
            @Value("${aegis.kafka.operations-topic:city.operations.v1}") String operationsTopic) {
        this.jdbc=jdbc; this.mapper=mapper; this.kafka=kafka;
        this.telemetryTopic=telemetryTopic; this.operationsTopic=operationsTopic;
    }
    /** Called inside the same transaction as the domain update. */
    public void enqueue(String topic, String key, Object payload) {
        try {
            jdbc.update("insert into city_event_outbox(outbox_id,topic_name,event_key,payload) values(?,?,?,?)",
                UUID.randomUUID().toString(), topic, key, mapper.writeValueAsString(payload));
        } catch (Exception error) {
            throw new IllegalStateException("Could not persist outbox event", error);
        }
    }
    public String telemetryTopic() { return telemetryTopic; }
    public String operationsTopic() { return operationsTopic; }
    private record Entry(String id, String topic, String key, String payload) {}
    @Scheduled(fixedDelayString="${aegis.outbox.delay-ms:1000}")
    @Transactional
    public void publishPending() {
        List<Entry> entries=jdbc.query(
            "select outbox_id,topic_name,event_key,payload from city_event_outbox "
            + "where published_at is null and rownum <= 50 for update skip locked",
            (rs,n)->new Entry(rs.getString(1),rs.getString(2),rs.getString(3),rs.getString(4)));
        for (Entry e:entries) {
            try {
                kafka.send(e.topic(),e.key(),e.payload()).get(10, TimeUnit.SECONDS);
                jdbc.update("update city_event_outbox set published_at=systimestamp, attempts=attempts+1 where outbox_id=?",e.id());
            } catch (Exception failure) {
                if (failure instanceof InterruptedException) Thread.currentThread().interrupt();
                jdbc.update("update city_event_outbox set attempts=attempts+1 where outbox_id=?",e.id());
                log.warn("Outbox publication failed for {}",e.id(),failure);
                break;
            }
        }
    }
}
