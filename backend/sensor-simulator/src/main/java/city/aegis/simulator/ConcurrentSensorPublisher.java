package city.aegis.simulator;

import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.annotation.PreDestroy;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Instant;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Semaphore;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.LongAdder;
import java.util.concurrent.ThreadLocalRandom;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Component
public class ConcurrentSensorPublisher {
    private static final Logger log = LoggerFactory.getLogger(ConcurrentSensorPublisher.class);
    private static final String[] DEPARTMENT_CODES = {"AQ","WQ","NS","LP","PI","EL","WS","SL","GI","TR","VP","IN","WM","HE","WF","MS"};
    private final String apiUrl;
    private final int concurrency;
    private final int batchSize;
    private final ObjectMapper mapper;
    private final HttpClient client = HttpClient.newHttpClient();
    private final ExecutorService workers = Executors.newVirtualThreadPerTaskExecutor();
    private final AtomicBoolean batchRunning = new AtomicBoolean();
    private final LongAdder sent = new LongAdder();
    private final LongAdder failures = new LongAdder();

    public ConcurrentSensorPublisher(@Value("${simulator.api-url}") String apiUrl,
                                     @Value("${simulator.concurrency}") int concurrency,
                                     @Value("${simulator.batch-size}") int batchSize,
                                     ObjectMapper mapper) {
        if (concurrency < 1 || batchSize < 1) throw new IllegalArgumentException("Simulator concurrency and batch size must be positive");
        this.apiUrl = apiUrl;
        this.concurrency = concurrency;
        this.batchSize = batchSize;
        this.mapper = mapper;
    }

    @Scheduled(fixedDelayString = "${simulator.interval-ms}", initialDelay = 5000)
    public void publishBatch() {
        if (!batchRunning.compareAndSet(false, true)) return;
        try {
            Semaphore permits = new Semaphore(concurrency);
            CountDownLatch finished = new CountDownLatch(batchSize);
            for (int i = 0; i < batchSize; i++) {
                workers.submit(() -> {
                    boolean acquired = false;
                    try {
                        permits.acquire();
                        acquired = true;
                        sendOne();
                    } catch (InterruptedException e) {
                        Thread.currentThread().interrupt();
                        failures.increment();
                    } finally {
                        if (acquired) permits.release();
                        finished.countDown();
                    }
                });
            }
            finished.await();
            log.info("Published synthetic sensor batch: size={}, concurrency={}, accepted={}, failures={}", batchSize, concurrency, sent.sum(), failures.sum());
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        } finally {
            batchRunning.set(false);
        }
    }

    private void sendOne() {
        ThreadLocalRandom random = ThreadLocalRandom.current();
        String assetId = DEPARTMENT_CODES[random.nextInt(DEPARTMENT_CODES.length)] + "-" + String.format("%04d", random.nextInt(1,25));
        try {
            var event = new SensorEvent(UUID.randomUUID().toString(), assetId, Integer.toString(random.nextInt(20,101)), Instant.now().toString());
            HttpRequest request = HttpRequest.newBuilder(URI.create(apiUrl + "/api/sensors/events"))
                .header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(mapper.writeValueAsString(event)))
                .build();
            HttpResponse<Void> response = client.send(request, HttpResponse.BodyHandlers.discarding());
            if (response.statusCode() == 202) sent.increment();
            else failures.increment();
        } catch (Exception e) {
            failures.increment();
            log.debug("Sensor event publish failed for asset {}: {}", assetId, e.getMessage());
        }
    }

    @PreDestroy
    public void stop() { workers.shutdown(); }

    private record SensorEvent(String eventId, String assetId, String reading, String observedAt) {}
}
