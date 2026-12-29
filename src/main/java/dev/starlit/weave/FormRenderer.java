package dev.starlit.weave;

import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.player.AbstractClientPlayer;
import com.mojang.math.Axis;
import net.minecraft.client.Minecraft;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ambient.Bat;
import net.minecraft.world.entity.animal.Salmon;
import net.minecraft.world.entity.animal.Rabbit;
import net.minecraft.world.entity.player.Player;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.RenderHandEvent;
import net.neoforged.neoforge.client.event.RenderPlayerEvent;
import net.neoforged.neoforge.common.NeoForge;

/** Player-based energy body, animated in model space. Animal views only use the
 * running game's own renderers. No animal is spawned, ticked, saved or AI-controlled. */
public final class FormRenderer {
    private FormRenderer() {}
    private static LivingEntity view;
    private static int kind;
    private static int lastWalkTick;
    private static String failed = "";
    private static String sampled = "";

    public static void init(IEventBus bus) {
        NeoForge.EVENT_BUS.addListener(FormRenderer::render);
        NeoForge.EVENT_BUS.addListener(FormRenderer::hand);
        NeoForge.EVENT_BUS.addListener(FormRenderer::logout);
    }

    private static void logout(ClientPlayerNetworkEvent.LoggingOut event) { view = null; failed = sampled = ""; }

    private static void hand(RenderHandEvent event) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.getSingleplayerServer() == null || mc.player == null || mc.player.isSpectator()
                || !event.getItemStack().isEmpty()) return;
        // Keep the first-person view of tools and the book, hide only the bare human hand.
        if (State.snapshot().form() > 1) event.setCanceled(true);
    }

    private static void render(RenderPlayerEvent.Pre event) {
        Minecraft mc = Minecraft.getInstance();
        Player p = event.getEntity();
        if (p != mc.player || mc.getSingleplayerServer() == null || p.isSpectator()
                || p.isSleeping() || p.isInvisible() || !p.isAlive()) return;
        var state = State.snapshot();
        int id = state.form();
        if (id < 1 || id > 7) { view = null; return; }

        float partial = event.getPartialTick();
        // Keep the player's matrix stack untouched even if a renderer rejects a preview.
        PoseStack poses = new PoseStack();
        poses.mulPose(event.getPoseStack().last().pose());
        if (id == 1) {
            view = null;
            EnergyBody.render(event,(AbstractClientPlayer)p,poses,partial);
            event.setCanceled(true);
            return;
        }
        String key = id == 7 ? state.animal() : Integer.toString(id);
        if (failed.equals(key)) return;
        try {
            LivingEntity animal = animalView(p, id, state.animal());
            if (animal == null) return;
            // The dispatcher placed the player. A direct renderer call avoids duplicates.
            mc.getEntityRenderDispatcher().getRenderer(animal).render(animal,
                    Mth.rotLerp(partial, p.yBodyRotO, p.yBodyRot), partial, poses,
                    event.getMultiBufferSource(), event.getPackedLight());
            event.setCanceled(true);
        } catch (RuntimeException ex) {
            failed = key;
            view = null;
            com.mojang.logging.LogUtils.getLogger().warn("Showing normal player instead of vessel {}", key, ex);
        }
    }

    private static LivingEntity animalView(Player p, int id, String sample) {
        if (view == null || kind != id || view.level() != p.level() || id == 7 && !sampled.equals(sample)) {
            sampled = sample;
            kind = id;
            lastWalkTick = -1;
            view = switch (id) {
                case 2 -> EntityType.WOLF.create(p.level());
                case 3 -> EntityType.CAT.create(p.level());
                case 4 -> EntityType.BAT.create(p.level());
                // Render as a swimmer. Unticked preview entities never update fluid state.
                case 5 -> new Salmon(EntityType.SALMON, p.level()) {
                    @Override public boolean isInWater() { return true; }
                };
                case 6 -> new Rabbit(EntityType.RABBIT, p.level()) {
                    @Override public float getJumpCompletion(float t) {
                        if (!onGround()) return .5f;
                        if (walkAnimation.speed(t) < .05f) return 0f;
                        return walkAnimation.position(t) * .27f % 1;
                    }
                };
                case 7 -> {
                    EntityType<?> type = Forms.sample(sample);
                    yield type != null && type.create(p.level()) instanceof LivingEntity living ? living : null;
                }
                default -> null;
            };
            if (view instanceof Bat bat) {
                bat.setResting(false);
                bat.flyAnimationState.start(p.tickCount);
            }
        }
        if (view == null) return null;
        view.tickCount = p.tickCount;
        view.copyPosition(p);
        view.yBodyRot = p.yBodyRot;
        view.yBodyRotO = p.yBodyRotO;
        view.yHeadRot = p.yHeadRot;
        view.yHeadRotO = p.yHeadRotO;
        view.xRotO = p.xRotO;
        view.yRotO = p.yRotO;
        view.hurtTime = p.hurtTime;
        view.setDeltaMovement(p.getDeltaMovement());
        view.setOnGround(p.onGround());
        if (p.tickCount != lastWalkTick) {
            view.walkAnimation.update(p.walkAnimation.speed(), 1f);
            lastWalkTick = p.tickCount;
        }
        return view;
    }
}
