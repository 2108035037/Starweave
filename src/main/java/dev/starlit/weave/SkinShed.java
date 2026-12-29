package dev.starlit.weave;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.PlayerModel;
import net.minecraft.client.model.geom.ModelLayers;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.client.resources.PlayerSkin;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.player.PlayerModelPart;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import net.neoforged.neoforge.common.NeoForge;
import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.joml.Vector3f;

/** The discarded shell exists only on the client. No image data or world entities are created. */
public final class SkinShed {
    private SkinShed() {}
    private static final int DURATION = 46, RELEASE = 4, CAP = 120;
    private static final Random rng = new Random();
    private static final ArrayList<Tile> plan = new ArrayList<>();
    private static final ArrayList<Flake> flakes = new ArrayList<>();
    private static LocalPlayer owner;
    private static ClientLevel level;
    private static PlayerModel<LocalPlayer> model;
    private static int previous = -1, elapsed = DURATION, generation;

    public static void init(IEventBus bus) {
        NeoForge.EVENT_BUS.addListener(SkinShed::tick);
        NeoForge.EVENT_BUS.addListener(SkinShed::render);
        NeoForge.EVENT_BUS.addListener(SkinShed::leave);
    }

    public static float progress(Player p, float partial) {
        if (State.snapshot().form() != 1) return 0;
        if (p != owner || previous == -1) return 1;
        if (previous != 1) return 0;
        return Mth.clamp((elapsed + partial) / DURATION, 0, 1);
    }

    private static void leave(ClientPlayerNetworkEvent.LoggingOut event) { clear(); }
    private static void clear() {
        owner = null;
        level = null;
        model = null;
        plan.clear();
        flakes.clear();
        previous = -1;
        elapsed = DURATION;
    }

