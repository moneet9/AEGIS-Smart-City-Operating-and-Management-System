package city.aegis.simulator.engine;

import java.util.SplittableRandom;

/** Exact OU transition. Sigma is the stationary standard deviation. */
public final class OrnsteinUhlenbeck {
    private OrnsteinUhlenbeck() {}
    public static double step(double dev,double dt,double tau,double sigma,SplittableRandom random) {
        if (dt<0 || tau<=0 || sigma<0) throw new IllegalArgumentException("Invalid OU parameters");
        double phi=Math.exp(-dt/tau);
        return phi*dev+sigma*Math.sqrt(-Math.expm1(-2*dt/tau))*RandomMath.normal(random);
    }
}
