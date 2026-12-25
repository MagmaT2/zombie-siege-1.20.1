package dev.siege;

import com.mojang.blaze3d.vertex.*;
import net.minecraft.client.*;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.renderer.*;
import net.minecraft.client.renderer.entity.*;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import java.util.*;

final class OrbRenderer extends EntityRenderer<VioletOrb> {
    static final Map<AbstractClientPlayer,Integer> charging=new WeakHashMap<>();
    static final Map<AbstractClientPlayer,Integer> released=new WeakHashMap<>();
    OrbRenderer(EntityRendererProvider.Context context){super(context);}
    @Override public ResourceLocation getTextureLocation(VioletOrb orb){return net.minecraft.client.renderer.texture.TextureAtlas.LOCATION_BLOCKS;}
    @Override public void render(VioletOrb orb,float yaw,float partial,PoseStack pose,MultiBufferSource buffers,int light){
        pose.pushPose();
        pose.mulPose(entityRenderDispatcher.cameraOrientation());
        fire(pose,buffers.getBuffer(RenderType.lightning()),orb.size(),orb.tickCount+partial);
        pose.popPose();
    }

    static void signal(AbstractClientPlayer p,boolean start){
        if (start) {
            charging.put(p,p.tickCount);
            released.remove(p);
        } else if (charging.remove(p)!=null) released.put(p,p.tickCount);
    }
    static float progress(AbstractClientPlayer p,float partial){
        return Mth.clamp((p.tickCount+partial-charging.getOrDefault(p,p.tickCount))/VioletOrb.FULL,0,1);
    }
    static void arms(Motion m,AbstractClientPlayer p){
        float partial=Minecraft.getInstance().getFrameTime();
        float t;
        if (charging.containsKey(p)) t=(p.tickCount+partial-charging.get(p))/8;
        else if (released.containsKey(p)) {
            t=1-(p.tickCount+partial-released.get(p))/6;
            if (t<=0) { released.remove(p);return; }
        } else return;
        t=Mth.clamp(t,0,1);
        t=t*t*(3-2*t);
        float gap=.29f+.12f*progress(p,partial);
        for (int sign : new int[]{-1,1}){
            ModelPartArm.pose(sign==1?m.leftArm:m.rightArm,sign,t,gap);
        }
        m.leftSleeve.copyFrom(m.leftArm);
        m.rightSleeve.copyFrom(m.rightArm);
    }
    private static class ModelPartArm {
        static void pose(net.minecraft.client.model.geom.ModelPart arm,int sign,float t,float gap){
            arm.x=Mth.lerp(t,arm.x,sign*5);
            arm.z*=1-t;
            arm.xRot=Mth.lerp(t,arm.xRot,-1.47f);
            arm.yRot=Mth.lerp(t,arm.yRot,sign*(.375f-gap)/.56f);
            arm.zRot*=1-t;
        }
    }

    static void held(PoseStack pose,VertexConsumer out,Camera cam,float partial) {
        Minecraft mc=Minecraft.getInstance();
        charging.forEach((p,start)->{
            if (p.level()!=mc.level || !p.isAlive() || p.isRemoved()) return;
            Vec3 center;
            if (cam.getEntity()==p && !cam.isDetached()) {
                center=p.getEyePosition(partial).add(p.getViewVector(partial).scale(.94))
                    .subtract(p.getUpVector(partial).scale(.33));
            } else {
                float yaw=Mth.rotLerp(partial,p.yBodyRotO,p.yBodyRot);
                center=p.getPosition(partial).add(0,p.isCrouching()?1.02:1.32,0)
                    .add(Vec3.directionFromRotation(0,yaw).scale(.55));
            }
            Vec3 offset=center.subtract(cam.getPosition());
            pose.pushPose();
            pose.translate(offset.x,offset.y,offset.z);
            pose.mulPose(cam.rotation());
            fire(pose,out,progress(p,partial),p.tickCount+partial-start);
            pose.popPose();
        });
    }

    // Concentric rings give the core a bright centre and a transparent rim.
    private static void fire(PoseStack pose,VertexConsumer out,float fraction,float age){
        float r=OrbBalance.radius(fraction)*(1+.026f*Mth.sin(age*.65f));
        pose.pushPose();
        pose.scale(r,r,r);
        for(int i=0;i<32;i++){
            float a=i*Mth.TWO_PI/32,b=(i+1)*Mth.TWO_PI/32;
            float x=Mth.cos(a),y=Mth.sin(a),u=Mth.cos(b),v=Mth.sin(b);
            float flicker=.45f+.32f*Mth.sin(age*.42f+i*7)+.23f*Mth.cos(age*.73f-i*3);
            point(out,pose,x*.7f,y*.7f,0xcca31aff);
            point(out,pose,x*1.1f+.13f*Mth.sin(age*.4f+i),y+flicker*.9f,0x00b92aff);
            point(out,pose,u*1.08f,v+flicker*.47f,0x388326ff);
            point(out,pose,u*.7f,v*.7f,0xcca31aff);
            ring(out,pose,x,y,u,v,1,1.48f,0x91871aff,0x00670cff);
            ring(out,pose,x,y,u,v,.57f,1,0xffd463ff,0xd66b0acc);
            ring(out,pose,x,y,u,v,0,.57f,0xffffedff,0xffd463ff);
        }
        pose.popPose();
    }
    private static void ring(VertexConsumer out,PoseStack pose,float x,float y,float u,float v,
                             float inner,float outer,int c0,int c1){
        point(out,pose,x*inner,y*inner,c0);
        point(out,pose,x*outer,y*outer,c1);
        point(out,pose,u*outer,v*outer,c1);
        point(out,pose,u*inner,v*inner,c0);
    }
    private static void point(VertexConsumer out,PoseStack pose,float x,float y,int color){
        out.vertex(pose.last().pose(),x,y,0).color(color).endVertex();
    }
}
