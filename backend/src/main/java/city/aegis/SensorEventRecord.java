package city.aegis;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;

@Entity
@Table(name = "sensor_events")
public class SensorEventRecord {
    @Id
    @Column(name = "event_id", length = 80)
    private String eventId;

    @Column(name = "asset_id", nullable = false, length = 32)
    private String assetId;

    @Column(name = "reading", nullable = false, length = 120)
    private String reading;

    @Column(name = "observed_at", nullable = false)
    private Instant observedAt;

    @Column(name = "received_at", nullable = false)
    private Instant receivedAt;

    protected SensorEventRecord() {}

    public String getEventId() { return eventId; }
    public String getAssetId() { return assetId; }
    public String getReading() { return reading; }
    public Instant getObservedAt() { return observedAt; }
    public Instant getReceivedAt() { return receivedAt; }
}
