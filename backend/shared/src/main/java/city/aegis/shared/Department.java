package city.aegis.shared;

import java.util.Arrays;

/** Shared synthetic department catalog for the API and publisher. */
public enum Department {
    AQ("air", "PM sensor", "AQ station", "µg/m³", 18,5,1.3,.8,0,220,.93),
    WQ("water-quality", "pH probe", "Chlorine meter", "mg/L", .75,.12,.025,.025,0,2.5,.94),
    NS("noise", "Noise meter", "Acoustic node", "dB", 48,9,1,3,25,120,.82),
    LP("light-pollution", "Sky sensor", "Lux meter", "lux", 180,130,5,35,0,1200,.91),
    PI("pollution", "Composite node", "Emission sensor", "ppm", 35,12,1,2,0,500,.94),
    EL("electricity", "Transformer temperature", "Feeder load", "MW", 54,6,.4,1.2,15,110,.97),
    WS("water-supply", "Pumping station", "Flow meter", "L/s", 52,12,1.5,3,0,140,.90),
    SL("street-lighting", "LED luminaire", "Controller", "W", 42,7,1,2,0,90,.96),
    GI("gas-industry", "Gas detector", "Stack monitor", "bar", 4.2,.25,.05,.08,0,10,.97),
    TR("traffic", "Signal", "Loop detector", "veh/min", 34,25,2,6,0,220,.80),
    VP("vehicles", "Parking gateway", "ANPR camera", "vehicles", 18,15,1,4,0,120,.88),
    IN("infrastructure", "Building", "Bridge sensor", "°C", 24,3,.8,.8,-5,80,.96),
    WM("waste", "Smart bin", "Collection vehicle", "kg", 26,20,2,5,0,240,.84),
    HE("health", "Ambulance", "Emergency hub", "bpm", 76,12,1,4,35,190,.92),
    WF("weather", "Rain gauge", "Flood sensor", "mm/h", .6,2.8,.5,1.2,0,180,.80),
    MS("municipal", "Service kiosk", "Billing node", "kWh", 18,7,1,2,0,100,.96);

    public final String slug, firstType, secondType, unit;
    public final double baseline, dailyAmplitude, annualAmplitude, noise, minimum, maximum, persistence;
    Department(String slug, String firstType, String secondType, String unit, double baseline,
               double dailyAmplitude, double annualAmplitude, double noise, double minimum,
               double maximum, double persistence) {
        this.slug=slug; this.firstType=firstType; this.secondType=secondType; this.unit=unit;
        this.baseline=baseline; this.dailyAmplitude=dailyAmplitude; this.annualAmplitude=annualAmplitude;
        this.noise=noise; this.minimum=minimum; this.maximum=maximum; this.persistence=persistence;
    }
    public static Department fromCode(String code) {
        return Arrays.stream(values()).filter(d -> d.name().equals(code)).findFirst()
            .orElseThrow(() -> new IllegalArgumentException("Unknown department"));
    }
}
