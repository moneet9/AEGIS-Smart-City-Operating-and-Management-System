package city.aegis;

import java.time.Instant;
import org.springframework.data.annotation.Id;
import org.springframework.data.elasticsearch.annotations.Document;
import org.springframework.data.elasticsearch.annotations.Field;
import org.springframework.data.elasticsearch.annotations.FieldType;

@Document(indexName = "aegis-telemetry")
public record TelemetryDocument(
    @Id String eventId,
    @Field(type = FieldType.Keyword) String assetId,
    @Field(type = FieldType.Text) String reading,
    @Field(type = FieldType.Double) Double value,
    @Field(type = FieldType.Keyword) String unit,
    @Field(type = FieldType.Keyword) String status,
    @Field(type = FieldType.Date) Instant observedAt
) {}
