package dev.starlit.weave;

import java.math.BigInteger;
import java.math.BigDecimal;
import java.math.MathContext;

/** Level 1 starts at zero. For n completed levels total XP is 5 n (n + 11). */
public final class Growth {
    static final BigInteger FIVE = BigInteger.valueOf(5);
    static final BigInteger ELEVEN = BigInteger.valueOf(11);
    public record Rank(BigInteger level, BigInteger within, BigInteger required, BigInteger capacity) {
        float fraction() {
            return new BigDecimal(within).divide(new BigDecimal(required), MathContext.DECIMAL64).floatValue();
        }
    }
    static BigInteger threshold(BigInteger n) { return n.multiply(n.add(ELEVEN)).multiply(FIVE); }
    static Rank rank(BigInteger earned) {
        BigInteger n = earned.divide(FIVE).shiftLeft(2).add(BigInteger.valueOf(121)).sqrt().subtract(ELEVEN).shiftRight(1);
        return new Rank(n.add(BigInteger.ONE), earned.subtract(threshold(n)),
                n.multiply(BigInteger.TEN).add(BigInteger.valueOf(60)), n.multiply(FIVE).add(BigInteger.valueOf(100)));
    }
    static int ui(BigInteger amount) { return amount.min(BigInteger.valueOf(Integer.MAX_VALUE)).intValue(); }
    static int color(int level) {
        double t = 1.0 - Math.exp(-Math.max(0,level-1) / 65.0);
        int r = (int)Math.round(64 + 190*t);
        int g = (int)Math.round(203 - 111*t);
        int b = (int)Math.round(255 - 34*t);
        return (r << 16) | (g << 8) | b;
    }
    private Growth(){}
}
