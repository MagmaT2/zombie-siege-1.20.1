package dev.siege;

import net.minecraft.client.Minecraft;
import net.minecraft.client.model.PlayerModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.geom.builders.*;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.util.Mth;
import java.util.*;

class Motion extends PlayerModel<AbstractClientPlayer> {
    private boolean turned;
    @Override public void renderToBuffer(com.mojang.blaze3d.vertex.PoseStack pose,
            com.mojang.blaze3d.vertex.VertexConsumer out,int light,int overlay,float r,float g,float b,float a){
        super.renderToBuffer(pose,out,light,overlay,turned?r*.39f:r,g,turned?b*.42f:b,a);
    }
    record Action(int start,int duration) {}
    static final Map<AbstractClientPlayer,Action> actions=new WeakHashMap<>();
    private boolean split;
    final ModelPart[] knees=new ModelPart[4];

    Motion(ModelPart root,boolean slim) {
        super(root,slim);
        // Keep both skin layers and sample the lower six pixels for each shin.
        knees[0]=leg(16,48,0);
        knees[1]=leg(0,16,0);
        knees[2]=leg(0,48,.25f);
        knees[3]=leg(0,32,.25f);
    }

    private static ModelPart leg(int u,int v,float extra) {
        var thigh=CubeListBuilder.create().texOffs(u,v).addBox(-2,0,-2,4,6,4,new CubeDeformation(extra));
        var shin=CubeListBuilder.create().texOffs(u,v+6).addBox(-2,0,-2,4,6,4,new CubeDeformation(extra));
        var child=new ModelPart(List.of(shin.getCubes().get(0).bake(64,64)),Map.of());
        child.y=6;
        return new ModelPart(List.of(thigh.getCubes().get(0).bake(64,64)),Map.of("shin",child));
    }

    @Override protected Iterable<ModelPart> bodyParts() {
        if (!split) return super.bodyParts();
        return List.of(body,leftArm,rightArm,leftSleeve,rightSleeve,jacket,knees[0],knees[1],knees[2],knees[3]);
    }

    private static float smooth(float t) {
        t=Mth.clamp(t,0,1);
        return t*t*(3-2*t);
    }

    @Override public void setupAnim(AbstractClientPlayer p,float walk,float speed,float age,float yaw,float pitch) {
        head.z=body.z=0;
        leftLeg.x=1.9f;
        rightLeg.x=-1.9f;
        super.setupAnim(p,walk,speed,age,yaw,pitch);
        turned=Radar.infection.getOrDefault(p,0)>=Outbreak.LIMIT;
        if (turned && !p.isUsingItem() && !p.isSwimming() && !p.isFallFlying()){
            leftArm.xRot=rightArm.xRot=-1.38f;
            leftSleeve.copyFrom(leftArm);
            rightSleeve.copyFrom(rightArm);
        }
        applyAmuletPose(p);
        OrbRenderer.arms(this,p);
    }

    private void applyAmuletPose(AbstractClientPlayer p) {
        split=false;
        Action action=actions.get(p);
        if (action==null || p.isPassenger() || p.isSwimming() || p.isFallFlying()) return;
        float elapsed=p.tickCount-action.start+Minecraft.getInstance().getFrameTime();
        boolean landing=action.duration<0;
        float duration=landing?50:action.duration;
        if (elapsed>=duration || elapsed<0) { actions.remove(p); return; }
        float t=smooth(elapsed/(landing?4:7))*smooth((duration-elapsed)/(landing?18:7));
        if (landing) {
            split=true;
            body.xRot=Mth.lerp(t,body.xRot,1.31f);
            head.xRot=Mth.lerp(t,head.xRot,.48f);
            head.y=body.y=Mth.lerp(t,body.y,14);
            head.z=body.z=-11.6f*t;
            leftArm.y=rightArm.y=Mth.lerp(t,leftArm.y,14.45f);
            leftArm.z=rightArm.z=-10*t;
            leftArm.xRot=Mth.lerp(t,leftArm.xRot,-.28f);
            rightArm.xRot=Mth.lerp(t,rightArm.xRot,-.28f);
            leftArm.zRot=Mth.lerp(t,leftArm.zRot,-.18f);
            rightArm.zRot=Mth.lerp(t,rightArm.zRot,.18f);
            leftLeg.y=rightLeg.y=Mth.lerp(t,leftLeg.y,17);
            leftLeg.xRot=Mth.lerp(t,leftLeg.xRot,-.16f);
            rightLeg.xRot=Mth.lerp(t,rightLeg.xRot,-1.31f);
        } else {
            head.xRot=Mth.lerp(t,head.xRot,-.785f);
            leftArm.xRot*=1-t;
            rightArm.xRot*=1-t;
            leftArm.zRot=Mth.lerp(t,leftArm.zRot,-.64f);
            rightArm.zRot=Mth.lerp(t,rightArm.zRot,.64f);
            leftLeg.xRot*=1-t;
            rightLeg.xRot*=1-t;
            leftLeg.x=Mth.lerp(t,leftLeg.x,2);
            rightLeg.x=-leftLeg.x;
        }
        hat.copyFrom(head);
        jacket.copyFrom(body);
        leftSleeve.copyFrom(leftArm);
        rightSleeve.copyFrom(rightArm);
        leftPants.copyFrom(leftLeg);
        rightPants.copyFrom(rightLeg);
        if (landing) {
            ModelPart[] original={leftLeg,rightLeg,leftPants,rightPants};
            for (int i=0;i<4;i++) {
                knees[i].copyFrom(original[i]);
                knees[i].visible=original[i].visible;
                knees[i].getChild("shin").xRot=t*(i%2==0?1.69f:1.75f);
            }
        }
    }
}
