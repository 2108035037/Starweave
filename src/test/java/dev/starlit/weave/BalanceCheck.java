package dev.starlit.weave;
import java.math.BigInteger;
public class BalanceCheck {
   private static void check(boolean ok,String msg){if(!ok)throw new AssertionError(msg);}
   public static void main(String[] args){
       for(int i=0;i<10000;i++){
           BigInteger n=BigInteger.valueOf(i);
           BigInteger xp=Growth.threshold(n);
           var rank=Growth.rank(xp);
           check(rank.level().intValue()==i+1,"level "+i);
           check(rank.within().signum()==0,"remaining XP");
           check(rank.capacity().intValue()==100+i*5,"mana");
           check(rank.required().intValue()==60+i*10,"next cost");
           if(i>0)check(Growth.rank(xp.subtract(BigInteger.ONE)).level().intValue()==i,"just before");
       }
       BigInteger high=BigInteger.TEN.pow(60);
       var highRank=Growth.rank(Growth.threshold(high).add(BigInteger.valueOf(25)));
       check(highRank.level().equals(high.add(BigInteger.ONE))&&highRank.within().intValue()==25,"large level");
       check(Growth.color(1)==0x40CBFF && Growth.color(10000)==0xFE5CDD,"gradient");
       System.out.println("10,000 boundaries, large level and palette passed.");
   }
}
