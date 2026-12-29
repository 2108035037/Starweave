package dev.starlit.weave;

import java.math.BigInteger;
import java.util.Arrays;
import java.util.List;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvents;

public final class State {
    static final String KEY = "starweave_v1";
    public record View(int level, int mana, int maxMana, int stage, int form, int vessels, List<Integer> known,
                       float progress, boolean hasBook, boolean onStar, int cooldown,String animal,
                       BigInteger exactLevel,BigInteger energy,BigInteger capacity) {
        static String compact(BigInteger x) {
            String s=x.toString();
            return s.length()<=6?s:s.charAt(0)+"."+s.substring(1,3)+"e"+(s.length()-1);
        }
        String label(){return compact(exactLevel);}
        String pool(){return compact(energy)+" / "+compact(capacity);}
        double ratio(){return new java.math.BigDecimal(energy).divide(new java.math.BigDecimal(capacity),
            java.math.MathContext.DECIMAL64).doubleValue();}
    }
    private static final View EMPTY = new View(1,100,100,0,0,0,List.of(),0,false,false,0,"",BigInteger.ONE,BigInteger.valueOf(100),BigInteger.valueOf(100));
    private static volatile View view = EMPTY;
    public static View snapshot(){return view;}
    static void clear(){view=EMPTY;}
    static CompoundTag tag(Player p){
        var root = p.getPersistentData();
        if(!root.contains(KEY,10)) root.put(KEY,new CompoundTag());
        return root.getCompound(KEY);
    }
    static int stage(ServerPlayer p){ return tag(p).getInt("stage"); }
    static void stage(ServerPlayer p,int n){ tag(p).putInt("stage",n); }
    static int vessels(ServerPlayer p){ return tag(p).getInt("vessels"); }
    static void vessels(ServerPlayer p,int n){ tag(p).putInt("vessels",n); }
    static int form(ServerPlayer p){ return tag(p).getInt("form"); }
    static void form(ServerPlayer p,int n){ tag(p).putInt("form",n); }
    static int color(int level){return Growth.color(level);}
    static BigInteger number(CompoundTag t,String key,BigInteger fallback){
        try {return t.contains(key,8)?new BigInteger(t.getString(key)).max(BigInteger.ZERO):fallback;}
        catch(NumberFormatException e){return fallback;}
    }
    static BigInteger xp(ServerPlayer p){return number(tag(p),"energy",BigInteger.ZERO);}
    static Growth.Rank rank(ServerPlayer p){return Growth.rank(xp(p));}
    static int level(ServerPlayer p){return Growth.ui(rank(p).level());}
    static BigInteger mana(ServerPlayer p){return number(tag(p),"mana",BigInteger.valueOf(100));}
    static void fill(ServerPlayer p){tag(p).putString("mana",rank(p).capacity().toString());}
    static void refill(ServerPlayer p,int n){
        tag(p).putString("mana",mana(p).add(BigInteger.valueOf(n)).min(rank(p).capacity()).max(BigInteger.ZERO).toString());
    }
    static int cooldown(ServerPlayer p){
        return (int)Math.clamp(tag(p).getLong("ready")-p.serverLevel().getGameTime(),0L,1200L);
    }
    static boolean hasBook(Player p){
        return p.getInventory().contains(stack -> stack.is(Starweave.BOOK.get()));
    }
    static List<Integer> known(ServerPlayer p){
        return Arrays.stream(tag(p).getIntArray("known")).filter(i -> i>=0 && i<Spells.ALL.length).distinct().boxed().toList();
    }
    static void addXp(ServerPlayer p,int amount){
        if(amount<=0)return;
        BigInteger past=xp(p), next=past.add(BigInteger.valueOf(amount));
        tag(p).putString("energy",next.toString());
        var now=Growth.rank(next);
        if(!Growth.rank(past).level().equals(now.level())){
            fill(p);
            p.playNotifySound(SoundEvents.AMETHYST_BLOCK_CHIME,p.getSoundSource(),.8f,1.45f);
            if(hasBook(p)||stage(p)>0) p.displayClientMessage(Component.literal("✦  魔力 "+now.level()+"  ·  魔能充盈").withColor(color(level(p))),true);
        }
    }
    // Only immutable owner snapshots cross the two threads. World mutations stay on the integrated server.
    static void publish(ServerPlayer p){
        var r=rank(p);
        view=new View(Growth.ui(r.level()),Growth.ui(mana(p)),Growth.ui(r.capacity()),
            stage(p),form(p),vessels(p),known(p),r.fraction(),hasBook(p),StarWorld.isStar(p),cooldown(p),tag(p).getString("animal"),r.level(),mana(p),r.capacity());
    }
    private State(){}
}
