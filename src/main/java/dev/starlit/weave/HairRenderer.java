package dev.starlit.weave;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import java.util.List;

/** Procedural, full-bright energy locks. All dynamics are local to the render thread.
 * Positions are relative to the feet until the last step, including at the world border. */
public final class HairRenderer {
    private HairRenderer() {}
    private static final double TAU = 2 * Math.PI;
    private static final Vec3 UP = new Vec3(0,1,0);
    private static final int LIMIT = 7, SIDES = 8;
    private static final class Lock {
        double spread, weight, grip, hand;
        boolean block;
        Vec3 target;
    }
    private static final Lock[] locks = new Lock[LIMIT];
    static { for(int i=0;i<LIMIT;i++) locks[i]=new Lock(); }
    private static int owner, world;
    private static double lastTime = -1000;
    private static Vec3 lastPlace, breeze = Vec3.ZERO, wake = Vec3.ZERO, facing = Vec3.ZERO;
    private static double width;
    private static final Vec3[] path = new Vec3[68];
    private static final double[] radii = new double[path.length];

    public static void draw(PoseStack pose, MultiBufferSource buffers, AbstractClientPlayer p,
                            float partial, float growth, Matrix4f head) {
        if (growth <= .001f) return;
        Matrix4f local = new Matrix4f(pose.last().pose()).invert().mul(head);
        drawLocks(pose, buffers, p, partial, sat(growth), local);
    }

    static boolean isRetracting(){
        for(Lock lock:locks) if(lock.grip>0)return true;
        return false;
    }
    public static void firstPerson(PoseStack pose, MultiBufferSource buffers, AbstractClientPlayer p, float partial) {
        drawLocks(pose,buffers,p,partial,1,null);
    }

    private static double sat(double n) {return Math.max(0, Math.min(1,n));}
    private static double ease(double n) { n=sat(n); return n*n*(3-2*n); }
    private static Vec3 normalized(Vec3 v, Vec3 fallback) {
        return v.lengthSqr()<1.0e-9 ? fallback : v.normalize();
    }
    private static Vec3 point(Matrix4f m, double x, double y, double z) {
        Vector3f a=m.transformPosition((float)x,(float)y,(float)z,new Vector3f());
        return new Vec3(a.x,a.y,a.z);
    }

    /** A fast and a slow velocity filter give the ends inertia without a frame-rate-dependent spring. */
    private static void animate(AbstractClientPlayer p, Vec3 position, Vec3 direction, Vec3 side, double time,
                                int count, List<Vec3> targets) {
        double dt=time-lastTime;
        int playerKey=System.identityHashCode(p), worldKey=System.identityHashCode(p.level());
        boolean reset=playerKey!=owner || worldKey!=world || lastPlace==null
            || dt>12 || dt<-.5 || lastPlace.distanceToSqr(position)>144;
        owner=playerKey;
        world=worldKey;
        if(reset) {
            breeze=wake=Vec3.ZERO;
            facing=direction;
        } else if(dt>1.0e-4) {
            Vec3 raw=position.subtract(lastPlace).scale(1/dt);
            // Bound the apparent wind on a dash, portal transition, or network correction.
            raw=raw.scale(1 / Math.sqrt(.115+raw.lengthSqr()));
            breeze=breeze.lerp(raw,1-Math.exp(-dt*.43));
            wake=wake.lerp(breeze,1-Math.exp(-dt*.19));
            facing=normalized(facing.lerp(direction,1-Math.exp(-dt*.34)),direction);
        }
        if (reset || dt>1.0e-4) {
            lastTime=time;
            lastPlace=position;
        }
        double step=reset ? 1 : 1-Math.exp(-Math.max(0,dt)*.41);
        width+=(.207/Math.sqrt(count)-width)*step;
        Vec3 preview=HairControl.previewPos();
        for(int i=0;i<LIMIT;i++) {
            Lock lock=locks[i];
            boolean live=i<count;
            double fan=live && count>1 ? 2.0*i/(count-1)-1 : 0;
            if(reset) {
                lock.grip=0;
                lock.hand=(i&1)==0?-1:1;
                lock.target=null;
                lock.spread=fan;
                lock.weight=live?1:0;
            }
            lock.spread+=(fan-lock.spread)*step;
            lock.weight+=((live?1:0)-lock.weight)*step;
            Vec3 end=live && i<targets.size()?targets.get(i):null;
            // Reject corrupt or stale coordinates before emitting geometry.
            if(end!=null && !(position.distanceToSqr(end)<256*256)) end=null;
            if(end!=null) {
                double lateral=end.subtract(position).dot(side);
                if(Math.abs(lateral)>.26) lock.hand+=(Math.signum(lateral)-lock.hand)*step;
                lock.block=end.equals(preview);
                lock.target=lock.target==null || lock.block || lock.target.distanceToSqr(end)>16
                    ? end : lock.target.lerp(end,1-Math.exp(-Math.max(0,dt)*1.1));
                lock.grip=sat(lock.grip+(reset?.12:Math.max(0,dt)/5.5));
            } else {
                lock.grip=sat(lock.grip-Math.max(0,dt)/6);
                if(lock.grip==0 || (lock.target!=null && position.distanceToSqr(lock.target)>256*256)) {
                    lock.target=null;
                    lock.grip=0;
                }
            }
        }
    }

