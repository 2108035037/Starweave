package dev.starlit.weave;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;

/** The server owns all gates, rewards, fall rescue and landing checks. */
public final class StarWorld {
    public static final ResourceKey<Level> TIDE = ResourceKey.create(
        Registries.DIMENSION, ResourceLocation.fromNamespaceAndPath("starweave", "tide"));
    static final int FLOOR = 180;
    static final int RETURN_Y = 244;
    private static final BlockPos CENTER = new BlockPos(0, FLOOR + 1, 0);
    private static final BlockPos ARRIVAL = CENTER.offset(0, 0, 5);
    private static final String HOME = "starweave.earthPos";
    private static final String YAW = "starweave.earthYaw";
    private static final String FOCUS = "starweave.focusTicks";
    private static final String LAST = "starweave.lastFocusTick";
    private static final String LEDGE = "starweave.ledgeTicks";
    private static final int FOCUS_TICKS = 200;
    static final java.util.List<Vec3> GATES = java.util.List.of(
        new Vec3(0.5, 194, -7.5), new Vec3(8.5, 211, -1.5), new Vec3(-3.5, 229, 4.5));
    private static final String COURSE = "starweave.course";
    private StarWorld() {}

    public static boolean isStar(ServerPlayer p) {
        return p.serverLevel().dimension().equals(TIDE);
    }

    public static void onTen(ServerPlayer p) {
        if (State.stage(p) != 0) return;
        State.stage(p, 1);
        burst(p);
        p.sendSystemMessage(Component.literal("§d✦ 星图符文书  §f主世界 · 星途 · 跟随奶奶"));
    }

    public static void travel(ServerPlayer p) {
        if (!p.isAlive() || p.isRemoved()) return;
        if (isStar(p)) {
            goHome(p);
            return;
        }
        if (State.stage(p) < 1) {
            hint(p, "§7集齐十道咒语，星路才会亮起。");
            return;
        }
        if (!p.serverLevel().dimension().equals(Level.OVERWORLD)) {
            hint(p, "§d回到主世界再开启星路。");
            return;
        }
        ServerLevel star = p.serverLevel().getServer().getLevel(TIDE);
        if (star == null) {
            p.sendSystemMessage(Component.literal("§c未载入灵潮星。请确认模组已启用，并在新建世界中测试。"));
            return;
        }
        if (!star.getWorldBorder().isWithinBounds(ARRIVAL)) {
            hint(p, "§c灵潮星的降落点超出了世界边界。");
            return;
        }
        if (State.stage(p) == 1) buildSanctuary(star);
        BlockPos landing = findLanding(star, ARRIVAL, 4, false);
        if (landing == null) landing = rescuePlatform(star, ARRIVAL);
        if (landing == null) {
            hint(p, "§c祭坛被完全封住，暂时无法降落。");
            return;
        }
        CompoundTag tag = State.tag(p);
        tag.putLong(HOME, p.blockPosition().asLong());
        tag.putFloat(YAW, p.getYRot());
        move(p, star, landing, 180, -10);
        if (isStar(p)) {
            if (State.stage(p) < 2) State.stage(p, 2);
            tag.remove(COURSE);
            hint(p, State.stage(p) >= 3 ? "§d灵潮星  §f按顺序穿过空中的三道星环可获得额外魔力。" :
                "§d灵潮星  §f走进花心，在奶奶身边潜行冥想。");
        }
    }

