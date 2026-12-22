package city.aegis.simulator.engine;

import java.nio.charset.StandardCharsets;
import java.util.SplittableRandom;

final class RandomMath {
    private RandomMath() {}
    static long seed(long global,String key) {
        long h=0xcbf29ce484222325L;
        for (byte b:key.getBytes(StandardCharsets.UTF_8)) { h^=b & 255; h*=0x100000001b3L; }
        long x=h^global;
        x=(x^(x>>>30))*0xbf58476d1ce4e5b9L;
        x=(x^(x>>>27))*0x94d049bb133111ebL;
        return x^(x>>>31);
    }
    static double normal(SplittableRandom r) {
        return Math.sqrt(-2*Math.log(Math.max(1e-15,r.nextDouble()))) * Math.cos(2*Math.PI*r.nextDouble());
    }
    static double probability(double perSecond,double dt) { return -Math.expm1(-perSecond*Math.max(0,dt)); }
    static double softBounds(double x,double min,double max,double width) {
        return min+softplus(x-min,width)-softplus(x-max,width);
    }
    private static double softplus(double x,double width) {
        double z=x/width;
        return width*(Math.max(z,0)+Math.log1p(Math.exp(-Math.abs(z))));
    }
    static int poisson(double lambda,SplittableRandom r) {
        if (lambda<=0) return 0;
        double limit=Math.exp(-lambda), product=1;
        int k=0;
        do { k++; product*=r.nextDouble(); } while(product>limit && k<2000);
        return k-1;
    }
}
