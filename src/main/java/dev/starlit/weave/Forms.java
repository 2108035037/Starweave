package dev.starlit.weave;

import java.util.WeakHashMap;
import java.util.Set;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import net.minecraft.core.Holder;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.AABB;
import net.neoforged.neoforge.common.NeoForgeMod;
import org.joml.Vector3f;

/** A vessel is crafted once. The player keeps their own inventory and identity. */
public final class Forms {
    private Forms() {}

    private record Vessel(String name, String ability, Item catalyst, String label, double scale) {}
    private static final Vessel[] ALL = {
        new Vessel("人形", "恢复原貌", Items.AIR, "", 1),
        new Vessel("星辉体", "自由飞行", Items.AIR, "", 1.025),
        new Vessel("狼", "疾跑", Items.BONE, "骨头", .52),
        new Vessel("猫", "轻落", Items.STRING, "线", .42),
        new Vessel("蝙蝠", "飞行、夜视", Items.SPIDER_EYE, "蜘蛛眼", .40),
        new Vessel("鲑鱼", "水肺、游泳", Items.KELP, "海带", .35),
        new Vessel("兔", "跳跃", Items.CARROT, "胡萝卜", .44),
        new Vessel("摹形", "复现外形", Items.AIR, "", 1)
    };

    private static final ResourceLocation MODIFIER = ResourceLocation.fromNamespaceAndPath("starweave", "vessel");
    private static final WeakHashMap<ServerPlayer, Integer> START = new WeakHashMap<>();
    private static final DustParticleOptions ROSE = new DustParticleOptions(new Vector3f(1f, .19f, .62f), 1.2f);
    private static final DustParticleOptions PEARL = new DustParticleOptions(new Vector3f(1f, .72f, .95f), .78f);

    // Only registered vanilla animal types. No source entity data, equipment or AI are copied.
    private static final Set<String> SAMPLES = Set.of(
        "armadillo","axolotl","bee","camel","chicken","cod","cow","dolphin","donkey",
        "fox","frog","glow_squid","goat","horse","llama","mooshroom","mule","ocelot",
        "panda","parrot","pig","polar_bear","pufferfish","sheep","sniffer","squid",
        "strider","tadpole","trader_llama","tropical_fish","turtle");

    public static void init(IEventBus bus) { NeoForge.EVENT_BUS.addListener(Forms::recordAnimal); }

    static EntityType<?> sample(String key) {
        return key != null && key.startsWith("minecraft:") && SAMPLES.contains(key.substring(10))
                ? EntityType.byString(key).orElse(null) : null;
    }

    private static void recordAnimal(PlayerInteractEvent.EntityInteractSpecific event) {
        var player = event.getEntity();
        if (event.getHand() != InteractionHand.MAIN_HAND || !player.isShiftKeyDown()
                || player.isSpectator() || !player.isAlive() || player.isPassenger()
                || !player.getMainHandItem().is(Items.AMETHYST_SHARD)
                || !(event.getTarget() instanceof LivingEntity target) || !target.isAlive()
                || target.isPassenger() || target.isVehicle()) return;
        String key = EntityType.getKey(target.getType()).toString();
        EntityType<?> type = sample(key);
        if (type == null) return;

        if (player instanceof ServerPlayer p) {
            if (!Starweave.owner(p) || State.stage(p) < 3 || !p.hasLineOfSight(target)) return;
            if (State.form(p) == 7) {
                tell(p, "先变回其他形态，再替换摹形容器");
            } else if (key.equals(State.tag(p).getString("animal"))) {
                tell(p, "已记录这种动物，可在化身轮盘中切换");
            } else {
                if (!p.isCreative()) player.getMainHandItem().shrink(1);
                State.tag(p).putString("animal", key);
                State.vessels(p, State.vessels(p) | (1 << 7));
                State.publish(p);
                p.serverLevel().sendParticles(PEARL, target.getX(), target.getY()+target.getBbHeight()*.6,
                        target.getZ(), 24, .29, .33, .29, .015);
                p.serverLevel().playSound(null, p.blockPosition(), SoundEvents.AMETHYST_BLOCK_CHIME,
                        SoundSource.PLAYERS, .9f, 1.35f);
                p.displayClientMessage(Component.literal("已记录 · ").append(type.getDescription())
                        .append("   在化身轮盘中选择"), true);
            }
        } else if (State.snapshot().stage() < 3) return;
        event.setCancellationResult(InteractionResult.SUCCESS);
        event.setCanceled(true);
    }

