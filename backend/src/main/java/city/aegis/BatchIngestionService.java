package city.aegis;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;

@Service
public class BatchIngestionService {
    private static final Logger log=LoggerFactory.getLogger(BatchIngestionService.class);
    public record Counts(int accepted,int duplicates,int rejected) {}
    public record Rejection(String eventId,String assetId,String reason) {}
    public record Result(Counts counts,Set<String> assets) {}
    private final CityRepository repository;
    private final CityService city;
    private final StringRedisTemplate redis;
    private final ObjectMapper mapper;
    public BatchIngestionService(CityRepository repository,CityService city,StringRedisTemplate redis,ObjectMapper mapper) {
        this.repository=repository; this.city=city; this.redis=redis; this.mapper=mapper;
    }
    public Counts ingest(List<JsonNode> nodes) {
        List<CityModels.SensorEvent> valid=new ArrayList<>();
        List<Rejection> rejected=new ArrayList<>();
        for(JsonNode node:nodes) {
            try {
                if(node==null || !node.isObject() || !node.path("value").isNumber()
                    || !node.path("observedAt").isTextual()) throw new IllegalArgumentException();
                var e=mapper.treeToValue(node,CityModels.SensorEvent.class);
                if(e.eventId()==null || e.eventId().isBlank() || e.eventId().length()>80
                    || e.assetId()==null || e.assetId().isBlank() || e.assetId().length()>32
                    || !Double.isFinite(e.value()) || e.unit()==null || e.unit().isBlank() || e.unit().length()>24
                    || e.status()==null || !Set.of("NORMAL","WARNING","CRITICAL").contains(e.status().toUpperCase(java.util.Locale.ROOT))
                    || e.observedAt()==null) throw new IllegalArgumentException();
                valid.add(e);
            } catch(Exception invalid) {
                rejected.add(new Rejection(text(node,"eventId"),text(node,"assetId"),"Malformed or invalid batch event"));
            }
        }
        Result result;
        try {
            result=repository.acceptBatch(valid,rejected);
        } catch(DuplicateKeyException concurrentDuplicate) {
            // A competing API instance may insert the same event ID after our pre-check.
            // The failed batch transaction has rolled back. Reconcile individual events.
            repository.recordRejections(rejected);
            int accepted=0,duplicates=0,bad=rejected.size();
            for(var e:valid) {
                String status=String.valueOf(city.accept(e).get("status"));
                if(status.equals("accepted")) accepted++;
                else if(status.equals("duplicate")) duplicates++;
                else bad++;
            }
            return new Counts(accepted,duplicates,bad);
        }
        if(!result.assets().isEmpty()) {
            try {
                // One Redis DEL for the batch, preserving unrelated cached assets.
                redis.delete(result.assets().stream().map(id->"asset::"+id).toList());
            } catch(RuntimeException unavailable) {
                log.warn("Batch cache eviction failed; entries expire by TTL",unavailable);
            }
        }
        return result.counts();
    }
    private static String text(JsonNode node,String key) {
        if(node==null || !node.path(key).isTextual()) return "";
        String value=node.path(key).asText();
        return value.substring(0,Math.min(value.length(),32));
    }
}