    private static void drawLocks(PoseStack pose, MultiBufferSource buffers, AbstractClientPlayer p,
                                  float partial, double growth, Matrix4f head) {
        boolean fp=head==null;
        double time=p.tickCount+(double)partial;
        Vec3 position=p.getPosition(partial);
        float yaw=Mth.rotLerp(partial,p.yHeadRotO,p.yHeadRot);
        float body=Mth.rotLerp(partial,p.yBodyRotO,p.yBodyRot);
        Vec3 forward=Vec3.directionFromRotation(0, Mth.rotLerp(.45f,body,yaw));
        Vec3 look=p.getViewVector(partial);
        Vec3 side=UP.cross(Vec3.directionFromRotation(0,yaw)).normalize();
        Vec3 vertical=normalized(look.cross(side),UP);
        int count=Math.max(1,Math.min(LIMIT,HairControl.count()));
        animate(p,position,forward,side,time,count,HairControl.targets());
        boolean flying=p.getAbilities().flying || p.isFallFlying() || p.isVisuallySwimming();
        double speed=sat(wake.length()*(flying?1.3:.85));
        double size=p.getScale();
        Vec3 eye=UP.scale(p.getEyeHeight());
        Vec3 back=fp ? forward.reverse() : normalized(point(head,0,0,1).subtract(point(head,0,0,0)),forward.reverse());
        Vec3 crown=fp ? vertical : normalized(point(head,0,-1,0).subtract(point(head,0,0,0)),UP);
        Vec3 fanSide=normalized(UP.cross(facing),side);
        VertexConsumer out=null;
        for(int i=0;i<LIMIT;i++) {
            Lock lock=locks[i];
            if(lock.weight<.012 || (fp && lock.grip<=0)) continue;
            if(out==null) out=buffers.getBuffer(RenderType.debugQuads());
            double f=lock.spread, phase=i*2.39996;
            double reach=ease(lock.grip), length=growth*(.24+.76*Math.sqrt(lock.weight));
            double radius=width*size*Math.sqrt(lock.weight*growth);
            Vec3 target=lock.target==null ? eye : lock.target.subtract(position);
            double hand=lock.hand;
            Vec3 root;
            if(fp) {
                // Start behind the near plane, above the temple. Follow the camera when looking straight down.
                root=eye.add(side.scale((hand*.46+f*.14)*size)).add(vertical.scale((.47+.09*Math.abs(f))*size))
                    .subtract(look.scale(.14*size));
                radius=Math.min(radius,.054*size)*ease(lock.grip*2);
                if(radius<.0007) continue;
            } else {
                root=point(head,.165*f,-.42+.038*Math.abs(f),.123);
            }
            double distance=root.distanceTo(target);
            // More subdivisions along extended hair, with extra resolution around the coiled tip.
            int n=reach==0?26:Math.min(64,44+(int)(distance*.94));
            for(int j=0;j<=n;j++) {
                double t=(double)j/n;
                double u=t*length;
                double w=time*.132-5.9*u+phase;
                double lift=1.64-.49*f*f+.125*Math.sin(phase+.086*time);
                double spread=(1.04+.09*Math.sin(.075*time))*f;
                double curl=.25*Math.sin(w)+.112*Math.cos(.079*time-9*u+phase*.5);
                double breezeSide=.13*Math.sin(.081*time-4.8*u);
                Vec3 free;
                if(fp) {
                    free=root.add(vertical.scale(.7*t*size)).subtract(look.scale(.58*t*size));
                } else {
                    double base=u*Math.exp(-5.1*u);
                    double drift=u*(1.15-.15*u);
                    double flight=flying?.55+.45*speed:speed;
                    // The root follows the skull, the free end follows the slower wake.
                    Vec3 offset=crown.scale(.94*base).add(back.scale(1.2*base))
                        .add(UP.scale(u*(lift*(1-.56*flight)+.18*Math.sin(Math.PI*u)
                            +u*.09*Math.cos(w))))
                        .add(fanSide.scale(drift*(spread+(curl+.19*Math.sin(2.1*u+phase))*(.24+.76*width/.207)+breezeSide)))
                        .subtract(facing.scale(u*(.53+.54*flight+.145*Math.sin(w*.88)+.13*Math.abs(f))))
                        .subtract(breeze.lerp(wake,u).scale(u*u*(flying?1.56:1.02)));
                    free=root.add(offset.scale(size));
                }
                double taper=Math.pow(Math.max(0,1-t*t),.79)*(.94+.13*Math.sin(t*TAU-.42)+.045*Math.cos(w));
                if(reach>0) {
                    Vec3 wound=grasp(root,target,side,vertical,look,phase,time,t,f,fp,size,distance,i,hand,lock.block);
                    free=free.lerp(wound,reach);
                    double twine=(fp?.77:.54)*(.95-.22*t)*(1-.97*ease((t-.927)/.073));
                    taper+=(twine-taper)*reach;
                }
                path[j]=free;
                radii[j]=Math.max(.0003,radius*taper);
            }
            tube(out,pose.last(),n,side,time,phase,fp,reach);
        }
    }

