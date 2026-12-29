package dev.starlit.weave;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.renderer.*;
import net.minecraft.client.renderer.entity.layers.PlayerItemInHandLayer;
import net.minecraft.client.renderer.entity.player.PlayerRenderer;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.client.resources.PlayerSkin;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.client.event.RenderArmEvent;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import net.neoforged.neoforge.client.event.RenderPlayerEvent;
import net.neoforged.neoforge.common.NeoForge;
import org.joml.Matrix4f;
import org.joml.Vector3f;

/** The game supplies its own player rig. The skin, eyelids and shell use matching UV grids. */
final class EnergyBody {
    private EnergyBody() {}
    private static final int FULL=LightTexture.FULL_BRIGHT, NONE=OverlayTexture.NO_OVERLAY;
    private static ResourceLocation texture(String name){
        return ResourceLocation.fromNamespaceAndPath("starweave","textures/entity/"+name+".png");
    }
    private static final ResourceLocation[] SKINS={texture("aurora"),texture("aurora_blink"),
        texture("aurora_slim"),texture("aurora_slim_blink")};
    private static final ResourceLocation[] GLOWS={texture("field"),texture("field_slim")};

    static void init(){
        NeoForge.EVENT_BUS.addListener(EnergyBody::arm);
        NeoForge.EVENT_BUS.addListener(EnergyBody::world);
    }
    private static float rise(float a,float b,float v){
        float t=Mth.clamp((v-a)/(b-a),0,1);
        return t*t*(3-2*t);
    }
    static void render(RenderPlayerEvent.Pre e,AbstractClientPlayer p,PoseStack ps,float pt){
        var m=e.getRenderer().getModel();
        var buf=e.getMultiBufferSource();
        float age=p.tickCount+pt, yaw=Mth.rotLerp(pt,p.yBodyRotO,p.yBodyRot);
        float headYaw=Mth.wrapDegrees(Mth.rotLerp(pt,p.yHeadRotO,p.yHeadRot)-yaw);
        float pitch=p.getViewXRot(pt), s=p.getScale()*.9375f;
        float walk=p.isPassenger()?0:p.walkAnimation.position(pt);
        float speed=p.isPassenger()?0:Math.min(1,p.walkAnimation.speed(pt));
        float f=SkinShed.progress(p,pt), time=f*46;
        m.young=false;
        m.riding=p.isPassenger() && p.getVehicle().shouldRiderSit();
        m.attackTime=p.getAttackAnim(pt);
        m.crouching=p.isCrouching();
        m.prepareMobModel(p,walk,speed,pt);
        m.setupAnim(p,walk,speed,age,headYaw,pitch);
        ps.pushPose();
        ps.mulPose(Axis.YP.rotationDegrees(180-yaw));
        if(p.isFallFlying()){
            float t=(p.getFallFlyingTicks()+pt)*.1f;
            ps.mulPose(Axis.XP.rotationDegrees((-90-pitch)*Math.min(1,t*t)));
        }else if(p.getSwimAmount(pt)>0){
            ps.mulPose(Axis.XP.rotationDegrees((-90-(p.isInWater()?pitch:0))*p.getSwimAmount(pt)));
            if(p.isVisuallySwimming()) ps.translate(0,-s,.3*s);
        }
        ps.scale(-s,-s,s);
        ps.translate(0,-1.501,0);
        ps.pushPose();
        m.head.translateAndRotate(ps);
        Matrix4f head=new Matrix4f(ps.last().pose());
        ps.popPose();
        Layer layer=new Layer(p,buf,e.getPackedLight(),age);
        layer.part(ps,m.head,m.hat,-4,rise(2,12,time));
        layer.part(ps,m.body,m.jacket,6,rise(8,19,time));
        layer.part(ps,m.leftArm,m.leftSleeve,4,rise(8,19,time));
        layer.part(ps,m.rightArm,m.rightSleeve,4,rise(8,19,time));
        layer.part(ps,m.leftLeg,m.leftPants,6,rise(17,28,time));
        layer.part(ps,m.rightLeg,m.rightPants,6,rise(17,28,time));
        if(!p.getMainHandItem().isEmpty() || !p.getOffhandItem().isEmpty()){
            new PlayerItemInHandLayer<>(e.getRenderer(),Minecraft.getInstance().getEntityRenderDispatcher().getItemInHandRenderer())
                .render(ps,buf,e.getPackedLight(),p,walk,speed,pt,age,headYaw,pitch);
        }
        ps.popPose();
        HairRenderer.draw(ps,buf,p,pt,rise(4,46,time),head);
    }