    private static boolean valid(int id) { return id >= 0 && id < ALL.length; }
    public static String name(int id) {
        if (id == 7) {
            var type = sample(State.snapshot().animal());
            if (type != null) return type.getDescription().getString();
        }
        return valid(id) ? ALL[id].name() : "";
    }
    public static String ability(int id) { return valid(id) ? ALL[id].ability() : ""; }
    public static String material(int id) {
        if (id == 7) return "紫水晶碎片";
        return valid(id) && id >= 2 ? "紫水晶碎片 + " + ALL[id].label() : "无";
    }

    private static void tell(ServerPlayer p, String text) {
        p.displayClientMessage(Component.literal(text), true);
    }

    private static double scale(ServerPlayer p, int id) {
        if (id == 7) {
            var type = sample(State.tag(p).getString("animal"));
            if (type != null) return Math.clamp(type.getHeight()/1.8, .33, 1.5);
        }
        // The unmasked energy form has a stable height for each player.
        return ALL[id].scale() + (id == 1 ? (p.getUUID().getLeastSignificantBits() & 15L) * .003 : 0);
    }

    private static int slot(ServerPlayer p, Item target) {
        var inv = p.getInventory();
        for (int i = 0; i < inv.getContainerSize(); i++) {
            ItemStack stack = inv.getItem(i);
            if (!stack.isEmpty() && stack.is(target)) return i;
        }
        return -1;
    }

    private static boolean fits(ServerPlayer p, int id) {
        var size = p.getAttribute(Attributes.SCALE);
        var current = size == null ? null : size.getModifier(MODIFIER);
        double base = p.getScale() / (current == null ? 1 : 1 + current.amount());
        double next = base * scale(p, id);
        // Check a standing player box even when the current form can crawl through a gap.
        double half = .3 * next;
        AABB box = new AABB(p.getX()-half, p.getY(), p.getZ()-half,
                            p.getX()+half, p.getY()+1.8*next, p.getZ()+half);
        return p.level().noCollision(p, box.deflate(1.0e-5));
    }

    public static void choose(ServerPlayer p, int id) {
        if (!valid(id) || !p.isAlive() || p.isSpectator() || p.isRemoved()) return;
        if (id != 0 && State.stage(p) < 3 && !(p.isCreative() && id == 1)) { tell(p, "尚未觉醒"); return; }
        if (id == State.form(p)) return;
        if (id == 7 && (sample(State.tag(p).getString("animal")) == null || (State.vessels(p) & 128) == 0)) {
            tell(p, "主手持紫水晶碎片，潜行右键其他动物以记录"); return;
        }
        if (p.isSleeping() || p.isPassenger() || p.isFallFlying()) {
            tell(p, "先起身、离开坐骑或收起鞘翅"); return;
        }
        if (START.containsKey(p) && p.tickCount - START.get(p) < 6) return;
        if (!fits(p, id)) { tell(p, "空间不足，请移到开阔处再变形"); return; }

        boolean first = id >= 2 && id <= 6 && (State.vessels(p) & (1 << id)) == 0;
        if (first) {
            if (!p.isCreative()) {
                int gem = slot(p, Items.AMETHYST_SHARD), token = slot(p, ALL[id].catalyst());
                if (gem < 0 || token < 0 || gem == token) {
                    tell(p, "首次塑形需要 " + material(id) + "，各 1 个"); return;
                }
                // Both checks have succeeded. The two distinct slots are consumed on the server.
                var inv = p.getInventory();
                inv.removeItem(gem, 1);
                inv.removeItem(token, 1);
                inv.setChanged();
            }
            State.vessels(p, State.vessels(p) | (1 << id));
        }
        State.form(p, id);
        apply(p, id);
        START.put(p, p.tickCount);
        p.serverLevel().sendParticles(ROSE, p.getX(), p.getY()+.72, p.getZ(), id == 1 ? 5 : 26, .32, .42, .32, .02);
        p.serverLevel().playSound(null, p.blockPosition(), SoundEvents.AMETHYST_BLOCK_RESONATE,
                SoundSource.PLAYERS, .8f, first ? 1.5f : 1.15f);
        tell(p, (first ? "已塑成容器 · " : "") + name(id) + "  ·  " +
                (id == 1 || id == 4 ? "双击空格启停飞行" : ability(id)));
    }

