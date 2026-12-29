package dev.starlit.weave;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.CommonHooks;
import net.neoforged.neoforge.common.Tags;
import net.neoforged.neoforge.common.util.BlockSnapshot;
import net.neoforged.neoforge.event.EventHooks;

/**
 * Integrated server only. Never disables mob gravity/AI or creates an item entity.
 * The client sees only an immutable projection. The source block stays in the world
 * until both write locations and the player's permissions pass their final checks.
 */
public final class HairControl {
    private HairControl() {}
    private static final double REACH = 16.0;
    private static final String COUNT = "hairCount", LAST = "hairSplit";
    private static final List<UUID> held = new ArrayList<>(7);
    private static final Set<Block> BASIC = Set.of(
        Blocks.DIRT, Blocks.GRASS_BLOCK, Blocks.COARSE_DIRT, Blocks.ROOTED_DIRT, Blocks.PODZOL,
        Blocks.STONE, Blocks.COBBLESTONE, Blocks.MOSSY_COBBLESTONE, Blocks.GRANITE,
        Blocks.DIORITE, Blocks.ANDESITE, Blocks.DEEPSLATE, Blocks.COBBLED_DEEPSLATE,
        Blocks.TUFF, Blocks.CALCITE, Blocks.CLAY, Blocks.MOSS_BLOCK, Blocks.TERRACOTTA,
        Blocks.SANDSTONE, Blocks.RED_SANDSTONE, Blocks.NETHERRACK, Blocks.BLACKSTONE,
        Blocks.BASALT, Blocks.END_STONE, Blocks.SNOW_BLOCK);
    private record Reservation(BlockPos pos, BlockState state) {}
    private record View(int count, List<Vec3> targets, BlockState block, Vec3 center) {}
    private static final View EMPTY = new View(1, List.of(), null, null);
    private static volatile View view = EMPTY;
    private static Reservation block;
    private static ServerPlayer owner;
    private static ServerLevel level;

    public static int count() { return view.count(); }
    public static List<Vec3> targets() { return view.targets(); }
    public static BlockState preview() { return view.block(); }
    public static Vec3 previewPos() { return view.center(); }

    private static int slots(ServerPlayer p) {
        return Math.clamp(State.tag(p).getInt(COUNT), 1, 7);
    }
    private static void tell(ServerPlayer p, String message) {
        p.displayClientMessage(Component.literal(message), true);
    }

    public static void clear() {
        if (level != null) releaseFrom(0, false);
        held.clear();
        block = null;
        owner = null;
        level = null;
        view = EMPTY;
    }

    private static boolean active(ServerPlayer p) {
        if (p != owner || p.serverLevel() != level) clear();
        if (!p.isAlive() || p.isRemoved() || p.isSpectator() || (State.stage(p) < 3 && !p.isCreative()) || State.form(p) != 1) {
            if (owner != null) clear();
            return false;
        }
        owner = p;
        level = p.serverLevel();
        return true;
    }

    public static void action(ServerPlayer p, String action, int value) {
        if (!active(p)) return;
        switch (action) {
            case "locks" -> {
                if (value < 0 || value > 7) return;
                var tag = State.tag(p);
                int last = tag.getInt(LAST);
                if (last < 2 || last > 7) last = 7;
                int next = value == 0 ? (slots(p) == 1 ? last : 1) : value;
                tag.putInt(COUNT, next);
                if (next > 1) tag.putInt(LAST, next);
                if (held.size() >= next) block = null;
                releaseFrom(next, false);
                tell(p, next == 1 ? "收拢为一束" : "灵发分成 " + next + " 束");
            }
            case "grab" -> {
                if (!space(p)) return;
                Mob mob = aimedMob(p);
                if (mob == null) { tell(p, "瞄准 16 格内可见的普通生物"); return; }
                held.add(mob.getUUID());
                mob.getNavigation().stop();
                tell(p, "牵住 " + mob.getName().getString() + "  ·  " + used() + "/" + slots(p));
            }
            case "throw", "release" -> {
                boolean launch = action.equals("throw") && !held.isEmpty();
                boolean reserved = block != null;
                releaseFrom(0, launch);
                // A block can only be moved via the explicit placement action.
                block = null;
                tell(p, (launch ? "已甩出" : "已松开") + (reserved ? "  ·  方块留在原位" : ""));
            }
            case "block" -> handleBlock(p);
            default -> { return; }
        }
        tick(p);
    }

    private static int used() { return held.size() + (block == null ? 0 : 1); }
    private static boolean space(ServerPlayer p) {
        if (used() < slots(p)) return true;
        tell(p, slots(p) < 7 ? "没有空闲发束，先分束或松开" : "七束灵发都已占用");
        return false;
    }