    private static final class Layer {
        final ResourceLocation core,field,skin;
        final MultiBufferSource buffers;
        final int light;
        final float pulse;
        Layer(AbstractClientPlayer p,MultiBufferSource b,int l,float age){
            int slim=p.getSkin().model()==PlayerSkin.Model.SLIM?1:0;
            boolean blink=(p.tickCount+31)%97<3;
            core=SKINS[slim*2+(blink?1:0)];
            field=GLOWS[slim];
            skin=p.getSkin().texture();
            buffers=b;
            light=l;
            pulse=.5f+.5f*Mth.sin(age*.115f);
        }
        private static RenderType glow(ResourceLocation texture){
            return RenderType.EYES.apply(texture, RenderStateShard.TRANSLUCENT_TRANSPARENCY);
        }
        void part(PoseStack ps,ModelPart limb,ModelPart outer,int center,float weight){
            if(weight<=0){
                limb.render(ps,buffers.getBuffer(RenderType.entitySolid(skin)),light,NONE);
                outer.render(ps,buffers.getBuffer(RenderType.entityTranslucent(skin)),light,NONE);
                return;
            }
            limb.render(ps,buffers.getBuffer(RenderType.entitySolid(core)),FULL,NONE);
            // Offset each shell about its own rotating centre, including while walking.
            Vector3f c=new Vector3f(0,center,0).rotateX(limb.xRot).rotateY(limb.yRot).rotateZ(limb.zRot)
                    .add(limb.x,limb.y,limb.z).mul(.0625f);
            shell(ps,limb,c,1.002f,glow(core),FULL,0xEBFFFFFF);
            if(weight<1){
                int tint=(Math.round((1-weight)*255)<<24)|0xffffff;
                shell(ps,limb,c,1.006f,RenderType.entityTranslucent(skin),light,tint);
                outer.render(ps,buffers.getBuffer(RenderType.entityTranslucent(skin)),light,NONE,tint);
            }
            float size=center<0?.092f:.125f;
            shell(ps,limb,c,1+size*.55f,glow(field),FULL,
                (Math.round(218*weight)<<24)|0xffc4ef);
            shell(ps,limb,c,1+size*(1.18f+.15f*pulse),glow(field),FULL,
                (Math.round((132+39*pulse)*weight)<<24)|0xff57cf);
        }
        void shell(PoseStack ps,ModelPart limb,Vector3f c,float scale,RenderType type,int light,int argb){
            ps.pushPose();
            float d=1-scale;
            ps.translate(c.x*d,c.y*d,c.z*d);
            ps.scale(scale,scale,scale);
            limb.render(ps,buffers.getBuffer(type),light,NONE,argb);
            ps.popPose();
        }
    }

    private static void arm(RenderArmEvent e){
        var mc=Minecraft.getInstance();
        var p=e.getPlayer();
        if(p!=mc.player || mc.getSingleplayerServer()==null || State.snapshot().form()!=1 ||
                p.isSpectator() || p.isInvisible() || !p.isAlive()) return;
        float pt=mc.getTimer().getGameTimeDeltaPartialTick(false);
        float w=rise(8,19,SkinShed.progress(p,pt)*46);
        if(w<=0 || !(mc.getEntityRenderDispatcher().getRenderer(p) instanceof PlayerRenderer r))return;
        var m=r.getModel();
        m.attackTime=0; m.crouching=false; m.riding=false; m.swimAmount=0;
        m.setupAnim(p,0,0,0,0,0);
        boolean right=e.getArm()==HumanoidArm.RIGHT;
        ModelPart limb=right?m.rightArm:m.leftArm, sleeve=right?m.rightSleeve:m.leftSleeve;
        limb.xRot=sleeve.xRot=0;
        limb.visible=true;
        sleeve.visible=p.isModelPartShown(right?net.minecraft.world.entity.player.PlayerModelPart.RIGHT_SLEEVE:
                                              net.minecraft.world.entity.player.PlayerModelPart.LEFT_SLEEVE);
        new Layer(p,e.getMultiBufferSource(),e.getPackedLight(),p.tickCount+pt).part(e.getPoseStack(),limb,sleeve,4,w);
        e.setCanceled(true);
    }

    private static void world(RenderLevelStageEvent e){
        if(e.getStage()!=RenderLevelStageEvent.Stage.AFTER_ENTITIES)return;
        Minecraft mc=Minecraft.getInstance();
        var p=mc.player;
        if(p==null || !p.isAlive() || p.isSpectator() || mc.getSingleplayerServer()==null ||
                State.snapshot().form()!=1)return;
        var block=HairControl.preview();
        var at=HairControl.previewPos();
        boolean first=mc.options.getCameraType().isFirstPerson();
        if(!first && (block==null || at==null))return;
        if(first && HairControl.targets().isEmpty() && !HairRenderer.isRetracting())return;
        float pt=e.getPartialTick().getGameTimeDeltaPartialTick(false);
        Vec3 eye=e.getCamera().getPosition();
        var buffers=mc.renderBuffers().bufferSource();
        PoseStack ps=new PoseStack();
        ps.mulPose(new Matrix4f(RenderSystem.getModelViewMatrix()).invert().mul(e.getModelViewMatrix()));
        if(block!=null && at!=null){
            ps.pushPose();
            ps.translate(at.x-eye.x,at.y-eye.y,at.z-eye.z);
            ps.scale(.80f,.80f,.80f);
            ps.translate(-.5,-.5,-.5);
            mc.getBlockRenderer().renderSingleBlock(block,ps,buffers,FULL,NONE);
            LevelRenderer.renderLineBox(ps,buffers.getBuffer(RenderType.lines()),-.012,-.012,-.012,
                    1.012,1.012,1.012,1f,.48f,.84f,.9f);
            ps.popPose();
        }
        if(first){
            Vec3 rel=p.getPosition(pt).subtract(eye);
            ps.translate(rel.x,rel.y,rel.z);
            HairRenderer.firstPerson(ps,buffers,p,pt);
        }
        buffers.endBatch();
    }
}
