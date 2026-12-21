package city.aegis;

import city.aegis.shared.Department;
import java.util.LinkedHashMap;
import java.util.Map;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

@Service
public class SimulationControlService {
    public record Target(String code, String mode, double percent) {}
    private final Map<String, Target> local = new LinkedHashMap<>();
    private final JdbcTemplate jdbc;
    private boolean initialized;

    // The no-argument constructor supports isolated unit tests.
    public SimulationControlService() {
        this.jdbc=null;
        for (Department d:Department.values()) local.put(d.name(),new Target(d.name(),"manual",100));
    }
    @Autowired
    public SimulationControlService(JdbcTemplate jdbc) {
        this.jdbc=jdbc;
        for (Department d:Department.values()) local.put(d.name(),new Target(d.name(),"manual",100));
    }
    private void initialize() {
        if (jdbc == null || initialized) return;
        for (Department d:Department.values()) {
            try {
                jdbc.update("insert into simulation_targets(department_code,control_mode,target_percent) values(?,'manual',100)",d.name());
            } catch (DuplicateKeyException existing) {
                // Another API instance or a prior run already created this target.
            }
        }
        initialized=true;
    }
    public synchronized Map<String,Target> all() {
        initialize();
        if (jdbc == null) return Map.copyOf(local);
        Map<String,Target> result=new LinkedHashMap<>();
        jdbc.query("select department_code,control_mode,target_percent from simulation_targets",rs->{
            Target t=new Target(rs.getString(1),rs.getString(2),rs.getDouble(3));
            result.put(t.code(),t);
        });
        return Map.copyOf(result);
    }
    public synchronized Target update(String code,String mode,double percent) {
        Department.fromCode(code);
        if (!("manual".equals(mode)||"ai".equals(mode)) || !Double.isFinite(percent) || percent<0 || percent>100)
            throw new IllegalArgumentException("Invalid mode or target");
        initialize();
        Target next=new Target(code,mode,Math.round(percent*10000)/10000.0);
        if (jdbc == null) local.put(code,next);
        else jdbc.update("update simulation_targets set control_mode=?,target_percent=?,updated_at=systimestamp where department_code=?",
            mode,next.percent(),code);
        return next;
    }
    public synchronized void adjust(String code,double observedPercent) {
        Target current=all().get(code);
        if (current==null || !current.mode().equals("ai") || !Double.isFinite(observedPercent)) return;
        double next=Math.max(0,Math.min(100,current.percent()+Math.max(-3,Math.min(3,(75-observedPercent)*.15))));
        next=Math.round(next*10000)/10000.0;
        if (jdbc==null) local.put(code,new Target(code,"ai",next));
        else jdbc.update("update simulation_targets set target_percent=?,updated_at=systimestamp "
            +"where department_code=? and control_mode='ai' and target_percent=?",next,code,current.percent());
    }
}