    /** A curved lead-in and a final turn around the target. Match the end tangent of the
     * cubic to the coil entry so the cross section does not fold over at the join. */
    private static Vec3 grasp(Vec3 root, Vec3 end, Vec3 side, Vec3 vertical, Vec3 look,
                              double phase, double time, double t, double f, boolean fp,
                              double size, double distance, int index, double hand, boolean block) {
        double split=.715, sign=(index&1)==0?-1:1;
        double arm=fp?hand*(.56+.16*Math.abs(f)):f*.86;
        double a=sign*1.12+f*.63+.18*Math.sin(.071*time+phase);
        Vec3 right=side.scale(Math.sin(a)).add(vertical.scale(Math.cos(a)));
        Vec3 tangent=side.scale(Math.cos(a)*sign).subtract(vertical.scale(Math.sin(a)*sign));
        double r=block?.70:Math.min(.67,.14+.146*distance);
        Vec3 entry=end.add(right.scale(r)).subtract(look.scale(.18));
        if(t<=split) {
            double v=t/split, q=1-v;
            Vec3 c1=root.add(side.scale(arm*size)).add(vertical.scale((fp?.43:.81)*size))
                .add(look.scale(Math.min(distance*.25,1.1)));
            Vec3 c2=entry.subtract(tangent.scale(.97*r)).subtract(look.scale(.31));
            double wave=Math.sin(Math.PI*v)*Math.sin(Math.PI*v);
            return root.scale(q*q*q).add(c1.scale(3*q*q*v)).add(c2.scale(3*q*v*v)).add(entry.scale(v*v*v))
                .add(side.scale(.088*wave*Math.sin(time*.18-6*v+phase)))
                .add(vertical.scale(.097*wave*Math.cos(time*.16-8*v+phase)));
        }
        double h=(t-split)/(1-split), angle=TAU*1.085*h;
        double width=r*(1-(block?.12:.20)*h*h);
        return end.add(right.scale(width*Math.cos(angle))).add(tangent.scale(width*Math.sin(angle)))
                .add(look.scale(-.18+.36*h));
    }

    private static final class Ring {
        final Vec3[] shell=new Vec3[SIDES], halo=new Vec3[SIDES];
        final int[] color=new int[SIDES];
        int glow;
        Vec3 filamentA, filamentB;
    }
    private static final Ring ringA=new Ring(), ringB=new Ring();
    private static final double[] X={1,.707107,0,-.707107,-1,-.707107,0,.707107};
    private static final double[] Y={0,.707107,1,.707107,0,-.707107,-1,-.707107};