    public static void tick(ServerPlayer p) {
        if (!isStar(p) || !p.isAlive() || p.isRemoved() || p.isSpectator()) return;
        ServerLevel level = p.serverLevel();
        CompoundTag tag = State.tag(p);
        int tick = p.tickCount;
        if (p.getY() < 4) {
            // Rescue even an unawakened player who fell between the floating islands.
            BlockPos target = findLanding(level, ARRIVAL, 4, false);
            if (target == null) target = rescuePlatform(level, ARRIVAL);
            if (target != null) move(p, level, target, 180, 10);
            else goHome(p);
            return;
        }
        if (p.getY() >= RETURN_Y && State.stage(p) >= 3 && tick % 5 == 0) {
            goHome(p);
            return;
        }
        if (tick % 20 == 0) {
            State.addXp(p, 1);
            State.refill(p, 20);
        }
        double dx = p.getX() - 0.5, dz = p.getZ() - 0.5;
        double radiusSquared = dx * dx + dz * dz;
        if (State.stage(p) >= 3 && radiusSquared < 48 * 48 && p.getY() > FLOOR + 5)
            runCourse(p, level, tick, tag);
        boolean onDais = Math.abs(p.getY() - CENTER.getY()) < 1.1;
        // The outer moonstone is a way out even if the book has been lost.
        if (onDais && dx * dx + (dz - 7) * (dz - 7) < 0.85 && p.onGround()) {
            int count = p.isShiftKeyDown() ? tag.getInt(LEDGE) + 1 : 0;
            tag.putInt(LEDGE, count);
            if (count >= 40) goHome(p);
            else if (tick % 10 == 0) hint(p, "§b归途  §f在灯石上潜行 2 秒，返回主世界。");
            return;
        }
        if (tag.contains(LEDGE)) tag.remove(LEDGE);
        boolean center = onDais && radiusSquared <= 6.25;
        if (center && p.onGround() && p.isShiftKeyDown()) {
            long now = level.getGameTime();
            int focus = tag.getLong(LAST) == now - 1 ? tag.getInt(FOCUS) + 1 : 1;
            focus = Math.min(focus, FOCUS_TICKS);
            tag.putLong(LAST, now);
            tag.putInt(FOCUS, focus);
            if (focus % 2 == 0) {
                double angle = tick * 0.18;
                double r = 1.0 - 0.65 * (focus / (double) FOCUS_TICKS);
                level.sendParticles(ParticleTypes.END_ROD,
                    p.getX() + r * Math.cos(angle), p.getY() + (tick % 30) / 20.0,
                    p.getZ() + r * Math.sin(angle), 1, 0.03, 0.05, 0.03, 0.003);
            }
            if (tick % 20 == 0) {
                State.addXp(p, 10);
                State.fill(p);
                if (State.stage(p) < 3)
                    level.playSound(null, p.blockPosition(), SoundEvents.AMETHYST_BLOCK_CHIME,
                        SoundSource.PLAYERS, 0.8f, 0.7f + focus / 220f);
            }
            if (focus >= FOCUS_TICKS && State.stage(p) == 2) {
                State.stage(p, 3);
                burst(p);
                p.sendSystemMessage(Component.literal("§d✦ 星辉觉醒  §f化身轮盘已解锁，飞至 Y 244 可回家。"));
            } else if (tick % 10 == 0) {
                if (State.stage(p) == 2)
                    hint(p, "§d冥想  §f" + (focus * 100 / FOCUS_TICKS) + "%   §7保持潜行");
                else if (State.stage(p) >= 3)
                    hint(p, "§d天能涌入  §f魔能充盈  §7·  魔力经验 +11/秒");
            }
        } else if (tick % 30 == 0) {
            if (center && (State.stage(p) < 3 || tick % 240 == 0)) hint(p, "§d花心  §f保持潜行" + (State.stage(p) < 3 ? " 10 秒，唤醒星脉。" : "，吸收天能。"));
            else if (onDais && radiusSquared < 64 && State.stage(p) < 3 && tick % 120 == 0)
                hint(p, "§d走至花心  §f按住潜行键冥想");
            else if (p.getY() > RETURN_Y - 10 && State.stage(p) >= 3)
                hint(p, "§b归途  §f再上升 " + (int)Math.ceil(RETURN_Y - p.getY()) + " 格。");
        }
        if (tick % 5 == 0 && radiusSquared < 625 && Math.abs(p.getY() - FLOOR) < 15) {
            double t = tick * 0.025;
            for (int i = 0; i < 3; ++i) {
                double a = t + i * 2 * Math.PI / 3;
                level.sendParticles(ParticleTypes.END_ROD, 0.5 + 2.4 * Math.sin(a),
                    FLOOR + 1.1, 0.5 + 2.4 * Math.cos(a), 1, 0.04, 0.06, 0.04, 0.004);
            }
        }
    }