    private static boolean eligible(Mob mob) {
        var type = mob.getType();
        return mob.level() == level && !mob.isRemoved() && mob.isAlive() && !mob.isInvulnerable() && !mob.isNoAi()
            && !mob.isPassenger() && !mob.isVehicle() && !mob.isLeashed() && !mob.isSpectator()
            && !type.is(Tags.EntityTypes.BOSSES) && type != EntityType.WARDEN
            && type != EntityType.ENDER_DRAGON && type != EntityType.WITHER
            && type != EntityType.ELDER_GUARDIAN && level.getWorldBorder().isWithinBounds(mob.blockPosition());
    }

    private static Mob aimedMob(ServerPlayer p) {
        Vec3 from = p.getEyePosition(), to = p.getLookAngle().scale(REACH).add(from);
        Vec3 end = level.clip(new ClipContext(from, to, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, p)).getLocation();
        double nearest = end.distanceToSqr(from) + 1e-6;
        Mob near = null;
        double error = Math.toRadians(5.5);
        Vec3 line = p.getLookAngle();
        Mob pick = null;
        for (Mob mob : level.getEntitiesOfClass(Mob.class, new AABB(from, end).inflate(1.65))) {
            if (!eligible(mob) || held.contains(mob.getUUID()) || mob.isInvisibleTo(p)
                || !p.hasLineOfSight(mob) || p.distanceToSqr(mob) > REACH*REACH) continue;
            AABB bounds = mob.getBoundingBox().inflate(.06 + mob.getPickRadius());
            Vec3 hit = bounds.contains(from) ? from : bounds.clip(from, end).orElse(null);
            if (hit != null && from.distanceToSqr(hit) < nearest) {
                nearest = from.distanceToSqr(hit);
                pick = mob;
            } else if (hit == null && pick == null) {
                // Aim assist only if no body is intersected. The visible ray ends at the first wall.
                Vec3 delta = bounds.getCenter().subtract(from);
                double forward = delta.dot(line);
                if (forward < 0 || forward * forward > nearest) continue;
                double angle = Math.atan2(delta.cross(line).length(), forward);
                if (angle < error) { error = angle; near = mob; }
            }
        }
        return pick != null ? pick : near;
    }

    private static void releaseFrom(int keep, boolean launch) {
        while (held.size() > keep) {
            var entity = level.getEntity(held.removeLast());
            if (!(entity instanceof Mob m) || m.isRemoved() || !m.isAlive()) continue;
            m.fallDistance = 0;
            if (launch && eligible(m)) {
                m.setDeltaMovement(owner.getLookAngle().scale(2.3).add(0, .28, 0));
            } else {
                m.setDeltaMovement(0, -.04, 0);
                m.addEffect(new MobEffectInstance(MobEffects.SLOW_FALLING, 180, 0, false, false));
            }
            m.hurtMarked = true;
        }
    }

    /** Move by bounded velocity, never by teleporting through walls. */
    public static void tick(ServerPlayer p) {
        if (!active(p)) return;
        if (block != null && !validSource(p, block)) {
            block = null;
            tell(p, "原方块已改变、超出范围或不可操作，已取消搬运");
        }
        for (int i = held.size() - 1; i >= 0; --i) {
            var current = level.getEntity(held.get(i));
            if (!(current instanceof Mob m) || !eligible(m) || p.distanceToSqr(m) > 22 * 22 || !p.hasLineOfSight(m)) {
                held.remove(i);
                if (current instanceof Mob m && m.isAlive() && !m.isRemoved()) {
                    m.fallDistance = 0;
                    m.setDeltaMovement(Vec3.ZERO);
                    m.addEffect(new MobEffectInstance(MobEffects.SLOW_FALLING, 180, 0, false, false));
                    m.hurtMarked = true;
                }
            }
        }
        if (used() == 0) {
            if (view.count() != slots(p) || !view.targets().isEmpty())
                view = new View(slots(p), List.of(), null, null);
            return;
        }
        Vec3 look = p.getLookAngle(), eye = p.getEyePosition();
        double yaw = Math.toRadians(p.getYRot());
        Vec3 right = new Vec3(-Math.cos(yaw), 0, -Math.sin(yaw));
        Vec3 up = right.cross(look).normalize();
        Vec3 center = eye.add(look.scale(4.5)).add(0, .52, 0);
        int total = used();
        List<Vec3> points = new ArrayList<>(total);
        Vec3 ghost = null;
        for (int i = 0; i < total; ++i) {
            double a = 2 * Math.PI * i / total;
            double radius = total == 1 ? 1.26 : (total < 4 ? 1.36 : 1.88);
            Vec3 goal = center.add(right.scale(radius * Math.cos(a))).add(up.scale(radius * Math.sin(a)));
            Vec3 clipped = level.clip(new ClipContext(eye, goal, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, p)).getLocation();
            if (clipped.distanceToSqr(eye) + .01 < goal.distanceToSqr(eye))
                goal = clipped.subtract(goal.subtract(eye).normalize().scale(.65));
            if (i == held.size()) {
                ghost = goal;
                points.add(goal);
                break;
            }
            Mob mob = (Mob)level.getEntity(held.get(i));
            if (mob == null) continue;
            Vec3 origin = mob.getBoundingBox().getCenter();
            mob.fallDistance = 0;
            mob.getNavigation().stop();
            Vec3 motion = goal.subtract(origin).scale(.42).add(0, .075, 0);
            if (motion.lengthSqr() > 1.25 * 1.25) motion = motion.normalize().scale(1.25);
            mob.setDeltaMovement(motion);
            mob.hurtMarked = true;
            points.add(origin);
        }
        view = new View(slots(p), List.copyOf(points), block == null ? null : block.state(), ghost);
    }

