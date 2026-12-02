package city.aegis;

import static city.aegis.CityModels.*;

import java.util.ArrayList;
import java.util.List;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

@Component
public class CitySeeder implements ApplicationRunner {
    private static final String[] DEPARTMENTS = {"air","water-quality","noise","light-pollution","pollution","electricity","water-supply","street-lighting","gas-industry","traffic","vehicles","infrastructure","waste","health","weather","municipal"};
    private static final String[] CODES = {"AQ","WQ","NS","LP","PI","EL","WS","SL","GI","TR","VP","IN","WM","HE","WF","MS"};
    private static final String[][] TYPES = {{"PM sensor","AQ station"},{"pH probe","Chlorine meter"},{"Noise meter","Acoustic node"},{"Sky sensor","Lux meter"},{"Composite node","Emission sensor"},{"Transformer","Feeder"},{"Pumping station","Flow meter"},{"LED luminaire","Controller"},{"Gas detector","Stack monitor"},{"Signal","Loop detector"},{"Parking gateway","ANPR camera"},{"Building","Bridge sensor"},{"Smart bin","Collection vehicle"},{"Ambulance","Emergency hub"},{"Rain gauge","Flood sensor"},{"Service kiosk","Billing node"}};
    private static final String[] WARDS = {"Central","North","South","East","West","Riverside","Industrial","Old City"};
    private final JdbcTemplate jdbc;
    public CitySeeder(JdbcTemplate jdbc) { this.jdbc = jdbc; }

    @Override @Transactional
    public void run(ApplicationArguments args) {
        if (jdbc.queryForObject("select count(*) from city_assets", Long.class) > 0) return;
        List<Object[]> assets = new ArrayList<>();
        for (int d=0; d<DEPARTMENTS.length; d++) for (int i=0; i<24; i++) {
            String status = switch ((i*3+d)%7) { case 4 -> "Warning"; case 5 -> "Critical"; case 6 -> "Offline"; default -> "Operational"; };
            int health = status.equals("Operational") ? 88+i%12 : status.equals("Warning") ? 68+i%12 : status.equals("Critical") ? 42+i%15 : 0;
            String id=CODES[d]+"-"+String.format("%04d",i+1), type=TYPES[d][i%2];
            String reading = status.equals("Offline") ? "No data" : String.valueOf(42+(i*13+d*7)%56)+(i%3==0?"%":"");
            String updated = status.equals("Offline") ? "24m ago" : (1+(i+d)%9)+"m ago";
            assets.add(new Object[]{id,type+" "+String.format("%02d",i+1),DEPARTMENTS[d],WARDS[(i+d)%8],type,status,reading,updated,health});
        }
        jdbc.batchUpdate("insert into city_assets(asset_id,name,department,ward,asset_type,status,reading,updated_at,health) values(?,?,?,?,?,?,?,?,?)", assets);
        jdbc.batchUpdate("insert into city_alerts(alert_id,title,department,ward,severity,status,event_time,asset_id,owner) values(?,?,?,?,?,?,?,?,?)", List.of(
            new Object[]{"ALT-2408","Transformer temperature above threshold","electricity","Industrial","critical","Open","2m ago","EL-0009",""},
            new Object[]{"ALT-2407","Flood level rising rapidly","weather","Riverside","critical","Acknowledged","6m ago","WF-0018","Maya Rao"},
            new Object[]{"ALT-2406","Residual chlorine below target","water-quality","North","warning","Open","11m ago","WQ-0006",""},
            new Object[]{"ALT-2405","Signal controller not responding","traffic","Central","warning","Open","18m ago","TR-0014",""},
            new Object[]{"ALT-2404","Emergency response SLA at risk","health","Old City","warning","Acknowledged","24m ago","HE-0011","Arun Das"},
            new Object[]{"ALT-2403","Air quality sensor communication lost","air","West","offline","Open","31m ago","AQ-0021",""}));
        jdbc.batchUpdate("insert into work_orders(work_order_id,title,asset_id,ward,priority,status,assignee,due) values(?,?,?,?,?,?,?,?)", List.of(
            new Object[]{"WO-1048","Inspect transformer cooling bank","EL-0009","Industrial","Critical","In progress","Grid Team 2","Today, 16:30"},
            new Object[]{"WO-1047","Calibrate chlorine probe","WQ-0006","North","High","Open","Water Ops","Today, 18:00"},
            new Object[]{"WO-1046","Replace signal controller PSU","TR-0014","Central","High","Blocked","Traffic Field 1","Tomorrow"},
            new Object[]{"WO-1045","Clear storm drain debris","WF-0018","Riverside","Critical","In progress","Flood Unit","Today, 15:00"},
            new Object[]{"WO-1044","Smart bin battery replacement","WM-0017","East","Medium","Complete","Waste Route 4","Completed"}));
        jdbc.batchUpdate("insert into command_approvals(approval_id,command,asset_id,requested_by,requested_at,request_reason,risk,status) values(?,?,?,?,?,?,?,?)", List.of(
            new Object[]{"APR-773","Isolate feeder F-12","EL-0012","Nina Shah","4m ago","Prevent cascade failure during inspection.","High","Pending"},
            new Object[]{"APR-772","Override signal plan","TR-0004","Kabir Mehta","12m ago","Reduce congestion during a scheduled event.","Medium","Pending"},
            new Object[]{"APR-771","Start backup pump","WS-0007","Maya Rao","23m ago","Maintain water pressure during maintenance.","Medium","Pending"}));
    }
}
