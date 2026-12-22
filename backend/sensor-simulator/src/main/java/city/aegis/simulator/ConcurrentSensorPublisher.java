package city.aegis.simulator;

import city.aegis.simulator.engine.*;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.annotation.PreDestroy;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.core.env.Environment;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Component
public class ConcurrentSensorPublisher {
    private static final Logger log=LoggerFactory.getLogger(ConcurrentSensorPublisher.class);
    private record Target(String code,String mode,double percent) {}
    private final String apiUrl;
    private final int batchSize;
    private final long intervalMs;
    private final ObjectMapper mapper;
    private final HttpClient client=HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5)).build();
    private final List<SimulationEngine.Asset> assets=SimulationEngine.assets();
    private final SimulationEngine engine;
    private final TruthCsv truth;
    private final SimulationClock virtualClock;
    private List<Map<String,Object>> pending=List.of();
    private int cursor;

    public ConcurrentSensorPublisher(Environment env,ObjectMapper mapper) {
        this.mapper=mapper;
        apiUrl=env.getProperty("simulator.api-url","http://localhost:8080").replaceAll("/$","");
        batchSize=env.getProperty("simulator.batch-size",Integer.class,100);
        intervalMs=env.getProperty("simulator.interval-ms",Long.class,10000L);
        if(batchSize<1 || batchSize>384 || intervalMs<1) throw new IllegalArgumentException("Invalid batch size or interval");
        String start=env.getProperty("simulator.start-instant","");
        virtualClock=start.isBlank()?null:new SimulationClock(Instant.parse(start));
        Clock clock=virtualClock==null?Clock.systemUTC():virtualClock;
        var config=new SimulationEngine.Config(
            env.getProperty("simulator.seed",Long.class,42L),
            env.getProperty("simulator.tau-seconds",Double.class,120.0),
            env.getProperty("simulator.scale-tau-seconds",Double.class,30.0),
            env.getProperty("simulator.dwell-seconds",Double.class,20.0),
            env.getProperty("simulator.incident-rate-per-hour",Double.class,.12),
            env.getProperty("simulator.fault-rate-per-hour",Double.class,.08),
            env.getProperty("simulator.ward-rate-per-hour",Double.class,.3),
            env.getProperty("simulator.dropout-seconds",Long.class,1200L));
        truth=new TruthCsv(Path.of(env.getProperty("simulator.truth-path","data/simulation-truth.csv")));
        engine=new SimulationEngine(config,clock,truth,new FaultDistribution(
            env.getProperty("simulator.fault-weights",FaultDistribution.DEFAULT)));
    }

    @Scheduled(fixedDelayString="${simulator.interval-ms}",initialDelay=5000)
    public synchronized void publishBatch() {
        try {
            if(pending.isEmpty()) {
                Map<String,Target> targets=targets();
                var cycle=engine.beginCycle();
                List<Map<String,Object>> events=new ArrayList<>();
                for(int i=0;i<batchSize;i++) {
                    var asset=assets.get(cursor);
                    Target target=targets.get(asset.department().name());
                    events.addAll(engine.sample(asset,cycle,target==null?100:target.percent()));
                    cursor=(cursor+1)%assets.size();
                }
                pending=List.copyOf(events);
                if(virtualClock!=null) virtualClock.advance(Duration.ofMillis(intervalMs));
            }
            if(pending.isEmpty()) return;
            var request=HttpRequest.newBuilder(URI.create(apiUrl+"/api/sensors/events/batch"))
                .timeout(Duration.ofSeconds(60)).header("Content-Type","application/json")
                .POST(HttpRequest.BodyPublishers.ofString(mapper.writeValueAsString(Map.of("events",pending)))).build();
            var response=client.send(request,HttpResponse.BodyHandlers.ofString());
            if(response.statusCode()/100!=2) throw new IllegalStateException("Batch HTTP "+response.statusCode());
            log.info("Sensor batch result {}",response.body());
            pending=List.of();
        } catch(Exception failure) {
            if(failure instanceof InterruptedException) Thread.currentThread().interrupt();
            log.warn("Sensor batch unavailable; retaining pending events for retry: {}",failure.getMessage());
        }
    }
    private Map<String,Target> targets() throws Exception {
        var request=HttpRequest.newBuilder(URI.create(apiUrl+"/api/simulation/targets"))
            .timeout(Duration.ofSeconds(5)).GET().build();
        var response=client.send(request,HttpResponse.BodyHandlers.ofString());
        if(response.statusCode()!=200) throw new IllegalStateException("Target API unavailable");
        Map<String,Target> result=mapper.readValue(response.body(),new TypeReference<Map<String,Target>>(){});
        for(Target t:List.copyOf(result.values())) {
            if(!"ai".equals(t.mode())) continue;
            var optimize=HttpRequest.newBuilder(URI.create(apiUrl+"/api/simulation/targets/"+t.code()+"/optimize"))
                .timeout(Duration.ofSeconds(5)).POST(HttpRequest.BodyPublishers.noBody()).build();
            var updated=client.send(optimize,HttpResponse.BodyHandlers.ofString());
            if(updated.statusCode()==200) result.put(t.code(),mapper.readValue(updated.body(),Target.class));
        }
        return result;
    }
    @PreDestroy public void stop() { truth.close(); }
}
