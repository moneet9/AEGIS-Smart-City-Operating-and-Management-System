package city.aegis.simulator.engine;

import city.aegis.shared.Department;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.SplittableRandom;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class SimulationEngineTest {
    private static final Instant START=Instant.parse("2026-07-06T03:30:00Z");

    @Test void ouHasConfiguredStationarySpreadWithIrregularSteps() {
        var random=new SplittableRandom(42);
        double value=0,sum=0,squares=0;
        int n=100000;
        for(int i=0;i<n;i++) {
            double dt=switch(i%3) { case 0 -> 1; case 1 -> 50; default -> 300; };
            value=OrnsteinUhlenbeck.step(value,dt,120,2,random);
            sum+=value; squares+=value*value;
        }
        assertEquals(0,sum/n,.08);
        assertEquals(4,squares/n-Math.pow(sum/n,2),.2);
    }
    @Test void seededClockAndTargetsProduceIdenticalEventsAndTruth() {
        var aClock=new SimulationClock(START); var bClock=new SimulationClock(START);
        var aTruth=new ArrayList<SimulationEngine.Truth>(); var bTruth=new ArrayList<SimulationEngine.Truth>();
        var config=new SimulationEngine.Config(42,120,30,20,100,100,100);
        var a=new SimulationEngine(config,aClock,aTruth::add);
        var b=new SimulationEngine(config,bClock,bTruth::add);
        for(int i=0;i<50;i++) {
            var ac=a.beginCycle(); var bc=b.beginCycle();
            for(var asset:SimulationEngine.assets())
                assertEquals(a.sample(asset,ac,70),b.sample(asset,bc,70));
            aClock.advance(Duration.ofSeconds(40)); bClock.advance(Duration.ofSeconds(40));
        }
        assertEquals(aTruth,bTruth);
        assertFalse(aTruth.isEmpty());
    }
    @Test void faultsAreRecordedAndCanDropOrDuplicateEvents() {
        var clock=new SimulationClock(START);
        var truth=new ArrayList<SimulationEngine.Truth>();
        var engine=new SimulationEngine(new SimulationEngine.Config(5,120,30,0,10000,10000,10000),clock,truth::add);
        boolean dropout=false,duplicate=false,malformed=false;
        for(int i=0;i<100;i++) {
            var cycle=engine.beginCycle();
            for(var asset:SimulationEngine.assets()) {
                var events=engine.sample(asset,cycle,100);
                dropout|=events.isEmpty(); duplicate|=events.size()==2;
                malformed|=events.stream().anyMatch(e->"invalid-instant".equals(e.get("observedAt")));
            }
            clock.advance(Duration.ofSeconds(60));
        }
        var types=new HashSet<String>(); truth.forEach(t->types.add(t.type()));
        assertTrue(types.containsAll(java.util.Set.of("DEGRADED","FAULT","WARD_INCIDENT","STUCK","DRIFT","DROPOUT","SPIKE","DUPLICATE","LATE","MALFORMED")));
        assertTrue(dropout && duplicate && malformed);
    }
    @Test void statusRequiresDwellAndCountsAreIntegers() {
        var tracker=new StatusTracker();
        assertEquals(StatusTracker.Status.NORMAL,tracker.update(Department.EL,100,START,20));
        assertEquals(StatusTracker.Status.CRITICAL,tracker.update(Department.EL,100,START.plusSeconds(21),20));
        assertEquals(StatusTracker.Status.CRITICAL,tracker.update(Department.EL,54,START.plusSeconds(22),20));
        assertEquals(StatusTracker.Status.NORMAL,tracker.update(Department.EL,54,START.plusSeconds(43),20));
        var clock=new SimulationClock(START);
        var engine=new SimulationEngine(new SimulationEngine.Config(1,120,30,0,0,0,0),clock,t->{});
        var traffic=SimulationEngine.assets().stream().filter(a->a.department()==Department.TR).findFirst().orElseThrow();
        var value=(Number)engine.sample(traffic,engine.beginCycle(),100).getFirst().get("value");
        assertEquals(Math.rint(value.doubleValue()),value.doubleValue());
    }
    @Test void zeroTargetRampsAndFloodUsesMeters() {
        var clock=new SimulationClock(START);
        var engine=new SimulationEngine(new SimulationEngine.Config(1,120,30,0,0,0,0),clock,t->{});
        var water=SimulationEngine.assets().stream().filter(a->a.department()==Department.WS).findFirst().orElseThrow();
        var first=engine.sample(water,engine.beginCycle(),0).getFirst();
        clock.advance(Duration.ofSeconds(30));
        var second=engine.sample(water,engine.beginCycle(),0).getFirst();
        assertTrue(((Number)first.get("value")).doubleValue()>((Number)second.get("value")).doubleValue());
        assertTrue(SimulationEngine.assets().stream().anyMatch(a->a.floodGauge()&&a.unit().equals("m")));
    }
}
