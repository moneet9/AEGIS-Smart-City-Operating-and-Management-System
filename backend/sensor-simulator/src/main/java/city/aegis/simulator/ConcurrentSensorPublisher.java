package city.aegis.simulator;

import com.fasterxml.jackson.databind.ObjectMapper;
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
    private static final String[] CODES = {"AQ","WQ","NS","LP","PI","EL","WS","SL","GI","TR","VP","IN","WM","HE","WF","MS"};
    private static final Map<String, Profile> PROFILES = Map.ofEntries(
        Map.entry("AQ", new Profile("µg/m³", 18, 5, 1.3, 0.8, 0, 220, 0.93)),
        Map.entry("WQ", new Profile("mg/L", 0.75, 0.12, 0.025, 0.025, 0, 2.5, 0.94)),
        Map.entry("NS", new Profile("dB", 48, 9, 1, 3, 25, 120, 0.82)),
        Map.entry("LP", new Profile("lux", 180, 130, 5, 35, 0, 1200, 0.91)),
        Map.entry("PI", new Profile("ppm", 35, 12, 1, 2, 0, 500, 0.94)),
        Map.entry("EL", new Profile("°C", 54, 6, 0.4, 1.2, 15, 110, 0.97)),
        Map.entry("WS", new Profile("L/s", 52, 12, 1.5, 3, 0, 140, 0.90)),
        Map.entry("SL", new Profile("W", 42, 7, 1, 2, 0, 90, 0.96)),
        Map.entry("GI", new Profile("bar", 4.2, 0.25, 0.05, 0.08, 0, 10, 0.97)),
        Map.entry("TR", new Profile("veh/min", 34, 25, 2, 6, 0, 220, 0.80)),
        Map.entry("VP", new Profile("vehicles", 18, 15, 1, 4, 0, 120, 0.88)),
        Map.entry("IN", new Profile("°C", 24, 3, 0.8, 0.8, -5, 80, 0.96)),
        Map.entry("WM", new Profile("kg", 26, 20, 2, 5, 0, 240, 0.84)),
        Map.entry("HE", new Profile("bpm", 76, 12, 1, 4, 35, 190, 0.92)),
        Map.entry("WF", new Profile("mm/h", 0.6, 2.8, 0.5, 1.2, 0, 180, 0.80)),
        Map.entry("MS", new Profile("kWh", 18, 7, 1, 2, 0, 100, 0.96))
    );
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
            Profile profile = PROFILES.get(asset.code);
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

    private static Reading generate(Asset asset, Profile p, Series s, Instant now) {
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
        List<Asset> result = new ArrayList<>(CODES.length * 24);
        for (String code : CODES) for (int i = 1; i <= 24; i++) result.add(new Asset(code + "-" + String.format("%04d", i), code));
        return List.copyOf(result);
    }

    @PreDestroy
    public void stop() { workers.shutdown(); }

    private enum State { NORMAL, WARNING, CRITICAL }
    private record Profile(String unit, double baseline, double dailyAmplitude, double annualAmplitude,
                           double noise, double minimum, double maximum, double persistence) {}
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
