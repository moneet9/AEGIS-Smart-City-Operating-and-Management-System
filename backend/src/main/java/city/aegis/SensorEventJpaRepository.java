package city.aegis;

import java.time.Instant;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.domain.Pageable;

public interface SensorEventJpaRepository extends JpaRepository<SensorEventRecord, String> {
    List<SensorEventRecord> findTop500ByObservedAtAfterOrderByObservedAtAsc(Instant since);
    List<SensorEventRecord> findByObservedAtGreaterThanOrObservedAtAndEventIdGreaterThanOrderByObservedAtAscEventIdAsc(
        Instant later, Instant equal, String id, Pageable page);
}
