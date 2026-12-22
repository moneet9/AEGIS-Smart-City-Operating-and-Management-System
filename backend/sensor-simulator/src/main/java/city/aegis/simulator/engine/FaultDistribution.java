package city.aegis.simulator.engine;

import java.util.SplittableRandom;

/** Weights in STUCK, DRIFT, DROPOUT, SPIKE, DUPLICATE, LATE, MALFORMED order. */
public final class FaultDistribution {
    public static final String DEFAULT="15,25,15,25,10,8,2";
    private final double[] weights=new double[7];
    private final double total;
    public FaultDistribution(String csv) {
        String[] parts=csv.split(",");
        if(parts.length!=weights.length) throw new IllegalArgumentException("Seven fault weights required");
        double sum=0;
        for(int i=0;i<parts.length;i++) {
            weights[i]=Double.parseDouble(parts[i].trim());
            if(!Double.isFinite(weights[i]) || weights[i]<0) throw new IllegalArgumentException("Invalid fault weight");
            sum+=weights[i];
        }
        if(sum<=0 || !Double.isFinite(sum)) throw new IllegalArgumentException("Invalid total fault weight");
        total=sum;
    }
    public int sample(SplittableRandom random) {
        double pick=random.nextDouble(total);
        for(int i=0;i<weights.length;i++) { pick-=weights[i]; if(pick<0) return i; }
        return weights.length-1;
    }
}
