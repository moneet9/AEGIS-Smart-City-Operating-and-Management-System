package city.aegis;

import org.apache.kafka.clients.admin.NewTopic;
import org.apache.kafka.common.TopicPartition;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.kafka.config.TopicBuilder;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.kafka.listener.DeadLetterPublishingRecoverer;
import org.springframework.kafka.listener.DefaultErrorHandler;
import org.springframework.util.backoff.FixedBackOff;

@Configuration
public class CityKafkaConfig {
    @Bean
    public NewTopic telemetryTopic(@Value("${aegis.kafka.telemetry-topic:city.telemetry.v1}") String name) { return topic(name); }
    @Bean
    public NewTopic operationsTopic(@Value("${aegis.kafka.operations-topic:city.operations.v1}") String name) { return topic(name); }
    @Bean
    public NewTopic telemetryDeadLetterTopic(@Value("${aegis.kafka.telemetry-topic:city.telemetry.v1}") String name) { return topic(name+".dlt"); }
    @Bean
    public NewTopic operationsDeadLetterTopic(@Value("${aegis.kafka.operations-topic:city.operations.v1}") String name) { return topic(name+".dlt"); }
    private NewTopic topic(String name) {
        return TopicBuilder.name(name).partitions(6).replicas(1).build();
    }
    @Bean
    public DefaultErrorHandler cityConsumerErrorHandler(KafkaTemplate<String,String> kafka) {
        var recoverer=new DeadLetterPublishingRecoverer(kafka,
            (record,error)->new TopicPartition(record.topic()+".dlt",record.partition()));
        recoverer.setFailIfSendResultIsError(true);
        return new DefaultErrorHandler(recoverer,new FixedBackOff(1000,2));
    }
}
