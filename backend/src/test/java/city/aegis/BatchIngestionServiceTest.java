package city.aegis;

import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.Test;
import org.springframework.data.redis.core.StringRedisTemplate;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class BatchIngestionServiceTest {
    @Test void separatesMalformedEventsAndEvictsOnlyAffectedAssets() throws Exception {
        var mapper=new ObjectMapper().findAndRegisterModules();
        var repository=mock(CityRepository.class);
        var city=mock(CityService.class);
        var redis=mock(StringRedisTemplate.class);
        var service=new BatchIngestionService(repository,city,redis,mapper);
        when(repository.acceptBatch(anyList(),anyList())).thenReturn(
            new BatchIngestionService.Result(new BatchIngestionService.Counts(1,0,1),Set.of("WS-0001")));
        var good=mapper.readTree("""
            {"eventId":"a","assetId":"WS-0001","value":52,"unit":"L/s","status":"NORMAL","observedAt":"2026-01-01T00:00:00Z"}
            """);
        var bad=mapper.readTree("""
            {"eventId":"b","assetId":"WS-0001","value":52,"unit":"L/s","status":"NORMAL","observedAt":"invalid-instant"}
            """);
        var counts=service.ingest(List.of(good,bad));
        assertEquals(new BatchIngestionService.Counts(1,0,1),counts);
        verify(repository).acceptBatch(argThat(v->v.size()==1),argThat(v->v.size()==1));
        verify(redis).delete(List.of("asset::WS-0001"));
    }
}