    /** Optional ascent challenge. A straight ascent or the book still returns home. */
    private static void runCourse(ServerPlayer p, ServerLevel level, int tick, CompoundTag tag) {
        int n = tag.getInt(COURSE);
        if (n < 0 || n >= GATES.size()) return;
        Vec3 gate = GATES.get(n);
        double x = gate.x - p.getX(), z = gate.z - p.getZ();
        if (x*x + z*z < 9 && Math.abs(gate.y - p.getY() - .7) < 1.15) {
            tag.putInt(COURSE, n + 1);
            int reward = 10 * (n + 1);
            State.addXp(p, reward);
            level.sendParticles(ParticleTypes.END_ROD, gate.x, gate.y, gate.z, 38, 1.5, .45, 1.5, .065);
            level.playSound(null, p.blockPosition(), SoundEvents.AMETHYST_BLOCK_CHIME,
                SoundSource.PLAYERS, 1.3f, 1 + n * .33f);
            hint(p, "§d星环 " + (n + 1) + "/3  §f魔力经验 +" + reward);
        } else if (tick % 4 == 0) {
            double t = 0.08*tick;
            for (int k = 0; k < 3; ++k) {
                double a = t + k * Math.PI * 2 / 3;
                level.sendParticles(ParticleTypes.END_ROD, gate.x + 3*Math.cos(a), gate.y,
                    gate.z + 3*Math.sin(a), 1, .01, .01, .01, .01);
            }
            if (tick % 60 == 0 && p.getY() < RETURN_Y - 10)
                hint(p, "§d星环 " + (n + 1) + "/3  §f" + switch(n) {
                    case 0 -> "青环";
                    case 1 -> "金环";
                    default -> "粉环";
                } + "  §7·  靠近闪光的圆环，或继续向上回家。");
        }
    }

    private static void goHome(ServerPlayer p) {
        ServerLevel earth = p.serverLevel().getServer().overworld();
        CompoundTag tag = State.tag(p);
        BlockPos spawn = earth.getSharedSpawnPos();
        BlockPos home = tag.contains(HOME) ? BlockPos.of(tag.getLong(HOME)) : spawn;
        BlockPos target = findLanding(earth, home, 4, true);
        if (target == null) target = findLanding(earth, spawn, 8, true);
        if (target == null) target = rescuePlatform(earth, spawn);
        if (target == null) {
            hint(p, "§c找不到安全的落脚处，请稍后再试。");
            return;
        }
        move(p, earth, target, tag.getFloat(YAW), 0);
        hint(p, "§b主世界  §f星路仍在书中。");
    }

    private static void move(ServerPlayer p, ServerLevel to, BlockPos pos, float yaw, float pitch) {
        State.tag(p).remove(FOCUS);
        State.tag(p).remove(LAST);
        State.tag(p).remove(LEDGE);
        p.stopRiding();
        p.setDeltaMovement(Vec3.ZERO);
        p.fallDistance = 0;
        p.teleportTo(to, pos.getX() + 0.5, pos.getY(), pos.getZ() + 0.5, yaw, pitch);
        p.setDeltaMovement(Vec3.ZERO);
        p.hurtMarked = true;
        p.fallDistance = 0;
        burst(p);
    }

    private static BlockPos findLanding(ServerLevel w, BlockPos near, int search, boolean surface) {
        if (!w.getWorldBorder().isWithinBounds(near)) return null;
        int[] heights = {0, 1, -1, 2, -2, 3, -3};
        for (int r = 0; r <= search; ++r) {
            for (int x = -r; x <= r; ++x) for (int z = -r; z <= r; ++z) {
                if (Math.max(Math.abs(x), Math.abs(z)) != r) continue;
                for (int h : heights) {
                    BlockPos candidate = near.offset(x, h, z);
                    if (safe(w, candidate)) return candidate;
                }
            }
        }
        if (surface) {
            for (int x = -search; x <= search; ++x) for (int z = -search; z <= search; ++z) {
                BlockPos col = near.offset(x, 0, z);
                if (!w.getWorldBorder().isWithinBounds(col)) continue;
                int y = w.getHeight(Heightmap.Types.MOTION_BLOCKING, col.getX(), col.getZ());
                BlockPos top = new BlockPos(col.getX(), y, col.getZ());
                if (safe(w, top)) return top;
            }
        }
        return null;
    }

