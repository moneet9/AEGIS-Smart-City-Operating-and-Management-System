package city.aegis;

import java.util.concurrent.TimeUnit;
import org.springframework.boot.actuate.health.Health;
import org.springframework.boot.actuate.health.HealthIndicator;
import org.springframework.kafka.core.KafkaAdmin;
import org.apache.kafka.clients.admin.Admin;
import org.springframework.stereotype.Component;

@Component
public class KafkaHealthIndicator implements HealthIndicator {
    private final KafkaAdmin admin;
    public KafkaHealthIndicator(KafkaAdmin admin) { this.admin=admin; }
    @Override public Health health() {
        try (Admin client=Admin.create(admin.getConfigurationProperties())) {
            var nodes=client.describeCluster().nodes().get(2,TimeUnit.SECONDS);
            return nodes.isEmpty() ? Health.down().build() : Health.up().build();
        } catch (Exception unavailable) {
            if (unavailable instanceof InterruptedException) Thread.currentThread().interrupt();
            return Health.down(unavailable).build();
        }
    }
}
