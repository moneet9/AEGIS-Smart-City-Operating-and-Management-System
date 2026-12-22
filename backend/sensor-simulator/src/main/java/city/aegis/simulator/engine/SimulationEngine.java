package city.aegis.simulator.engine;

import city.aegis.shared.Department;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.SplittableRandom;
import java.util.UUID;
import java.util.function.Consumer;

public final class SimulationEngine {
    public record Config(long seed,double tauSeconds,double scaleTauSeconds,double dwellSeconds,
                         double incidentRatePerHour,double faultRatePerHour,double wardRatePerHour,long dropoutSeconds) {
        public Config(long seed,double tauSeconds,double scaleTauSeconds,double dwellSeconds,
                      double incidentRatePerHour,double faultRatePerHour,double wardRatePerHour) {
            this(seed,tauSeconds,scaleTauSeconds,dwellSeconds,incidentRatePerHour,faultRatePerHour,wardRatePerHour,1200);
        }
        public Config {
            if (tauSeconds<=0 || scaleTauSeconds<=0 || dwellSeconds<0 || incidentRatePerHour<0
                || faultRatePerHour<0 || wardRatePerHour<0 || dropoutSeconds<1) throw new IllegalArgumentException("Invalid engine configuration");
        }
    }
    public record Truth(String assetId,String type,Instant start,Instant end,String severity) {}
    public record Cycle(Instant time,Seasonality.Calendar calendar,WeatherFactors.Snapshot weather,double[][] means) {}
    public record Asset(String id,Department department,int ward) {
        private int number() { return Integer.parseInt(id.substring(id.indexOf('-')+1)); }
        public boolean floodGauge() {
            return department==Department.WF && number()%2==0;
        }
        public boolean transformerTemperature() { return department==Department.EL && number()%2==1; }
        public String unit() { return floodGauge()?"m":transformerTemperature()?"°C":department.unit; }
        public double sigma() { return floodGauge()?.08:department.noise; }
    }
    private enum Fault { STUCK, DRIFT, DROPOUT, SPIKE, DUPLICATE, LATE, MALFORMED }
    private record Episode(String type,Instant start,Instant end,double severity) {
        double envelope(Instant now) {
            double age=seconds(start,now), remaining=seconds(now,end), duration=seconds(start,end);
            return Math.max(0,Math.min(1,Math.min(age,remaining)/Math.max(1,duration*.25)));
        }
        boolean active(Instant now) { return now.isBefore(end); }
    }
    private static final class State {
        final SplittableRandom random;
        final double calibration;
        final StatusTracker status=new StatusTracker();
        Instant last,lastAttempt;
        double dev,scale=1,lastValue;
        boolean sampled;
        Episode incident,fault,wardSeen;
        State(long seed,Asset asset,double sigma) {
            random=new SplittableRandom(RandomMath.seed(seed,asset.id()));
            calibration=random.nextDouble(-.35,.35)*sigma;
            dev=RandomMath.normal(random)*sigma;
        }
    }
    private final Config config;
    private final Clock clock;
    private final Consumer<Truth> truth;
    private final WeatherFactors weather;
    private final FaultDistribution faults;
    private final SplittableRandom wardRandom;
    private final Map<String,State> states=new HashMap<>();
    private final Episode[] wardIncidents=new Episode[8];
    private Instant lastCycle;
    public SimulationEngine(Config config,Clock clock,Consumer<Truth> truth) {
        this(config,clock,truth,new FaultDistribution(FaultDistribution.DEFAULT));
    }
    public SimulationEngine(Config config,Clock clock,Consumer<Truth> truth,FaultDistribution faults) {
        this.config=config; this.clock=clock; this.truth=truth;
        this.faults=faults;
        weather=new WeatherFactors(config.seed());
        wardRandom=new SplittableRandom(RandomMath.seed(config.seed(),"ward-incidents"));
    }
    public Cycle beginCycle() {
        Instant now=clock.instant();
        double dt=lastCycle==null?0:Math.max(0,seconds(lastCycle,now));
        var calendar=Seasonality.at(now);
        var factors=weather.step(dt,calendar.annual());
        for(int i=0;i<8;i++) {
            if(wardIncidents[i]!=null && !wardIncidents[i].active(now)) wardIncidents[i]=null;
            if(wardIncidents[i]==null && wardRandom.nextDouble()<RandomMath.probability(config.wardRatePerHour()/3600,dt)) {
                Instant end=now.plusSeconds(120+wardRandom.nextInt(480));
                wardIncidents[i]=new Episode("WARD_INCIDENT",now,end,2+wardRandom.nextDouble()*3);
            }
        }
        lastCycle=now;
        double[][] means=new double[Department.values().length][8];
        for(Department d:Department.values()) for(int ward=0;ward<8;ward++)
            means[d.ordinal()][ward]=Seasonality.mean(d,calendar,factors,ward);
        return new Cycle(now,calendar,factors,means);
    }
    /** One asset sample may emit zero, one or two wire events. */
    public List<Map<String,Object>> sample(Asset asset,Cycle cycle,double percent) {
        if(asset.ward()<0 || asset.ward()>=8) throw new IllegalArgumentException("Invalid ward");
        Department d=asset.department();
        State s=states.computeIfAbsent(asset.id(),id->new State(config.seed(),asset,asset.sigma()));
        Instant now=cycle.time();
        double dt=s.last==null?0:Math.max(0,seconds(s.last,now));
        double hazardDt=s.lastAttempt==null?0:Math.max(0,seconds(s.lastAttempt,now));
        s.lastAttempt=now;
        if(s.incident!=null && !s.incident.active(now)) s.incident=null;
        if(s.fault!=null && !s.fault.active(now)) s.fault=null;
        if(s.incident==null && s.random.nextDouble()<RandomMath.probability(config.incidentRatePerHour()/3600,hazardDt)) {
            boolean severe=s.random.nextDouble()<.2;
            s.incident=episode(asset.id(),severe?"FAULT":"DEGRADED",now,60+s.random.nextInt(240),
                severe?5:2.5,severe?"critical":"warning");
        }
        if(s.fault==null && s.random.nextDouble()<RandomMath.probability(config.faultRatePerHour()/3600,hazardDt)) {
            Fault[] choices=Fault.values();
            Fault f=choices[faults.sample(s.random)];
            boolean single=f==Fault.SPIKE || f==Fault.DUPLICATE || f==Fault.LATE || f==Fault.MALFORMED;
            String severity=switch(f) { case DROPOUT -> "critical"; case DUPLICATE,LATE -> "info"; default -> "warning"; };
            long duration=single?0:f==Fault.DROPOUT
                ? config.dropoutSeconds()+s.random.nextLong(Math.max(1,config.dropoutSeconds()/2))
                : 30+s.random.nextInt(150);
            s.fault=episode(asset.id(),f.name(),now,duration,1,severity);
        }
        // A zero-duration episode is a one-sample fault.
        Episode fault=s.fault;
        if(fault!=null && fault.type().equals("DROPOUT")) return List.of();
        s.last=now;
        Episode ward=wardIncidents[asset.ward()];
        if(ward!=null && ward!=s.wardSeen) {
            truth.accept(new Truth(asset.id(),ward.type(),ward.start(),ward.end(),"warning"));
            s.wardSeen=ward;
        }
        s.dev=OrnsteinUhlenbeck.step(s.dev,dt,config.tauSeconds(),asset.sigma(),s.random);
        double mean=cycle.means()[d.ordinal()][asset.ward()];
        if(asset.transformerTemperature()) mean+=2*cycle.weather().heat();
        double shift=shift(s.incident,now,asset.sigma())+shift(ward,now,asset.sigma());
        double raw=mean+s.calibration+shift+s.dev;
        if(asset.floodGauge()) {
            raw=RandomMath.softBounds(.35+2.4*cycle.weather().rainLevel()+.06*cycle.weather().wards()[asset.ward()]
                +s.calibration+shift+s.dev,0,5,.03);
        } else if(d==Department.WF) {
            raw=cycle.weather().rainIntensity()==0 ? 0 :
                cycle.weather().rainIntensity()*Math.exp(.12*cycle.weather().wards()[asset.ward()]+s.calibration*.03)+Math.max(0,shift);
        } else if(d==Department.TR || d==Department.VP) {
            raw=Math.max(0,raw);
        } else {
            raw=RandomMath.softBounds(raw,d.minimum,d.maximum,Math.max(.001,d.noise*.15));
        }
        double target=Math.max(0,Math.min(100,percent))/100;
        s.scale=target+(s.scale-target)*Math.exp(-dt/config.scaleTauSeconds());
        if(target==0 && s.scale<.00001) s.scale=0;
        double value=(d==Department.TR || d==Department.VP)
            ? RandomMath.poisson(Math.max(0,raw*s.scale),s.random) : raw*s.scale;
        if(fault!=null) {
            switch(Fault.valueOf(fault.type())) {
                case STUCK -> { if(s.sampled) value=s.lastValue; }
                case DRIFT -> value+=asset.sigma()*3* Math.max(0,Math.min(1,seconds(fault.start(),now)/Math.max(1,seconds(fault.start(),fault.end()))));
                case SPIKE -> value+=asset.sigma()*10;
                default -> {}
            }
        }
        s.lastValue=value; s.sampled=true;
        String status=s.status.update(d,value,now,config.dwellSeconds(),asset.floodGauge()).name();
        Instant observed=fault!=null && fault.type().equals("LATE") ? now.minusSeconds(30+s.random.nextInt(270)) : now;
        Map<String,Object> event=new LinkedHashMap<>();
        event.put("eventId",new UUID(s.random.nextLong(),s.random.nextLong()).toString());
        event.put("assetId",asset.id()); event.put("value",value); event.put("unit",asset.unit());
        event.put("status",status); event.put("observedAt",
            fault!=null && fault.type().equals("MALFORMED") ? "invalid-instant" : observed.toString());
        if(fault!=null && fault.type().equals("DUPLICATE")) return List.of(event,new LinkedHashMap<>(event));
        return List.of(event);
    }
    private Episode episode(String asset,String type,Instant start,long duration,double severity,String label) {
        Instant end=start.plusSeconds(duration);
        truth.accept(new Truth(asset,type,start,end,label));
        return new Episode(type,start,end,severity);
    }
    private static double shift(Episode episode,Instant now,double sigma) {
        return episode==null || !episode.active(now) ? 0 : sigma*episode.severity()*episode.envelope(now);
    }
    private static double seconds(Instant a,Instant b) { return Duration.between(a,b).toNanos()/1e9; }
    public static List<Asset> assets() {
        List<Asset> assets=new ArrayList<>();
        for(Department d:Department.values()) for(int i=0;i<24;i++)
            assets.add(new Asset(d.name()+"-"+String.format(java.util.Locale.ROOT,"%04d",i+1),d,(i+d.ordinal())%8));
        return List.copyOf(assets);
    }
}
