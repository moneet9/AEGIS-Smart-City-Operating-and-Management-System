package city.aegis.simulator.engine;

import city.aegis.shared.Department;
import java.time.Instant;
import java.time.ZoneId;
import java.time.DayOfWeek;

public final class Seasonality {
    private static final ZoneId CITY=ZoneId.of("Asia/Kolkata");
    private Seasonality() {}
    public record Calendar(double hour,double annual,boolean weekend,double rush,double daylight,double heat) {}
    public static Calendar at(Instant instant) {
        var t=instant.atZone(CITY);
        double hour=t.getHour()+t.getMinute()/60.0+t.getSecond()/3600.0;
        double annual=Math.cos(2*Math.PI*(t.getDayOfYear()-200)/365.2425);
        boolean weekend=t.getDayOfWeek()==DayOfWeek.SATURDAY || t.getDayOfWeek()==DayOfWeek.SUNDAY;
        double rush=(peak(hour,9,1.5)+peak(hour,18.5,1.8))*(weekend?.52:1);
        double sunrise=6-.4*Math.cos(2*Math.PI*(t.getDayOfYear()-172)/365.2425);
        double sunset=18+.4*Math.cos(2*Math.PI*(t.getDayOfYear()-172)/365.2425);
        double daylight=1/(1+Math.exp(-5*(hour-sunrise))) * 1/(1+Math.exp(5*(hour-sunset)));
        double heat=Math.cos(2*Math.PI*(hour-15)/24);
        return new Calendar(hour,annual,weekend,rush,daylight,heat);
    }
    private static double peak(double h,double center,double width) {
        return Math.exp(-.5*Math.pow((h-center)/width,2));
    }
    public static double mean(Department d,Calendar c,WeatherFactors.Snapshot w,int ward) {
        double wardFactor=w.wards()[ward];
        double annual=d.annualAmplitude*c.annual();
        return switch(d) {
            case TR -> d.baseline*(.52+.85*c.rush())*(1-.28*w.rainLevel())+wardFactor;
            case VP -> d.baseline*(.55+.65*c.rush())+wardFactor;
            case SL -> d.baseline*(1-c.daylight())+annual*.15;
            case LP -> d.baseline*(1-c.daylight())+annual;
            case EL -> d.baseline+ d.dailyAmplitude*(.7*c.heat()+.5*c.rush())+annual+3*w.heat();
            case AQ -> d.baseline+d.dailyAmplitude*c.rush()+annual-2*w.wind()+wardFactor;
            case WF -> w.rainIntensity();
            case WS -> d.baseline+d.dailyAmplitude*c.rush()+annual+2*w.rainLevel()+wardFactor;
            case IN -> d.baseline+d.dailyAmplitude*c.heat()+annual+2*w.heat()+wardFactor;
            default -> d.baseline+d.dailyAmplitude*Math.sin(2*Math.PI*(c.hour()-8)/24)+annual+wardFactor;
        };
    }
}
