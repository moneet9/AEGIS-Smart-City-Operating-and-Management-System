package city.aegis.simulator;

import com.fasterxml.jackson.databind.ObjectMapper;
import city.aegis.shared.Department;
import com.fasterxml.jackson.core.type.TypeReference;
import jakarta.annotation.PreDestroy;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Instant;
import java.time.Duration;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Semaphore;
import java.util.concurrent.ThreadLocalRandom;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.LongAdder;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/** Asset-aware Seasonal Markov Autoregressive (ASMA) synthetic telemetry publisher. */
@Component
public class ConcurrentSensorPublisher {
    private static final Logger log = LoggerFactory.getLogger(ConcurrentSensorPublisher.class);
    private final String apiUrl;
    private final int concurrency;
    private final int batchSize;
    private final ObjectMapper mapper;
    private final HttpClient client = HttpClient.newHttpClient();
    private final ExecutorService workers = Executors.newVirtualThreadPerTaskExecutor();
    private final AtomicBoolean batchRunning = new AtomicBoolean();
    private final LongAdder sent = new LongAdder();
    private final LongAdder failures = new LongAdder();
    private final List<Asset> assets = createAssets();
    private final ConcurrentHashMap<String, Series> series = new ConcurrentHashMap<>();
    private volatile Map<String, Target> targets = Map.of();
    private record Target(String code, String mode, double percent) {}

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
            refreshTargets();
            List<Asset> batch = new ArrayList<>(assets);
            java.util.Collections.shuffle(batch);
            int count = Math.min(batchSize, batch.size());
            Semaphore permits = new Semaphore(concurrency);
            CountDownLatch finished = new CountDownLatch(count);
            for (int i = 0; i < count; i++) {
                Asset asset = batch.get(i);
                workers.submit(() -> {
                    boolean acquired = false;
                    try {
                        permits.acquire();
                        acquired = true;
                        sendOne(asset);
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
            log.info("Published ASMA sensor batch: size={}, concurrency={}, accepted={}, failures={}, modeledAssets={}", count, concurrency, sent.sum(), failures.sum(), assets.size());
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        } finally {
            batchRunning.set(false);
        }
    }

    private void refreshTargets() {
        try {
            HttpRequest request = HttpRequest.newBuilder(URI.create(apiUrl + "/api/simulation/targets"))
                .timeout(Duration.ofSeconds(5)).GET().build();
            HttpResponse<String> response = client.send(request, HttpResponse.BodyHandlers.ofString());
            if (response.statusCode() != 200) return;
            Map<String, Target> next = mapper.readValue(response.body(), new TypeReference<Map<String, Target>>() {});
            // The API owns target state. Run the bounded feedback step for AI departments.
            var adjusted = new java.util.HashMap<>(next);
            for (Target target : next.values()) {
                if (!"ai".equals(target.mode())) continue;
                HttpRequest optimize = HttpRequest.newBuilder(URI.create(apiUrl + "/api/simulation/targets/" + target.code() + "/optimize"))
                    .timeout(Duration.ofSeconds(5)).POST(HttpRequest.BodyPublishers.noBody()).build();
                HttpResponse<String> result = client.send(optimize, HttpResponse.BodyHandlers.ofString());
                if (result.statusCode() == 200) adjusted.put(target.code(), mapper.readValue(result.body(), Target.class));
            }
            targets = Map.copyOf(adjusted);
        } catch (Exception failure) {
            if (failure instanceof InterruptedException) Thread.currentThread().interrupt();
            log.debug("Simulation target refresh failed: {}", failure.getMessage());
        }
    }

    private void sendOne(Asset asset) {
        try {
            Department profile = Department.fromCode(asset.code);
            Series state = series.computeIfAbsent(asset.id, ignored -> new Series(profile.baseline));
            Instant observedAt = Instant.now();
            Reading reading = generate(asset, profile, state, observedAt);
            Target target = targets.get(asset.code);
            double percent = target == null ? 100 : Math.max(0, Math.min(100, target.percent()));
            // Zero is immediate. Other targets converge over successive sensor cycles.
            state.scale = percent == 0 ? 0 : state.scale + (percent / 100.0 - state.scale) * .55;
            double value = reading.value * state.scale;
            State status = percent == 0 ? State.NORMAL : reading.state;
            var event = new SensorEvent(UUID.randomUUID().toString(), asset.id,
                value, profile.unit, status.name(), observedAt.toString());
            HttpRequest request = HttpRequest.newBuilder(URI.create(apiUrl + "/api/sensors/events"))
                .header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(mapper.writeValueAsString(event)))
                .build();
            HttpResponse<Void> response = client.send(request, HttpResponse.BodyHandlers.discarding());
            if (response.statusCode() == 202) sent.increment(); else failures.increment();
        } catch (Exception e) {
            failures.increment();
            log.debug("ASMA event publish failed for asset {}: {}", asset.id, e.getMessage());
        }
    }

    private static Reading generate(Asset asset, Department p, Series s, Instant now) {
        ThreadLocalRandom random = ThreadLocalRandom.current();
        var time = now.atZone(ZoneId.of("Asia/Kolkata"));
        double hour = time.getHour() + time.getMinute() / 60.0;
        double daily = Math.sin((hour - 8) * 2 * Math.PI / 24.0);
        double annual = Math.cos((time.getDayOfYear() - 200) * 2 * Math.PI / 365.2425);
        double seasonalMean = p.baseline + p.dailyAmplitude * daily + p.annualAmplitude * annual;
        s.state = nextState(s.state, random);
        double stateShift = switch (s.state) { case NORMAL -> 0; case WARNING -> p.noise * 2.2; case CRITICAL -> p.noise * 5.0; };
        // Stable asset-specific calibration prevents every sensor sharing one identical baseline.
        double calibration = ((Math.floorMod(asset.id.hashCode(), 101) / 100.0) - 0.5) * p.noise;
        double innovation = random.nextGaussian() * p.noise * (s.state == State.NORMAL ? 0.75 : 1.25);
        double value = seasonalMean + calibration + stateShift + p.persistence * (s.value - seasonalMean) + innovation;
        if (s.state == State.CRITICAL && random.nextDouble() < 0.012) value += random.nextDouble(2.5, 5.0) * p.noise;
        // Count and flow sensors are nonnegative; ranges also keep rare faults physically bounded.
        value = Math.max(p.minimum, Math.min(p.maximum, value));
        s.value = value;
        return new Reading(value, s.state);
    }

    private static State nextState(State current, ThreadLocalRandom r) {
        double x = r.nextDouble();
        return switch (current) {
            case NORMAL -> x < 0.998 ? State.NORMAL : x < 0.9998 ? State.WARNING : State.CRITICAL;
            case WARNING -> x < 0.12 ? State.NORMAL : x < 0.96 ? State.WARNING : State.CRITICAL;
            case CRITICAL -> x < 0.03 ? State.NORMAL : x < 0.25 ? State.WARNING : State.CRITICAL;
        };
    }

    private static List<Asset> createAssets() {
        List<Asset> result = new ArrayList<>(Department.values().length * 24);
        for (Department department : Department.values()) for (int i = 1; i <= 24; i++) result.add(new Asset(department.name() + "-" + String.format("%04d", i), department.name()));
        return List.copyOf(result);
    }

    @PreDestroy
    public void stop() { workers.shutdown(); }

    private enum State { NORMAL, WARNING, CRITICAL }
    private record Asset(String id, String code) {}
    private record Reading(double value, State state) {}
    private record SensorEvent(String eventId, String assetId, double value, String unit, String status, String observedAt) {}
    private static final class Series {
        private volatile double value;
        private volatile State state = State.NORMAL;
        private volatile double scale = 1;
        private Series(double initial) { value = initial; }
    }
}
