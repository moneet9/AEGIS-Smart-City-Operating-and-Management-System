package city.aegis;

import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.regex.Pattern;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/** Opt-in destructive retention for whole monthly partitions only. */
@Component
@ConditionalOnProperty(prefix="aegis.retention",name="enabled",havingValue="true")
public class SensorRetentionJob {
    private static final Logger log=LoggerFactory.getLogger(SensorRetentionJob.class);
    private static final Pattern DATE=Pattern.compile("\\d{4}-\\d{2}-\\d{2}");
    private final JdbcTemplate jdbc;
    private final int months;
    public SensorRetentionJob(JdbcTemplate jdbc,@Value("${aegis.retention.months:12}") int months) {
        this.jdbc=jdbc; this.months=months;
    }
    private record Partition(String name,String upperBound) {}
    @Scheduled(cron="${aegis.retention.cron:0 0 3 * * SUN}",zone="UTC")
    public void prune() {
        if (months<2) throw new IllegalArgumentException("Retention must be at least two months");
        LocalDate cutoff=LocalDate.now(ZoneOffset.UTC).withDayOfMonth(1).minusMonths(months);
        var partitions=jdbc.query("select partition_name,high_value from user_tab_partitions where table_name='SENSOR_EVENTS'",
            (rs,n)->new Partition(rs.getString(1),rs.getString(2)));
        for (Partition p:partitions) {
            if (p.name().equals("P_SENSOR_EVENTS_HISTORY") || !p.name().matches("[A-Z0-9_$#]+") || p.upperBound()==null) continue;
            var date=DATE.matcher(p.upperBound());
            if (date.find() && !LocalDate.parse(date.group()).isAfter(cutoff)) {
                log.info("Dropping expired sensor partition {}",p.name());
                jdbc.execute("alter table sensor_events drop partition "+p.name()+" update global indexes");
            }
        }
    }
}