    /** Transport a smooth orthogonal frame along the curved centerline. Two nested
     * translucent skins, a narrow filament and travelling highlights share this frame. */
    private static void tube(VertexConsumer out, PoseStack.Pose pose, int n, Vec3 side, double time,
                             double phase, boolean fp, double reach) {
        Vec3 axis=side, tangent=UP;
        Ring prev=ringA, curr=ringB;
        double shine=(time*.020+phase*.37)%1;
        for(int j=0;j<=n;j++) {
            double t=(double)j/n, radius=radii[j];
            Vec3 center=path[j];
            tangent=normalized(path[Math.min(n,j+1)].subtract(path[Math.max(0,j-1)]),tangent);
            Vec3 cross=tangent.cross(axis);
            if(cross.lengthSqr()<.00001) cross=tangent.cross(Math.abs(tangent.y)<.9?UP:new Vec3(0,0,1));
            cross=cross.normalize();
            axis=cross.cross(tangent).normalize();
            double roll=.35*Math.sin(phase+t*5.7-time*.11)+.59*t;
            double a=Math.cos(roll), b=Math.sin(roll);
            Vec3 across=axis.scale(a).add(cross.scale(b));
            Vec3 depth=cross.scale(a).subtract(axis.scale(b));
            double flash=1-ease(Math.abs(shine-t)/.153);
            double flare=.13+.12*Math.sin(phase+t*8-time*.155)+.36*flash;
            int luster=mix(0xff148d,0xff65c1,sat(t*.9+flare*.5));
            int edge=mix(0xab0e76,0xfd258e,sat(t+.17));
            int pearl=mix(0xff9cda,0xfff3ff,sat(.27+t*.47+flash*.55));
            int alpha=(int)(247*(1-.6*ease((t-.92)*12.5)));
            curr.glow=((int)((33+23*flash)*(1-ease((t-.89)/.11)))<<24)|0xff3db1;
            for(int k=0;k<SIDES;k++) {
                Vec3 normal=across.scale(X[k]).add(depth.scale(Y[k]*(.74+.16*reach)));
                curr.shell[k]=center.add(normal.scale(radius));
                curr.halo[k]=center.add(normal.scale(radius*1.29+.007*(1-t)));
                int rgb=switch(k) {
                    case 0,4 -> edge;
                    case 1,5 -> mix(edge,luster,.73);
                    case 2,6 -> mix(luster,pearl,.55+flare*.55);
                    default -> mix(luster,0xff4da9,.33);
                };
                curr.color[k]=alpha<<24|rgb;
            }
            // A silk-thin crescent follows the roll of the broad lock and catches the light.
            double strand=radius*(1.13+.19*Math.sin(phase+7*t-time*.137));
            Vec3 glint=center.add(across.scale(-strand)).add(depth.scale(.08*radius));
            curr.filamentA=glint.add(depth.scale(radius*.073));
            curr.filamentB=glint.subtract(depth.scale(radius*.073));
            if(j>0) {
                for(int k=0;k<SIDES;k++) {
                    int l=(k+1)%SIDES;
                    vertex(out,pose,prev.shell[k],prev.color[k]);
                    vertex(out,pose,curr.shell[k],curr.color[k]);
                    vertex(out,pose,curr.shell[l],curr.color[l]);
                    vertex(out,pose,prev.shell[l],prev.color[l]);
                    if (!fp || (k&1)==0) {
                        // Pair neighboring faces for the softer first-person envelope.
                        int m=(k+(fp?2:1))%SIDES;
                        vertex(out,pose,prev.halo[k],prev.glow);
                        vertex(out,pose,curr.halo[k],curr.glow);
                        vertex(out,pose,curr.halo[m],curr.glow);
                        vertex(out,pose,prev.halo[m],prev.glow);
                    }
                }
                int lineTint=(int)(210*Math.min(1,6*t)*(1-ease((t-.8)*5)))<<24|pearl;
                vertex(out,pose,prev.filamentA,lineTint);
                vertex(out,pose,curr.filamentA,lineTint);
                vertex(out,pose,curr.filamentB,lineTint);
                vertex(out,pose,prev.filamentB,lineTint);
            }
            Ring swap=prev; prev=curr; curr=swap;
        }
        // Tiny rising shards drift beyond the edge. Their time comes from the game,
        // so both their trajectories and the flow pause with the integrated server.
        int sparkCount=fp?1:3;
        for(int k=0;k<sparkCount;k++) {
            double t=(shine+.327*k)%1;
            double envelope=Math.sin(Math.PI*t);
            if(envelope<.08)continue;
            double u=.18+.82*t, index=u*n;
            int j=Math.min(n-1,(int)index);
            Vec3 center=path[j].lerp(path[j+1],index-j);
            double off=radii[j]*(1.07+.5*t)+.092*t*(1-reach);
            Vec3 here=center.add(side.scale(off*Math.cos(k*2.1+phase-3*t)))
                .add(UP.scale(off*.63*Math.sin(k+4*t+phase)));
            double size=Math.min(.038,radii[0]*.24)*envelope;
            if(size>.002) {
                sparkle(out,pose,here,side,UP,size);
                sparkle(out,pose,here,UP.cross(side),UP,size);
            }
        }
    }

    private static void sparkle(VertexConsumer out, PoseStack.Pose pose, Vec3 c, Vec3 side, Vec3 up, double r) {
        Vec3 a=up.scale(1.65*r), b=side.scale(.48*r);
        vertex(out,pose,c.add(a),0x66ffc6ee);
        vertex(out,pose,c.add(b),0xfffff5fe);
        vertex(out,pose,c.subtract(a),0x66ffc6ee);
        vertex(out,pose,c.subtract(b),0xfffff5fe);
    }
    private static int mix(int a, int b, double t) {
        return ((int)((a>>16)*(1-t)+(b>>16)*t)<<16)
            | ((int)((a>>8&255)*(1-t)+(b>>8&255)*t)<<8)
            | (int)((a&255)*(1-t)+(b&255)*t);
    }
    private static void vertex(VertexConsumer out, PoseStack.Pose pose, Vec3 v, int c) {
        out.addVertex(pose,(float)v.x,(float)v.y,(float)v.z).setColor(c);
    }
}
