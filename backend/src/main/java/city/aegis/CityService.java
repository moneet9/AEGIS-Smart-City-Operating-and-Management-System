package city.aegis;

import static city.aegis.CityModels.*;

import java.util.List;
import java.util.Map;
import org.springframework.stereotype.Service;

@Service
public class CityService {
    private final CityRepository repository;

    public CityService(CityRepository repository) {
        this.repository = repository;
    }

    public List<Asset> assets() {
        return repository.assets();
    }

    public Asset asset(String id) {
        return repository.asset(id);
    }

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

    public Map<String, Object> accept(SensorEvent event) {
        return repository.accept(event);
    }

    public List<Map<String, Object>> deadLetters() {
        return repository.deadLetters();
    }

    public long count(String table) {
        return repository.count(table);
    }
}
