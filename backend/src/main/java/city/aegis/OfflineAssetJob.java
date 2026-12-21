package city.aegis;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.cache.CacheManager;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Component
public class OfflineAssetJob {
    private final CityRepository repository;
    private final CacheManager caches;
    private final long minutes;
    public OfflineAssetJob(CityRepository repository, CacheManager caches,
            @Value("${aegis.offline.minutes:15}") long minutes) {
        this.repository=repository; this.caches=caches; this.minutes=minutes;
    }
    @Scheduled(fixedDelayString="${aegis.offline.check-ms:60000}")
    public void check() {
        var cache=caches.getCache("asset");
        for (String id:repository.markOffline(Instant.now().minus(Math.max(1,minutes),ChronoUnit.MINUTES)))
            if (cache != null) cache.evict(id);
    }
}