    // Transient attribute modifiers preserve vanilla and third-party base values. The SCALE
    // attribute also updates vanilla camera height and collision dimensions on the client.
    private static void adjust(ServerPlayer p, Holder<Attribute> key, double amount, AttributeModifier.Operation op) {
        AttributeInstance attr = p.getAttribute(key);
        if (attr == null) return;
        var current = attr.getModifier(MODIFIER);
        if (amount == 0) {
            if (current != null) attr.removeModifier(MODIFIER);
        } else if (current == null || current.amount() != amount || current.operation() != op) {
            attr.addOrUpdateTransientModifier(new AttributeModifier(MODIFIER, amount, op));
        }
    }

    private static void apply(ServerPlayer p, int id) {
        var multiply = AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL;
        var add = AttributeModifier.Operation.ADD_VALUE;
        adjust(p, Attributes.SCALE, scale(p, id) - 1, multiply);
        adjust(p, Attributes.MOVEMENT_SPEED, id == 2 ? .35 : 0, multiply);
        adjust(p, Attributes.SAFE_FALL_DISTANCE, id == 3 ? 18 : id == 6 ? 3 : 0, add);
        adjust(p, Attributes.FALL_DAMAGE_MULTIPLIER, id == 3 ? -.7 : 0, multiply);
        adjust(p, Attributes.JUMP_STRENGTH, id == 6 ? .55 : 0, multiply);
        adjust(p, Attributes.WATER_MOVEMENT_EFFICIENCY, id == 5 ? 1 : 0, add);

        // Use the loader's synchronized, additive BooleanAttribute. Never persist a
        // creative-mode privilege or take away another mod's grant on reverting.
        var ab = p.getAbilities();
        boolean flyingBefore = ab.flying && p.mayFly();
        adjust(p, NeoForgeMod.CREATIVE_FLIGHT, (id == 1 || id == 4) ? 1 : 0, add);
        if (flyingBefore && !p.mayFly()) {
            if (!p.onGround()) {
                p.fallDistance = 0;
                p.addEffect(new MobEffectInstance(MobEffects.SLOW_FALLING, 100, 0, false, false, false));
            }
            ab.flying = false;
            p.onUpdateAbilities();
        }
    }

    public static void tick(ServerPlayer p) {
        if (!p.isAlive() || p.isRemoved()) return;
        int id = State.form(p);
        if (!valid(id) || (id != 0 && State.stage(p) < 3 && !(p.isCreative() && id == 1))
                || (id == 7 && sample(State.tag(p).getString("animal")) == null)
                || (id >= 2 && (State.vessels(p) & (1 << id)) == 0)) {
            id = 0;
            State.form(p, 0);
            apply(p, 0);
        }

        // Restore temporary traits after death, a dimension change or loading a save.
        if (p.tickCount <= 3 || p.tickCount % 10 == 0) apply(p, id);
        if (p.isSpectator()) return;
        if (id == 4 && p.tickCount % 20 == 0) {
            // A short afterglow avoids the vanilla night vision flicker.
            p.addEffect(new MobEffectInstance(MobEffects.NIGHT_VISION, 240, 0, false, false, false));
        }
        if (id == 5) {
            if (p.isInWater()) p.setAirSupply(p.getMaxAirSupply());
            if (p.tickCount % 15 == 0 && p.isInWater()) {
                p.addEffect(new MobEffectInstance(MobEffects.DOLPHINS_GRACE, 25, 0, false, false, false));
            }
        }
        Integer start = START.get(p);
        if (start == null) return;
        int age = p.tickCount - start;
        if (age >= 13 || age < 0) { START.remove(p); return; }
        if (id == 1) return; // The client animates the shell for this form.
        double f = age / 12.0, r = .51 * (1.0-f) + .08;
        for (int i = 0; i < 3; i++) {
            double a = f * Math.PI * 3 + i * Math.PI * 2 / 3;
            p.serverLevel().sendParticles(i == 0 ? PEARL : ROSE,
                    p.getX()+r*Math.cos(a), p.getY()+f*p.getBbHeight(), p.getZ()+r*Math.sin(a),
                    2, .025, .04, .025, .01);
        }
    }
}
