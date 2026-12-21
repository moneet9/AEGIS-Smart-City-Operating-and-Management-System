package city.aegis;

import java.util.LinkedHashMap;
import java.util.Map;
import org.springframework.stereotype.Service;

/** Targets for synthetic sensors only. State lasts for the API process lifetime. */
@Service
public class SimulationControlService {
    public record Target(String code, String mode, double percent) {}
    private static final String[] CODES = {
        "AQ","WQ","NS","LP","PI","EL","WS","SL","GI","TR","VP","IN","WM","HE","WF","MS"
    };
    private final Map<String, Target> targets = new LinkedHashMap<>();

    public SimulationControlService() {
        for (String code : CODES) targets.put(code, new Target(code, "manual", 100));
    }

    public synchronized Map<String, Target> all() {
        return Map.copyOf(targets);
    }

    public synchronized Target update(String code, String mode, double percent) {
        if (!targets.containsKey(code) || !("manual".equals(mode) || "ai".equals(mode))
            || !Double.isFinite(percent) || percent < 0 || percent > 100) {
            throw new IllegalArgumentException("Unknown department, mode or target");
        }
        Target next = new Target(code, mode, percent);
        targets.put(code, next);
        return next;
    }

    /** Bounded feedback controller for synthetic output, using observed target error. */
    public synchronized void adjust(String code, double observedPercent) {
        Target current = targets.get(code);
        if (current == null || !current.mode().equals("ai") || !Double.isFinite(observedPercent)) return;
        double error = 75 - observedPercent;
        double next = Math.max(0, Math.min(100, current.percent() + Math.max(-3, Math.min(3, error * .15))));
        targets.put(code, new Target(code, "ai", next));
    }
}