    private static void tick(ClientTickEvent.Post event) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || mc.level == null || mc.getSingleplayerServer() == null) {
            if (owner != null) clear();
            return;
        }
        if (owner != mc.player || level != mc.level) {
            clear();
            owner = mc.player;
            level = mc.level;
        }
        if (mc.isPaused()) return;
        var state = State.snapshot();
        // Treat an uninitialized snapshot like a world change, never like a transformation.
        int id = (state.stage() >= 3 || owner.isCreative()) && owner.isAlive() && !owner.isSpectator() ? state.form() : -1;
        if (id == 1 && previous >= 0 && previous != 1) {
            elapsed = 0;
            ++generation;
            prepare(mc);
        } else if (id != 1) {
            elapsed = DURATION;
        } else if (elapsed < DURATION) ++elapsed;
        previous = id;
        Matrix4f[] poses = null;
        if (model != null && elapsed <= 24 + RELEASE) {
            poses = pose(owner);
            for (Tile t : plan) if (t.at == elapsed) {
                if (flakes.size() >= CAP) flakes.removeFirst();
                flakes.add(new Flake(t, poses[t.part]));
            }
        } else if (model != null) {
            model = null;
            plan.clear();
        }
        for (int i = flakes.size()-1; i >= 0; --i) {
            Flake f = flakes.get(i);
            if (!f.step(f.cycle == generation ? poses : null)) flakes.remove(i);
        }
    }

    // UV coordinates are defined on the standard 64-unit skin grid. Overlay offsets
    // reference the optional outer layer of each corresponding body part.
    private record Tile(int part, int at, Vector3f center, Quaternionf facing, float width,
                        float height, int u, int v, int w, int h, int du, int dv) {}

    private static void prepare(Minecraft mc) {
        plan.clear();
        boolean slim = owner.getSkin().model() == PlayerSkin.Model.SLIM;
        var layer = slim ? ModelLayers.PLAYER_SLIM : ModelLayers.PLAYER;
        model = new PlayerModel<>(mc.getEntityModels().bakeLayer(layer), slim);
        region(0, 0,-8,8,8,8, 0,0,32,0, PlayerModelPart.HAT);
        region(1, 0,0,8,12,4, 16,16,0,16, PlayerModelPart.JACKET);
        float arm = slim ? .5f : 1;
        region(2, arm,-2,slim?3:4,12,4, 32,48,16,0, PlayerModelPart.LEFT_SLEEVE);
        region(3,-arm,-2,slim?3:4,12,4, 40,16,0,16, PlayerModelPart.RIGHT_SLEEVE);
        region(4,0,0,4,12,4, 16,48,-16,0, PlayerModelPart.LEFT_PANTS_LEG);
        region(5,0,0,4,12,4, 0,16,0,16, PlayerModelPart.RIGHT_PANTS_LEG);
    }

    private static void region(int part, float cx, int y, int w, int h, int d,
                               int u, int v, int du, int dv, PlayerModelPart overlay) {
        if (!owner.isModelPartShown(overlay)) { du = 0; dv = 0; }
        for (int face = 0; face < (part == 0 ? 5 : 4); face++) {
            // Omit inward-facing surfaces hidden by an adjacent limb.
            if (face == 1 && (part == 1 || part == 3 || part == 5)) continue;
            if (face == 3 && (part == 1 || part == 2 || part == 4)) continue;
            boolean crown = face == 4;
            int width = (face & 1) == 0 ? w : d;
            int height = crown ? d : h;
            int left = u + switch (face) { case 0,4 -> d; case 1 -> d+w; case 2 -> 2*d+w; default -> 0; };
            Quaternionf q = crown ? new Quaternionf().rotateX(Mth.HALF_PI)
                    : new Quaternionf().rotateY(-face*Mth.HALF_PI).rotateX(Mth.PI);
            int cols = width > 4 ? 2 : 1;
            int rows = part == 0 && face == 0 ? 3 : 2; // Split the face into six small scales.
            for (int row=0; row<rows; row++) for (int col=0; col<cols; col++) {
                int start = Math.round((float)(height*row)/rows), end = Math.round((float)(height*(row+1))/rows);
                int x = col*width/cols, sw = width/cols, sh = end-start;
                float z = crown ? 0 : ((face & 1) == 0 ? d : w)*.5f;
                Vector3f center = q.transform(new Vector3f(x + sw*.5f - width*.5f,
                        (height-start-end)*.5f, z)).add(cx, y + (crown ? 0 : h*.5f), 0).div(16);
                int at = (part == 0 ? 2 : part < 4 ? 8 : 17) + row*(part == 0 ? 2 : 5) + rng.nextInt(3);
                if (crown) at = 2 + row;
                plan.add(new Tile(part, at, center, q, sw/16f, sh/16f,
                        left+x, v+(crown ? 0 : d)+start, sw, sh, du, dv));
            }
        }
    }

    /** A private pose model supplies moving anchors even when the camera hides the player. */
    private static Matrix4f[] pose(LocalPlayer p) {
        float walk = p.walkAnimation.position(), speed = Math.min(1, p.walkAnimation.speed());
        model.crouching = p.isCrouching();
        model.attackTime = p.getAttackAnim(1);
        model.prepareMobModel(p, walk, speed, 1);
        model.setupAnim(p, walk, speed, p.tickCount, Mth.wrapDegrees(p.yHeadRot-p.yBodyRot), p.getXRot());
        PoseStack ps = new PoseStack();
        float size = p.getScale();
        if (p.isCrouching()) ps.translate(0,-size/8,0);
        ps.scale(size,size,size);
        ps.mulPose(new Quaternionf().rotateY((180-p.yBodyRot)*Mth.DEG_TO_RAD));
        if (p.isVisuallySwimming()) {
            ps.mulPose(new Quaternionf().rotateX((-90-p.getXRot())*Mth.DEG_TO_RAD));
            ps.translate(0,-1,.3);
        }
        ps.scale(-.9375f,-.9375f,.9375f);
        ps.translate(0,-1.501,0);
        ModelPart[] parts = {model.head, model.body, model.leftArm, model.rightArm, model.leftLeg, model.rightLeg};
        Matrix4f[] result = new Matrix4f[parts.length];
        for (int i=0; i<parts.length; i++) {
            ps.pushPose();
            parts[i].translateAndRotate(ps);
            result[i] = new Matrix4f(ps.last().pose());
            ps.popPose();
        }
        return result;
    }

    private static final class Flake {
        final Tile tile;
        final int cycle = generation, life = 87 + rng.nextInt(29);
        final float size = owner.getScale() * .9375f;
        final float spin = (rng.nextBoolean()?1:-1)*(.14f + .20f*rng.nextFloat());
        final float floorGap = .009f + rng.nextFloat()*.011f;
        final Quaternionf flat = new Quaternionf().rotateY(2*Mth.PI*rng.nextFloat()).rotateX(-Mth.HALF_PI);
        final Quaternionf orientation = new Quaternionf(), last = new Quaternionf();
        Vec3 pos, old, velocity;
        int age = -1, rest, light = LightTexture.FULL_BRIGHT;

        Flake(Tile tile, Matrix4f pose) {
            this.tile = tile;
            anchor(pose, 0);
        }

        void anchor(Matrix4f pose, float lift) {
            Vector3f offset = pose.transformPosition(new Vector3f(tile.center));
            pose.getUnnormalizedRotation(orientation).mul(tile.facing);
            Vector3f n = orientation.transform(new Vector3f(0, 0, 1));
            double peel = .036 + .121*lift*lift;
            pos = owner.position().add(offset.x+n.x*peel, offset.y+n.y*peel+.052*lift, offset.z+n.z*peel);
            orientation.rotateX(.79f * lift);
            if (velocity == null) {
                Vec3 radial = new Vec3(offset.x, 0, offset.z).normalize();
                velocity = radial.scale(.045 + rng.nextDouble()*.058)
                    .add(n.x*.078, .065+rng.nextDouble()*.095 + n.y*.042, n.z*.078)
                    .add(owner.getDeltaMovement().scale(.4));
            }
        }

        boolean step(Matrix4f[] poses) {
            old = pos;
            last.set(orientation);
            ++age;
            if (age > 150 || rest > life || pos.distanceToSqr(owner.position()) > 48*48) return false;
            if (age <= RELEASE && poses != null) {
                anchor(poses[tile.part], age/(float)RELEASE);
                if (age == RELEASE && rng.nextInt(13) == 0)
                    level.addParticle(ParticleTypes.END_ROD, pos.x,pos.y,pos.z, velocity.x*.18,.012,velocity.z*.18);
            } else if (rest > 0) {
                ++rest;
                if (rest <= 5) orientation.slerp(flat, rest/5f);
                if (rest%10 == 0 && level.noCollision(box().move(0,-.024,0))) rest = 0;
            } else {
                double flutter = Math.sin(.56*age + 10*spin)*.005;
                velocity = velocity.multiply(.952,.936,.952).add(flutter,-.024,-flutter);
                Vec3 delta = Entity.collideBoundingBox(null, velocity, box(), level, List.of());
                pos = pos.add(delta);
                if (Math.abs(velocity.x-delta.x) > 1e-5) velocity = velocity.multiply(-.33,1,1);
                if (Math.abs(velocity.z-delta.z) > 1e-5) velocity = velocity.multiply(1,1,-.33);
                if (Math.abs(velocity.y-delta.y) > 1e-5) {
                    if (velocity.y < 0) {
                        rest = 1;
                        velocity = Vec3.ZERO;
                        orientation.slerp(flat,.47f);
                    } else velocity = velocity.multiply(1,-.22,1);
                } else orientation.rotateXYZ(spin,spin*.23f,.08f);
            }
            if (age == RELEASE+1 || rest == 1 || age%10 == 0) {
                int l = LevelRenderer.getLightColor(level, BlockPos.containing(pos));
                light = LightTexture.pack(Math.max(rest > 0 ? 7 : 11, LightTexture.block(l)), LightTexture.sky(l));
            }
            return true;
        }

        AABB box() { return AABB.ofSize(pos,.129,2*floorGap,.129); }

        void draw(PoseStack ps, VertexConsumer out, Vec3 camera, float partial) {
            Vec3 d = old.lerp(pos,partial).subtract(camera);
            float visibility = Mth.clamp(((float)d.length()-.34f)*3.5f, 0f, 1f);
            float alpha = visibility * Mth.clamp((life-rest-partial)/24f,0f,1f);
            if (alpha < .03f) return;
            ps.pushPose();
            ps.translate(d.x,d.y,d.z);
            ps.mulPose(new Quaternionf(last).slerp(orientation, partial));
            float curl = rest == 0 ? .043f * Mth.sin(Math.min(1,(age+partial)/6)*1.9f)
                    * (.8f+.2f*Mth.sin((age+partial)*.8f)) : .035f*Math.max(0,1-(rest+partial)/4);
            int color = ((int)(255*alpha)<<24) | (rest>life-24 ? 0xffc4f0 : 0xffffff);
            surface(ps.last(), out, curl, color, 0,0,0);
            if (tile.du != 0 || tile.dv != 0) surface(ps.last(),out,curl,color,tile.du,tile.dv,.0014f);
            ps.popPose();
        }

        void surface(PoseStack.Pose pose, VertexConsumer out, float curl, int color, int du, int dv, float offset) {
            float hw = tile.width*size*.5f, hh = tile.height*size*.5f;
            float u0 = (tile.u+du+.015f)/64f, u1 = (tile.u+du+tile.w-.015f)/64f;
            int count = curl == 0 ? 1 : 4;
            for (int i=0;i<count;i++) {
                float a = 2f*i/count-1, b = 2f*(i+1)/count-1;
                float v0 = (tile.v+dv+(1-a)*.5f*tile.h)/64f;
                float v1 = (tile.v+dv+(1-b)*.5f*tile.h)/64f;
                float z0 = offset + curl*a*a, z1 = offset + curl*b*b;
                point(pose,out,-hw,hh*a,z0,u0,v0,color);
                point(pose,out, hw,hh*a,z0,u1,v0,color);
                point(pose,out, hw,hh*b,z1,u1,v1,color);
                point(pose,out,-hw,hh*b,z1,u0,v1,color);
            }
        }

        void point(PoseStack.Pose pose, VertexConsumer out, float x, float y, float z, float u, float v, int color) {
            out.addVertex(pose,x,y,z).setColor(color).setUv(u,v).setOverlay(OverlayTexture.NO_OVERLAY)
                    .setLight(light).setNormal(pose,0,0,1);
        }
    }

    private static void render(RenderLevelStageEvent e) {
        if (e.getStage() != RenderLevelStageEvent.Stage.AFTER_ENTITIES || flakes.isEmpty()) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.player != owner || mc.level != level || owner == null) return;
        var source = mc.renderBuffers().bufferSource();
        RenderType type = RenderType.entityTranslucent(owner.getSkin().texture(), false);
        VertexConsumer out = source.getBuffer(type);
        Vec3 eye = e.getCamera().getPosition();
        float partial = e.getPartialTick().getGameTimeDeltaPartialTick(false);
        PoseStack ps = new PoseStack();
        for (Flake f : flakes) f.draw(ps, out, eye, partial);
        source.endBatch(type);
    }
}
