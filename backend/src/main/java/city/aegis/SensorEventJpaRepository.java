package city.aegis;

import java.time.Instant;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface SensorEventJpaRepository extends JpaRepository<SensorEventRecord, String> {
    List<SensorEventRecord> findTop500ByObservedAtAfterOrderByObservedAtAsc(Instant since);
}
