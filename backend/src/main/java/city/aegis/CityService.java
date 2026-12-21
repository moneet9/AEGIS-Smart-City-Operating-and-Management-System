package city.aegis;

import static city.aegis.CityModels.*;

import java.util.List;
import java.util.Map;
import java.time.Instant;
import org.springframework.cache.annotation.CacheEvict;
import org.springframework.cache.annotation.Cacheable;
import org.springframework.stereotype.Service;

@Service
public class CityService {
    private final CityRepository repository;
    private final SensorEventJpaRepository events;

    public CityService(CityRepository repository, SensorEventJpaRepository events) {
        this.repository = repository;
        this.events = events;
    }

    public List<Asset> assets() {
        return repository.assets();
    }

    @Cacheable(cacheNames = "asset", key = "#id")
    public Asset asset(String id) {
        return repository.asset(id);
    }

    @CacheEvict(cacheNames = "asset", key = "#id")
    public boolean updateAsset(String id, Asset asset) {
        return repository.updateAsset(id, asset) == 1;
    }

    public List<Alert> alerts() {
        return repository.alerts();
    }

    public List<WorkOrder> workOrders() {
        return repository.workOrders();
    }

    public List<Approval> approvals() {
        return repository.approvals();
    }

    public Approval requestCommand(String id, CommandRequest request) {
        return repository.requestCommand(id, request);
    }

    @CacheEvict(cacheNames = "asset", key = "#event.assetId()", condition = "#event.assetId() != null")
    public Map<String, Object> accept(SensorEvent event) {
        return repository.accept(event);
    }

    public List<Map<String, Object>> deadLetters() {
        return repository.deadLetters();
    }
    public Approval decide(String id, String status, String actor) {
        return repository.decide(id, status, actor);
    }

    public long count(String table) {
        return repository.count(table);
    }

    public List<SensorEventRecord> replay(Instant since) {
        return events.findTop500ByObservedAtAfterOrderByObservedAtAsc(since);
    }
    public List<Asset> assetsPage(String after,int limit) { return repository.assetsPage(after,limit); }
    public List<Alert> alertsPage(String after,int limit) { return repository.alertsPage(after,limit); }
    public List<Map<String,Object>> deadLettersPage(String after,int limit) { return repository.deadLettersPage(after,limit); }
    public List<SensorEventRecord> replayPage(Instant time,String id,int limit) {
        return events.findByObservedAtGreaterThanOrObservedAtAndEventIdGreaterThanOrderByObservedAtAscEventIdAsc(
            time,time,id,org.springframework.data.domain.PageRequest.of(0,limit));
    }
}
