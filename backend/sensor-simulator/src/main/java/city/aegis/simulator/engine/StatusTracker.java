package city.aegis.simulator.engine;

import city.aegis.shared.Department;
import java.time.Instant;

/** Value thresholds, hysteresis and minimum dwell before a state change. */
public final class StatusTracker {
    public enum Status { NORMAL, WARNING, CRITICAL }
    private Status status=Status.NORMAL, candidate=Status.NORMAL;
    private Instant candidateSince;
    public Status update(Department d,double value,Instant now,double dwellSeconds) {
        return update(d,value,now,dwellSeconds,false);
    }
    public Status update(Department d,double value,Instant now,double dwellSeconds,boolean floodGauge) {
        double warning=floodGauge?1.8:d.baseline+2.5*d.noise, critical=floodGauge?2.8:d.baseline+5*d.noise;
        double hysteresis=floodGauge?.15:Math.max(.1,d.noise*.6);
        Status desired;
        if (value>=critical || (status==Status.CRITICAL && value>=critical-hysteresis)) desired=Status.CRITICAL;
        else if (value>=warning || (status!=Status.NORMAL && value>=warning-hysteresis)) desired=Status.WARNING;
        else desired=Status.NORMAL;
        // Low readings can also be abnormal for these metrics.
        if (d==Department.WQ || d==Department.HE) {
            if (value<d.baseline*.45) desired=Status.CRITICAL;
            else if (value<d.baseline*.7 && desired==Status.NORMAL) desired=Status.WARNING;
        }
        if (desired!=candidate) { candidate=desired; candidateSince=now; }
        if (candidateSince==null) candidateSince=now;
        if (java.time.Duration.between(candidateSince,now).toMillis()/1000.0>=dwellSeconds) status=candidate;
        return status;
    }
}
