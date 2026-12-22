package city.aegis.simulator.engine;

import java.util.SplittableRandom;

/** City weather and eight ward factors, advanced once per publication cycle. */
public final class WeatherFactors {
    public record Snapshot(double rainIntensity,double rainLevel,double heat,double wind,double[] wards) {}
    private final SplittableRandom random;
    private final double[] wards=new double[8];
    private double heat,wind,intensity;
    private boolean wet;
    public WeatherFactors(long seed) {
        random=new SplittableRandom(RandomMath.seed(seed,"city-weather"));
        wet=random.nextDouble()<.18;
    }
    public Snapshot step(double dt,double monsoon) {
        if (RandomMath.probability((wet?2.0:.45)*(wet?1:Math.max(.15,1+.8*monsoon))/3600,dt)>random.nextDouble())
            wet=!wet;
        heat=OrnsteinUhlenbeck.step(heat,dt,7200,1,random);
        wind=OrnsteinUhlenbeck.step(wind,dt,1800,1,random);
        intensity=wet ? Math.exp(1.0+.8*RandomMath.normal(random)+.35*monsoon) : 0;
        for (int i=0;i<wards.length;i++) wards[i]=OrnsteinUhlenbeck.step(wards[i],dt,2400,1,random);
        return new Snapshot(intensity,Math.min(1,intensity/12),heat,wind,wards.clone());
    }
}