    private static boolean safe(ServerLevel w, BlockPos pos) {
        if (!w.isInWorldBounds(pos.below()) || !w.isInWorldBounds(pos.above(2))
                || !w.getWorldBorder().isWithinBounds(pos)) return false;
        BlockPos below = pos.below();
        BlockState floor = w.getBlockState(below);
        return floor.isFaceSturdy(w, below, Direction.UP)
            && !floor.is(Blocks.MAGMA_BLOCK) && !floor.is(Blocks.CACTUS)
            && !floor.is(Blocks.CAMPFIRE) && !floor.is(Blocks.SOUL_CAMPFIRE)
            && w.isEmptyBlock(pos) && w.isEmptyBlock(pos.above()) && w.isEmptyBlock(pos.above(2));
    }

    /** Last resort for void worlds or a dismantled shrine. Never replaces an occupied block. */
    private static BlockPos rescuePlatform(ServerLevel w, BlockPos origin) {
        BlockPos base = w.getWorldBorder().clampToBounds(origin);
        int ground = Math.max(w.getMinBuildHeight() + 1, w.getHeight(Heightmap.Types.MOTION_BLOCKING,
            base.getX(), base.getZ()) + 2);
        int preferred = Math.max(base.getY() - 1, ground);
        for (int y = Math.min(preferred, w.getMaxBuildHeight() - 4); y > w.getMinBuildHeight(); --y) {
            BlockPos floor = new BlockPos(base.getX(), y, base.getZ());
            if (!w.isEmptyBlock(floor) || !w.isEmptyBlock(floor.above()) ||
                !w.isEmptyBlock(floor.above(2)) || !w.isEmptyBlock(floor.above(3))) continue;
            for (int i = -1; i <= 1; ++i) for (int j = -1; j <= 1; ++j)
                place(w, floor.offset(i, 0, j), Blocks.LIGHT_BLUE_STAINED_GLASS);
            if (safe(w, floor.above())) return floor.above();
        }
        return null;
    }

    private static void buildSanctuary(ServerLevel w) {
        for (int x = -8; x <= 8; x++) for (int z = -8; z <= 8; z++) {
            int r = x * x + z * z;
            if (r > 64) continue;
            BlockPos pos = new BlockPos(x, FLOOR, z);
            boolean beam = (x == 0 || z == 0 || Math.abs(x) == Math.abs(z));
            Block block = r > 51 ? Blocks.PURPUR_BLOCK : Blocks.SMOOTH_QUARTZ;
            if (r >= 21 && r <= 29) block = Blocks.AMETHYST_BLOCK;
            if (beam && r > 6 && r < 51) block = Blocks.PURPUR_BLOCK;
            if (r <= 6) block = Blocks.PINK_STAINED_GLASS;
            if (r == 0 || (beam && (r == 8 || r == 49))) block = Blocks.SEA_LANTERN;
            place(w, pos, block);
            if (r <= 6) place(w, pos.below(), Blocks.SEA_LANTERN);
            if (r == 50) {
                for (int h = 1; h <= 3; ++h) place(w, pos.above(h), Blocks.PURPUR_PILLAR);
                place(w, pos.above(4), Blocks.SEA_LANTERN);
                place(w, pos.above(5), Blocks.AMETHYST_CLUSTER);
            }
            if (r == 40) place(w, pos.above(), Blocks.FLOWERING_AZALEA);
        }
    }

    private static void place(ServerLevel w, BlockPos pos, Block block) {
        if (w.isEmptyBlock(pos) && w.getWorldBorder().isWithinBounds(pos))
            w.setBlock(pos, block.defaultBlockState(), Block.UPDATE_CLIENTS);
    }

    private static void hint(ServerPlayer p, String s) {
        p.displayClientMessage(Component.literal(s), true);
    }

    private static void burst(ServerPlayer p) {
        ServerLevel w = p.serverLevel();
        w.sendParticles(ParticleTypes.CHERRY_LEAVES, p.getX(), p.getY() + 1.3, p.getZ(), 26, 0.65, 0.7, 0.65, 0.035);
        w.sendParticles(ParticleTypes.END_ROD, p.getX(), p.getY() + 0.9, p.getZ(), 24, 0.4, 0.45, 0.4, 0.06);
        w.playSound(null, p.blockPosition(), SoundEvents.BEACON_ACTIVATE, SoundSource.PLAYERS, 0.7f, 1.4f);
    }
}
