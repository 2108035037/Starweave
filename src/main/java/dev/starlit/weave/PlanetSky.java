package dev.starlit.weave;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.BufferUploader;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.Tesselator;
import com.mojang.blaze3d.vertex.VertexFormat;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.client.renderer.ShaderInstance;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import net.neoforged.neoforge.common.NeoForge;
import org.joml.Matrix4f;
import org.lwjgl.opengl.GL11;

/** Client-only. The planet is a small faceted hemisphere, not a borrowed texture.
 * The mentor is a light projection so there is no entity to duplicate, attack or lose. */
public final class PlanetSky {
    private PlanetSky() {}
    private static final int N = 36;
    private static final float[] MESH = new float[N * N * 12];
    private static final int[] COLORS = new int[N * N];

    public static void init(IEventBus bus) {
        bakePlanet();
        NeoForge.EVENT_BUS.addListener(PlanetSky::render);
    }

    private static void render(RenderLevelStageEvent e) {
        boolean sky = e.getStage() == RenderLevelStageEvent.Stage.AFTER_SKY;
        if (!sky && e.getStage() != RenderLevelStageEvent.Stage.AFTER_ENTITIES) return;
        var level = Minecraft.getInstance().level;
        if (level == null || !level.dimension().equals(StarWorld.TIDE)) return;
        Vec3 cam = e.getCamera().getPosition();
        Vec3 center = new Vec3(0.5, StarWorld.FLOOR + 1.0, -1.5);
        if (!sky && cam.distanceToSqr(center) > 80 * 80) return;

        // drawWithShader supplies its own model-view uniform. Apply the camera just once.
        Matrix4f pose = new Matrix4f(RenderSystem.getModelViewMatrix()).invert().mul(e.getModelViewMatrix());
        ShaderInstance old = RenderSystem.getShader();
        float[] oldColor = RenderSystem.getShaderColor().clone();
        boolean cull = GL11.glIsEnabled(GL11.GL_CULL_FACE);
        boolean depth = GL11.glIsEnabled(GL11.GL_DEPTH_TEST);
        boolean writeDepth = GL11.glGetBoolean(GL11.GL_DEPTH_WRITEMASK);
        try {
            RenderSystem.setShader(GameRenderer::getPositionColorShader);
            RenderSystem.setShaderColor(1, 1, 1, 1);
            RenderSystem.disableCull();
            if (sky) RenderSystem.disableDepthTest(); else RenderSystem.enableDepthTest();
            RenderSystem.depthMask(!sky);
            BufferBuilder b = Tesselator.getInstance().begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_COLOR);
            if (sky) {
                float radius = 5.6f + (float)Math.clamp((cam.y - StarWorld.FLOOR) / 22.0, 0.0, 3.0);
                pose.rotateY(-0.36f).rotateX(0.49f).translate(0, 0, -35).rotateZ(-0.22f).scale(radius);
                planet(b, pose);
            } else {
                float t = (level.getGameTime() % 12000) + e.getPartialTick().getGameTimeDeltaPartialTick(false);
                pose.translate((float)(center.x-cam.x), (float)(center.y-cam.y), (float)(center.z-cam.z));
                if (State.snapshot().stage() >= 3) gates(b, pose, center, t);
                guide(b, pose, t);
            }
            BufferUploader.drawWithShader(b.buildOrThrow());
        } finally {
            RenderSystem.depthMask(writeDepth);
            if (depth) RenderSystem.enableDepthTest(); else RenderSystem.disableDepthTest();
            if (cull) RenderSystem.enableCull(); else RenderSystem.disableCull();
            RenderSystem.setShaderColor(oldColor[0], oldColor[1], oldColor[2], oldColor[3]);
            RenderSystem.setShader(() -> old);
        }
    }

    private static void gates(BufferBuilder b, Matrix4f origin, Vec3 center, float t) {
        for (int i = 0; i < StarWorld.GATES.size(); ++i) {
            Vec3 gate = StarWorld.GATES.get(i).subtract(center);
            int color = i == 0 ? 0x73fff4 : i == 1 ? 0xffd581 : 0xff91d4;
            Matrix4f m = new Matrix4f(origin).translate((float)gate.x, (float)gate.y, (float)gate.z)
                .rotateX((float)Math.PI/2).rotateZ(.009f*t);
            ring(b, m, 3f, 3.15f, color);
            ring(b, m, 3.31f, 3.36f, color);
            for (int k = 0; k < 6; k++) {
                Matrix4f gem = new Matrix4f(m).rotateZ((float)(Math.PI*k/3)).translate(0, 3.17f, 0)
                    .rotateZ(.7854f).rotateY(.035f*t);
                box(b,gem,-.18f,-.18f,-.18f,.18f,.18f,.18f,color);
            }
        }
    }

    private static void planet(BufferBuilder b, Matrix4f m) {
        ring(b, m, 0.958f, 1.037f, 0x77c6ef);
        ring(b, m, 1.004f, 1.016f, 0xcaf8ff);
        for (int face = 0; face < COLORS.length; ++face) {
            for (int i = face * 12; i < face * 12 + 12; i += 3)
                b.addVertex(m, MESH[i], MESH[i+1], MESH[i+2]).setColor(COLORS[face]);
        }
    }

    private static void bakePlanet() {
        final double step = Math.PI / N;
        for (int row = 0; row < N; row++) for (int col = 0; col < N; col++) {
            int f = row * N + col;
            double lat = (row - N / 2) * step, lon = (col - N / 2) * step;
            sphere(f*12, lon, lat);
            sphere(f*12+3, lon+step, lat);
            sphere(f*12+6, lon+step, lat+step);
            sphere(f*12+9, lon, lat+step);
            double u = lon + step * 0.5, v = lat + step * 0.5;
            double x = Math.sin(u)*Math.cos(v), y = Math.sin(v), z = Math.cos(u)*Math.cos(v);
            double light = Math.max(0, -0.54*x + 0.58*y + 0.60*z);
            double longitude = Math.toDegrees(u)+25, latitude = Math.toDegrees(v);
            int base = relief(longitude, latitude);
            double cloud = Math.sin(17*x + 31*y*y) + Math.cos(44*y + 7*x) + Math.cos(15*x-23*z);
            if (cloud > 1.65 || latitude < -70 || latitude > 78) base = 0xd8fbff;
            int surface = blend(0x152555, base, 0.27 + 0.73*light);
            COLORS[f] = 0xff000000 | blend(surface, 0xb8efff, 0.63*Math.pow(1-z, 4));
        }
    }

    private static void sphere(int i, double u, double v) {
        MESH[i] = (float)(Math.sin(u)*Math.cos(v));
        MESH[i+1] = (float)Math.sin(v);
        MESH[i+2] = (float)(Math.cos(u)*Math.cos(v));
    }

    /** A hand drawn, coarse geographic design with relief and cloud bands. */
    private static int relief(double x, double y) {
        x += 2.0*Math.sin(y*0.51);
        y += 2.0*Math.cos(x*0.35);
        boolean land = oval(x,y,7,19,25,17) || oval(x,y,26,-3,15,26)
            || oval(x,y,23,-22,9,13) || oval(x,y,36,8,11,9)
            || oval(x,y,47,-19,3,7) || oval(x,y,46,22,10,10)
            || oval(x,y,5,48,14,7) || oval(x,y,28,54,20,13)
            || oval(x,y,24,66,9,8) || oval(x,y,-3,56,4,5)
            || oval(x,y,76,49,48,21) || oval(x,y,81,25,9,15)
            || oval(x,y,103,22,14,14) || oval(x,y,115,-25,9,11)
            || oval(x,y,-59,-7,18,18) || oval(x,y,-64,-31,8,19)
            || oval(x,y,-43,70,18,14);
        if (land) {
            if (y > 66 && x < 0) return 0xecffff;
            if (y > 14 && y < 32 && x > -24 && x < 60) return 0xe6ce90;
            return Math.sin((x+y)*0.43) > 0 ? 0x52ca99 : 0x69d8a7;
        }
        return Math.sin((x-y)*0.17) > 0 ? 0x247ac6 : 0x2669bf;
    }

    private static boolean oval(double x, double y, int a, int b, int rx, int ry) {
        return (x-a)*(x-a)/(rx*rx) + (y-b)*(y-b)/(ry*ry) < 1.0;
    }
    private static int blend(int a, int b, double t) {
        int color = 0;
        for(int n = 0; n < 24; n += 8)
            color |= ((int)(((a >> n)&255)*(1-t) + ((b >> n)&255)*t)) << n;
        return color;
    }

    private static void guide(BufferBuilder b, Matrix4f m, float time) {
        m.translate(0, .31f + .07f*(float)Math.sin(time*.052f), 0);
        Matrix4f halo = new Matrix4f(m).translate(0, .88f, -.36f);
        ring(b, halo, .695f, .712f, 0xf8b3ff);
        ring(b, halo, .775f, .782f, 0xffecd2);
        // Crossed legs, robe, sash, collar and sleeves.
        box(b,m,-.47f,0,-.20f,.47f,.22f,.37f,0x734fa6);
        box(b,m,-.33f,.14f,-.22f,.33f,.70f,.22f,0x9775da);
        box(b,m,-.34f,.30f,-.23f,.34f,.36f,.23f,0xffb598);
        box(b,m,-.29f,.68f,-.17f,.29f,.75f,.21f,0xfcd2ea);
        for (int side : new int[] {-1,1}) {
            Matrix4f arm = new Matrix4f(m).translate(side*.38f,.46f,0);
            box(b,arm,-.10f,-.21f,-.14f,.10f,.22f,.20f,0xb196fc);
            box(b,arm,-.11f,-.27f,.17f,.11f,-.10f,.37f,0xe7b8ff);
            box(b,new Matrix4f(arm).translate(-side*.16f,0,0),-.13f,-.24f,.20f,.13f,-.11f,.35f,0xffc4b2);
        }
        // Silver bun, cheeks and closed eyes.
        box(b,m,-.26f,.74f,-.24f,.26f,1.24f,.26f,0xf7baa5);
        box(b,m,-.29f,1.15f,-.27f,.29f,1.31f,.28f,0xfff6ea);
        box(b,m,-.29f,.79f,-.28f,.29f,1.22f,.08f,0xd4cbec);
        box(b,m,-.17f,1.29f,-.24f,.17f,1.49f,.06f,0xe5e3ff);
        box(b,m,-.18f,1.32f,-.25f,.18f,1.36f,.07f,0xf9ae8c);
        for (int side : new int[]{-1,1}) {
            Matrix4f eye = new Matrix4f(m).translate(side*.13f, 0, 0);
            box(b,eye,-.052f,.965f,.258f,.052f,.994f,.268f,0x553759);
            box(b,eye,-.067f,1.033f,.258f,.067f,1.059f,.268f,0xfff3df);
        }
        Matrix4f spark = new Matrix4f(m).translate(0,.46f,.36f).rotateY(time*.035f).rotateZ(.7854f);
        box(b,spark,-.075f,-.075f,-.075f,.075f,.075f,.075f,0x9ffffa);
    }

    private static void ring(BufferBuilder b, Matrix4f pose, float r1, float r2, int color) {
        int c = color | 0xff000000;
        for (int i = 0; i < 64; ++i) {
            double a = Math.PI*i/32, d = Math.PI*(i+1)/32;
            float x = (float)Math.cos(a), y = (float)Math.sin(a);
            float u = (float)Math.cos(d), v = (float)Math.sin(d);
            b.addVertex(pose,r1*x,r1*y,0).setColor(c);
            b.addVertex(pose,r2*x,r2*y,0).setColor(c);
            b.addVertex(pose,r2*u,r2*v,0).setColor(c);
            b.addVertex(pose,r1*u,r1*v,0).setColor(c);
        }
    }

    private static void box(BufferBuilder b, Matrix4f m, float l,float d,float n,float r,float u,float f,int rgb) {
        int light = 0xff000000 | rgb;
        int dark = 0xff000000 | blend(rgb, 0x361655, .35);
        int mid = 0xff000000 | blend(rgb, 0x361655, .14);
        for (float z : new float[] {n,f}) {
            b.addVertex(m,l,d,z).setColor(mid); b.addVertex(m,l,u,z).setColor(mid);
            b.addVertex(m,r,u,z).setColor(mid); b.addVertex(m,r,d,z).setColor(mid);
        }
        for (float x : new float[] {l,r}) {
            b.addVertex(m,x,d,n).setColor(dark); b.addVertex(m,x,u,n).setColor(dark);
            b.addVertex(m,x,u,f).setColor(dark); b.addVertex(m,x,d,f).setColor(dark);
        }
        for (float y : new float[] {d,u}) {
            int c = y == d ? dark : light;
            b.addVertex(m,l,y,n).setColor(c); b.addVertex(m,l,y,f).setColor(c);
            b.addVertex(m,r,y,f).setColor(c); b.addVertex(m,r,y,n).setColor(c);
        }
    }
}
