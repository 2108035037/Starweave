package dev.starlit.weave;

import net.minecraft.core.component.DataComponents;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.*;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.common.Mod;
import net.neoforged.fml.loading.FMLEnvironment;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.BuildCreativeModeTabContentsEvent;
import net.neoforged.neoforge.event.entity.living.LivingDeathEvent;
import net.neoforged.neoforge.event.entity.living.LivingEntityUseItemEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.level.SleepFinishedTimeEvent;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;
import net.neoforged.neoforge.registries.DeferredItem;
import net.neoforged.neoforge.registries.DeferredRegister;

@Mod("starweave")
public final class Starweave {
    static final DeferredRegister.Items ITEMS=DeferredRegister.createItems("starweave");
    static final DeferredItem<Item> BOOK=ITEMS.registerItem("codex",props -> new Item(props.stacksTo(1).rarity(Rarity.UNCOMMON)){
        @Override public boolean isFoil(ItemStack stack){
            return State.snapshot().stage() >= 1 || super.isFoil(stack);
        }
        @Override public InteractionResultHolder<ItemStack> use(Level world,Player p,InteractionHand hand){
            if(world.isClientSide())ClientUI.openBook();
            return InteractionResultHolder.sidedSuccess(p.getItemInHand(hand),world.isClientSide());
        }
    });
    static final DeferredItem<Item> ELIXIR=ITEMS.registerItem("elixir",props -> new Item(props.stacksTo(16).rarity(Rarity.RARE)){
        @Override public InteractionResultHolder<ItemStack> use(Level world,Player p,InteractionHand hand){
            ItemStack stack=p.getItemInHand(hand);
            if(p instanceof ServerPlayer s && owner(s)){
                if(State.mana(s).compareTo(State.rank(s).capacity())>=0){
                    s.displayClientMessage(Component.literal("魔能已满"),true);
                    return InteractionResultHolder.fail(stack);
                }
                State.fill(s);
                if(!s.isCreative()){
                    stack.shrink(1);
                    ItemStack bottle=new ItemStack(Items.GLASS_BOTTLE);
                    if(!s.addItem(bottle)) s.drop(bottle,false);
                }
                s.getCooldowns().addCooldown(this,20);
                s.playNotifySound(SoundEvents.GENERIC_DRINK,s.getSoundSource(),.9f,1.1f);
                s.serverLevel().sendParticles(ParticleTypes.END_ROD,s.getX(),s.getY()+1,s.getZ(),18,.35,.65,.35,.04);
            }
            return InteractionResultHolder.sidedSuccess(stack,world.isClientSide());
        }
    });

    public Starweave(IEventBus bus){
        ITEMS.register(bus);
        Forms.init(bus);
        bus.addListener(Starweave::creative);
        if(FMLEnvironment.dist==Dist.CLIENT) {
            ClientUI.init(bus);
            PlanetSky.init(bus);
            FormRenderer.init(bus);
            SkinShed.init(bus);
            EnergyBody.init();
        }
        IEventBus game=NeoForge.EVENT_BUS;
        game.addListener(Starweave::step);
        game.addListener(Starweave::defeat);
        game.addListener(Starweave::eat);
        game.addListener(Starweave::sleep);
        game.addListener(Starweave::copy);
        game.addListener(Starweave::leave);
    }
    static boolean owner(ServerPlayer p){return p.serverLevel().getServer().isSingleplayerOwner(p.getGameProfile());}
    static void creative(BuildCreativeModeTabContentsEvent e){
        if(e.getTabKey()==CreativeModeTabs.TOOLS_AND_UTILITIES)e.accept(BOOK.get());
        if(e.getTabKey()==CreativeModeTabs.FOOD_AND_DRINKS)e.accept(ELIXIR.get());
    }
    static void copy(PlayerEvent.Clone e){
        var old=e.getOriginal().getPersistentData();
        if(old.contains(State.KEY,10)){
            var next=old.getCompound(State.KEY).copy();
            if(e.isWasDeath()) next.putInt("form",0);
            e.getEntity().getPersistentData().put(State.KEY,next);
        }
    }
    static void leave(PlayerEvent.PlayerLoggedOutEvent e){
        if(e.getEntity() instanceof ServerPlayer p && owner(p)) { HairControl.clear(); State.clear(); }
    }
    static void defeat(LivingDeathEvent e){
        if(e.getEntity() instanceof ServerPlayer s && owner(s)) HairControl.clear();
        if(e.getEntity() instanceof Enemy && e.getSource().getEntity() instanceof ServerPlayer p && owner(p)){
            if(State.xp(p).signum()==0&&!State.hasBook(p)){
                p.sendSystemMessage(Component.literal("§b✧  你掌心有一束微光。   §f书 + 青金石 + 纸  §7可合成符文书。"));
            }
            State.addXp(p,10);
        }
    }
    static void eat(LivingEntityUseItemEvent.Finish e){
        if(e.getEntity() instanceof ServerPlayer p && owner(p)){
            var food=e.getItem().get(DataComponents.FOOD);
            if(food!=null)State.refill(p,4+food.nutrition()*3);
        }
    }
    static void sleep(SleepFinishedTimeEvent e){
        if(e.getLevel() instanceof ServerLevel level)
            for(ServerPlayer p:level.players()) if(p.isSleeping()&&owner(p)) State.fill(p);
    }
    static void step(PlayerTickEvent.Post e){
        if(!(e.getEntity() instanceof ServerPlayer p)||!p.isAlive()||!owner(p))return;
        if(!p.isSpectator()){
            StarWorld.tick(p);
            Forms.tick(p);
            if(p.tickCount%20==0) regen(p);
        }
        HairControl.tick(p);
        State.publish(p);
    }
    // The field is sampled once a second, and only if some mana is missing.
    static void regen(ServerPlayer p){
        if(State.mana(p).compareTo(State.rank(p).capacity())>=0)return;
        var w=p.serverLevel();
        var pos=p.getOnPos();
        int gain=1;
        if(p.isCrouching()&&w.getBlockState(pos).is(Blocks.AMETHYST_BLOCK)){
            int stones=0;
            for(var d:net.minecraft.core.Direction.Plane.HORIZONTAL)
                if(w.getBlockState(pos.relative(d)).is(Blocks.LAPIS_BLOCK))stones++;
            gain+=stones==4?24:6;
            for(int i=0;i<16;i++){
                double a=Math.PI*i/8, radius=stones==4?1.55:.8;
                w.sendParticles(ParticleTypes.END_ROD,pos.getX()+.5+Math.sin(a)*radius,pos.getY()+1.17,
                    pos.getZ()+.5+Math.cos(a)*radius,1,0,.08,0,.008);
            }
        }
        var life=w.getEntitiesOfClass(Mob.class,p.getBoundingBox().inflate(8),m -> m.isAlive()&&!(m instanceof Enemy));
        State.refill(p,gain+Math.min(6,life.size()));
    }
}