    private static boolean writable(ServerPlayer p, BlockPos pos) {
        return p.mayBuild() && !level.isDebug() && level.isInWorldBounds(pos) 
            && level.getChunkSource().hasChunk(pos.getX() >> 4, pos.getZ() >> 4)
            && level.mayInteract(p, pos) && !p.blockActionRestricted(level, pos, p.gameMode.getGameModeForPlayer());
    }
    private static boolean validSource(ServerPlayer p, Reservation source) {
        return p.distanceToSqr(Vec3.atCenterOf(source.pos())) <= 48*48 && writable(p, source.pos())
            && level.getBlockState(source.pos()) == source.state() && !source.state().hasBlockEntity()
            && BASIC.contains(source.state().getBlock());
    }

    private static void handleBlock(ServerPlayer p) {
        Vec3 from = p.getEyePosition();
        BlockHitResult hit = level.clip(new ClipContext(from, from.add(p.getLookAngle().scale(REACH)),
            ClipContext.Block.OUTLINE, ClipContext.Fluid.NONE, p));
        if (hit.getType() != HitResult.Type.BLOCK || !writable(p, hit.getBlockPos())) {
            tell(p, "请瞄准 16 格内有权限操作的方块");
            return;
        }
        BlockPos pos = hit.getBlockPos();
        if (block == null) {
            if (!space(p)) return;
            var candidate = new Reservation(pos.immutable(), level.getBlockState(pos));
            if (!validSource(p, candidate)) {
                tell(p, "只能搬普通土石类方块，容器、矿石与特殊方块除外");
                return;
            }
            block = candidate;
            tell(p, "已牵引方块投影  ·  瞄准落点再按一次，松开放弃");
            return;
        }
        if (!validSource(p, block)) {
            block = null;
            tell(p, "原方块已失效，已取消搬运");
            return;
        }
        BlockPos dest = pos.relative(hit.getDirection());
        if (!writable(p, dest) || !level.isEmptyBlock(dest) || !level.getEntities(null, new AABB(dest)).isEmpty()
                || !block.state().canSurvive(level, dest)) {
            tell(p, "落点没有足够空间或不可操作，换个位置");
            return;
        }
        if (!move(p, block, dest, hit)) {
            tell(p, "搬运被阻止，原位未移动");
            return;
        }
        block = null;
        level.playSound(null, dest, SoundEvents.AMETHYST_BLOCK_CHIME, SoundSource.PLAYERS, .8f, .85f);
        tell(p, "方块已落定");
    }

    private static boolean move(ServerPlayer p, Reservation source, BlockPos dest, BlockHitResult hit) {
        BlockPos src = source.pos();
        BlockState state = source.state();
        if (level.captureBlockSnapshots || level.restoringBlockSnapshots ||
            CommonHooks.fireBlockBreak(level, p.gameMode.getGameModeForPlayer(), p, src, state).isCanceled()
            || !validSource(p, source) || !writable(p, dest) || !level.isEmptyBlock(dest)) return false;
        BlockSnapshot before = BlockSnapshot.create(level.dimension(), level, dest);
        // Stage the placement without neighbour physics. A cancelled placement rolls
        // back while the original block is still intact. No loot or XP is generated.
        int quiet = Block.UPDATE_KNOWN_SHAPE | Block.UPDATE_SUPPRESS_DROPS;
        if (!level.setBlock(dest, state, quiet)) return false;
        boolean committed = false;
        BlockState empty = Blocks.AIR.defaultBlockState();
        try {
            if (EventHooks.onBlockPlace(p, before, hit.getDirection()) || !validSource(p, source)
                || !writable(p, dest) || level.getBlockState(dest) != state) return false;
            committed = level.setBlock(src, empty, quiet);
            if (!committed) return false;
        } finally {
            if (!committed && level.getBlockState(dest) == state) before.restore(quiet | Block.UPDATE_CLIENTS);
        }
        level.markAndNotifyBlock(src, level.getChunkAt(src), state, empty, Block.UPDATE_ALL, 512);
        level.markAndNotifyBlock(dest, level.getChunkAt(dest), before.getState(), state, Block.UPDATE_ALL, 512);
        return true;
    }
}
