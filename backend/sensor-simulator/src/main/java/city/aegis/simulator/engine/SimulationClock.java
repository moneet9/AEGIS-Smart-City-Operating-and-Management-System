package city.aegis.simulator.engine;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;

/** Virtual time for repeatable runs. Live runs use Clock.systemUTC(). */
public final class SimulationClock extends Clock {
    private Instant instant;
    public SimulationClock(Instant start) { instant=start; }
    public void advance(Duration step) {
        if(step.isNegative()) throw new IllegalArgumentException("Negative clock step");
        instant=instant.plus(step);
    }
    @Override public ZoneId getZone() { return ZoneOffset.UTC; }
    @Override public Clock withZone(ZoneId zone) { return Clock.fixed(instant,zone); }
    @Override public Instant instant() { return instant; }
}
