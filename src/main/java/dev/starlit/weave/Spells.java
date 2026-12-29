package dev.starlit.weave;

import java.math.BigInteger;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3f;

/** Ids survive saves. Only append new entries. A discovery consumes one item and no levels. */
public final class Spells {
    private Spells(){}
    public record Spell(int id,String name,int code,String description,int xp,int cost,int cooldown,
                        String material,String clue,Item catalyst){}
    static final String[] NAMES={"","源","聚","焰","引","风"};
    public static String runeName(int digit){return NAMES[digit];}
    public static final Spell[] ALL={
        new Spell(0,"漂浮术",54312,"向上漂浮 3 秒，随后缓缓落下。",0,12,40,"羽毛","5·4·?·1·?",Items.FEATHER),
        new Spell(1,"蓝焰闪电",34521,"击中准星附近 24 格内的敌怪。",2,18,20,"铜锭","3·?·5·?·1",Items.COPPER_INGOT),
        new Spell(2,"棱镜护盾",24153,"获得 12 秒抗性与伤害吸收。",3,24,240,"铁锭","?·4·1·?·3",Items.IRON_INGOT),
        new Spell(3,"震荡波",51234,"将周围 6 格内的敌怪击退。",4,22,60,"火药","5·?·2·?·4",Items.GUNPOWDER),
        new Spell(4,"春芽",12435,"立即回复 3 颗心的生命。",5,30,120,"苹果","1·2·?·?·5",Items.APPLE),
        new Spell(5,"夜瞳",42351,"在黑暗中看清周围，持续 60 秒。",6,16,80,"蜘蛛眼","4·?·3·?·?",Items.SPIDER_EYE),
        new Spell(6,"闪现",15243,"向前穿行至 9 格内的安全地面。",8,26,50,"末影珍珠","?·5·?·4·?",Items.ENDER_PEARL),
        new Spell(7,"潮息",21543,"获得 45 秒水下呼吸和游泳加速。",8,22,120,"海带","2·?·?·4·?",Items.KELP),
        new Spell(8,"霜环",45132,"冻缓 7 格内的敌怪，持续 6 秒。",10,28,100,"雪球","?·5·1·?·?",Items.SNOWBALL),
        new Spell(9,"流火",31254,"点燃前方扇形区域的敌怪。",12,32,70,"烈焰粉","3·?·?·?·4",Items.BLAZE_POWDER),
        new Spell(10,"引力井",25413,"把前方敌怪拉向同一个落点。",14,35,100,"下界石英","?·?·4·1·?",Items.QUARTZ),
        new Spell(11,"星雨",53124,"召唤星光，打击附近至多 8 个敌怪。",16,55,160,"紫水晶碎片","5·?·?·?·4",Items.AMETHYST_SHARD)
    };
    static int find(Player p,Item catalyst){
        var inv=p.getInventory();
        for(int i=0;i<inv.getContainerSize();i++) if(inv.getItem(i).is(catalyst)) return i;
        return -1;
    }
    static boolean hasMaterial(Player p,int id){return id>=0&&id<ALL.length&&find(p,ALL[id].catalyst)>=0;}
    static void tell(ServerPlayer p,String line){ p.displayClientMessage(Component.literal(line),true); }
    static void learn(ServerPlayer p,int code){
        Spell s=Arrays.stream(ALL).filter(x -> x.code==code).findFirst().orElse(null);
        if(s==null){tell(p,"符文没有共鸣");return;}
        List<Integer> learned=State.known(p);
        if(learned.contains(s.id)){tell(p,"已收录 "+s.name);return;}
        if(!p.isCreative()){
            int slot=find(p,s.catalyst);
            if(p.experienceLevel<s.xp||slot<0){tell(p,"需要 "+s.material+" 和原版等级 "+s.xp);return;}
            p.getInventory().removeItem(slot,1);
            p.getInventory().setChanged();
        }
        int[] entries=new int[learned.size()+1];
        for(int i=0;i<learned.size();i++) entries[i]=learned.get(i);
        entries[learned.size()]=s.id;
        State.tag(p).putIntArray("known",entries);
        p.playNotifySound(SoundEvents.ENCHANTMENT_TABLE_USE,SoundSource.PLAYERS,.7f,1.2f);
        tell(p,"§d✦  "+s.name+"   §f已收录");
        if(entries.length>=10 && State.stage(p)==0) StarWorld.onTen(p);
    }
    static void cast(ServerPlayer p,int id){
        if(id<0||id>=ALL.length||!State.known(p).contains(id))return;
        Spell s=ALL[id];
        if(State.cooldown(p)>0){tell(p,"冷却中 · "+(State.cooldown(p)+19)/20+" 秒");return;}
        if(State.mana(p).compareTo(BigInteger.valueOf(s.cost))<0){tell(p,"魔能不足  ·  进食或在紫水晶块上潜行");return;}
        if(!apply(p,id))return;
        State.refill(p,-s.cost);
        State.tag(p).putLong("ready",p.serverLevel().getGameTime()+s.cooldown);
        var w=p.serverLevel();
        var dust=dust(p);
        w.sendParticles(dust,p.getX(),p.getY()+.85,p.getZ(),18,.35,.55,.35,.025);
        w.playSound(null,p.blockPosition(),SoundEvents.AMETHYST_BLOCK_CHIME,SoundSource.PLAYERS,.85f,1.05f+id*.055f);
        tell(p,"§d"+s.name+"  §f−"+s.cost);
    }
    static DustParticleOptions dust(ServerPlayer p){
        int c=State.color(State.level(p));
        return new DustParticleOptions(new Vector3f((c>>16)/255f,((c>>8)&255)/255f,(c&255)/255f),1.1f);
    }
    static void beam(ServerLevel w,Vec3 a,Vec3 b,DustParticleOptions dust,boolean sparks){
        int n=Math.clamp((int)(a.distanceTo(b)*3.8),5,70);
        Vec3 jitter=Vec3.ZERO;
        for(int i=0;i<=n;i++){
            if(sparks && i%4==0) jitter=new Vec3(w.random.nextDouble()*.35-.175,w.random.nextDouble()*.42-.21,w.random.nextDouble()*.35-.175);
            var t=a.lerp(b,i/(double)n).add(jitter);
            w.sendParticles(dust,t.x,t.y,t.z,1,0,0,0,0);
            if(sparks&&i%3==0)w.sendParticles(ParticleTypes.SOUL_FIRE_FLAME,t.x,t.y,t.z,1,.02,.02,.02,.005);
        }
    }
    static void ring(ServerPlayer p,double r){
        var dust=dust(p);
        for(int i=0;i<44;i++){
            double a=Math.PI*i/22;
            p.serverLevel().sendParticles(dust,p.getX()+r*Math.sin(a),p.getY()+.48,p.getZ()+r*Math.cos(a),2,.05,.15,.05,.01);
        }
    }
    static List<Mob> nearby(ServerPlayer p,double range){
        return p.serverLevel().getEntitiesOfClass(Mob.class,p.getBoundingBox().inflate(range),
            e -> e instanceof Enemy && e.isAlive() && e.distanceToSqr(p)<=range*range && p.hasLineOfSight(e))
            .stream().sorted(Comparator.comparingDouble(e -> e.distanceToSqr(p))).limit(24).toList();
    }
    static double aim(ServerPlayer p,Mob m){return Math.max(m.getEyePosition().subtract(p.getEyePosition()).normalize().dot(p.getLookAngle()),
        m.getBoundingBox().getCenter().subtract(p.getEyePosition()).normalize().dot(p.getLookAngle()));}
    static void hit(ServerPlayer p,Mob m,float amount){
        BigInteger level=State.rank(p).level();
        int shift=Math.max(0,level.bitLength()-52);
        float factor=(float)(1+.18*(Math.log(level.shiftRight(shift).doubleValue())+shift*Math.log(2)));
        m.hurt(p.damageSources().indirectMagic(p,p),amount*factor);
    }
    static boolean miss(ServerPlayer p){tell(p,"视线内没有合适的敌怪  ·  未消耗");return false;}
    static boolean blink(ServerPlayer p){
        if(p.isPassenger()||p.isSleeping()||p.isFallFlying())return false;
        var w=p.serverLevel();
        Vec3 direction=p.getLookAngle().multiply(1,0,1).normalize();
        Vec3 here=p.position();
        if(direction.lengthSqr()<.5){tell(p,"请平视前方");return false;}
        Vec3 end=null;
        for(int i=1;i<=18;i++){
            Vec3 target=here.add(direction.scale(i*.5));
            var pos=BlockPos.containing(target);
            if(!w.hasChunkAt(pos)||!w.getWorldBorder().isWithinBounds(pos)||!w.noCollision(p,p.getBoundingBox().move(target.subtract(here))))break;
            var below=w.getBlockState(pos.below());
            if(i>=3 && below.isSolidRender(w,pos.below()) && !below.is(net.minecraft.world.level.block.Blocks.MAGMA_BLOCK)
                    && w.getBlockState(pos).isAir() && w.getBlockState(pos.above()).isAir())end=target;
        }
        if(end==null){tell(p,"前方没有安全落脚点  ·  未消耗");return false;}
        beam(w,here.add(0,.5,0),end.add(0,.5,0),dust(p),false);
        p.teleportTo(end.x,end.y,end.z);
        p.fallDistance=0;
        return true;
    }
    static boolean apply(ServerPlayer p,int id){
        var w=p.serverLevel();
        var dust=dust(p);
        switch(id){
            case 0 -> {
                p.addEffect(new MobEffectInstance(MobEffects.LEVITATION,60,1));
                p.addEffect(new MobEffectInstance(MobEffects.SLOW_FALLING,280,0));
                ring(p,1.2);
            }
            case 1 -> {
                var m=nearby(p,24).stream().filter(e->aim(p,e)>.971)
                    .max(Comparator.comparingDouble(e->aim(p,e))).orElse(null);
                if(m==null)return miss(p);
                beam(w,p.getEyePosition().add(p.getLookAngle().scale(.6)).add(0,-.25,0),m.getEyePosition(),dust,true);
                hit(p,m,9);
                w.sendParticles(ParticleTypes.ELECTRIC_SPARK,m.getX(),m.getEyeY(),m.getZ(),25,.2,.35,.2,.13);
                w.playSound(null,p.blockPosition(),SoundEvents.TRIDENT_THUNDER.value(),SoundSource.PLAYERS,.24f,1.7f);
            }
            case 2 -> {
                p.addEffect(new MobEffectInstance(MobEffects.DAMAGE_RESISTANCE,240,0));
                p.addEffect(new MobEffectInstance(MobEffects.ABSORPTION,240,1));
                ring(p,1.8);
            }
            case 3 -> {
                var list=nearby(p,6);
                if(list.isEmpty())return miss(p);
                for(Mob m:list){hit(p,m,4);m.knockback(1.8,p.getX()-m.getX(),p.getZ()-m.getZ());}
                ring(p,3.8);
            }
            case 4 -> {
                if(p.getHealth()>=p.getMaxHealth()){tell(p,"生命已满  ·  未消耗");return false;}
                p.heal(6f);w.sendParticles(ParticleTypes.HEART,p.getX(),p.getEyeY(),p.getZ(),5,.45,.25,.45,0);
            }
            case 5 -> p.addEffect(new MobEffectInstance(MobEffects.NIGHT_VISION,1200,0));
            case 6 -> {return blink(p);}
            case 7 -> {
                p.addEffect(new MobEffectInstance(MobEffects.WATER_BREATHING,900,0));
                p.addEffect(new MobEffectInstance(MobEffects.DOLPHINS_GRACE,900,0));
            }
            case 8 -> {
                var list=nearby(p,7);
                if(list.isEmpty())return miss(p);
                for(var m:list){m.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN,120,5));
                    w.sendParticles(ParticleTypes.SNOWFLAKE,m.getX(),m.getY()+.35,m.getZ(),18,.4,.35,.4,.02);}
                ring(p,5);
            }
            case 9 -> {
                var list=nearby(p,10).stream().filter(m->aim(p,m)>.76).toList();
                if(list.isEmpty())return miss(p);
                for(var m:list){hit(p,m,5);m.igniteForSeconds(5);
                    beam(w,p.getEyePosition(),m.getEyePosition(),dust,false);
                    w.sendParticles(ParticleTypes.FLAME,m.getX(),m.getEyeY(),m.getZ(),12,.35,.25,.35,.03);}
            }
            case 10 -> {
                var list=nearby(p,14).stream().filter(m->aim(p,m)>.45).toList();
                if(list.isEmpty())return miss(p);
                Vec3 center=p.getEyePosition().add(p.getLookAngle().scale(5));
                var clip=w.clip(new ClipContext(p.getEyePosition(),center,ClipContext.Block.COLLIDER,ClipContext.Fluid.NONE,p));
                if(clip.getType()!=HitResult.Type.MISS)center=clip.getLocation();
                for(var m:list){Vec3 v=center.subtract(m.position()).normalize().scale(1.5);
                    m.push(v.x,.22,v.z);m.hurtMarked=true;beam(w,m.getEyePosition(),center,dust,false);}
            }
            case 11 -> {
                var list=nearby(p,13).stream().limit(8).toList();
                if(list.isEmpty())return miss(p);
                for(var m:list){beam(w,m.getEyePosition().add(.85,7,.3),m.getEyePosition(),dust,false);
                    hit(p,m,11);w.sendParticles(ParticleTypes.END_ROD,m.getX(),m.getY()+1,m.getZ(),16,.3,.45,.3,.08);}
            }
            default -> {return false;}
        }
        return true;
    }
}
