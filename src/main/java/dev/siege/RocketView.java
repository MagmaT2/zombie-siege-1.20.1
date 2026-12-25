package dev.siege;

import com.mojang.blaze3d.vertex.*;
import com.mojang.blaze3d.systems.RenderSystem;
import net.minecraft.client.renderer.GameRenderer;
import com.mojang.math.Axis;
import net.minecraft.client.*;

import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.*;
import net.minecraft.client.renderer.block.model.ItemTransforms;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.*;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

@Mod.EventBusSubscriber(modid="siege",value=Dist.CLIENT)
public final class RocketView {
    private static GuidedRocket active;
    private static CameraType previous;
    private static int pending=-1,waiting;
    private static float yaw,pitch;
    static boolean flying(){return active!=null || pending!=-1;}

    static void signal(int id,boolean start){
        if (start) {pending=id;waiting=40;}
        else if (pending==id || active!=null && active.getId()==id) restore();
    }
    private static void restore(){
        Minecraft mc=Minecraft.getInstance();
        if (active!=null) {
            mc.options.setCameraType(previous);
            if (mc.player!=null){
                mc.setCameraEntity(mc.player);
                mc.player.setYRot(yaw);
                mc.player.yRotO=yaw;
                mc.player.setXRot(pitch);
                mc.player.xRotO=pitch;
            }
        }
        active=null;
        pending=-1;
    }
    @SubscribeEvent public static void tick(TickEvent.ClientTickEvent e){
        if (e.phase!=TickEvent.Phase.END || !flying()) return;
        Minecraft mc=Minecraft.getInstance();
        var p=mc.player;
        if (p==null || mc.level==null || !p.isAlive()){restore();return;}
        if (pending!=-1){
            if (!(mc.level.getEntity(pending) instanceof GuidedRocket r)){
                if (--waiting<=0) restore();
                return;
            }
            pending=-1;
            active=r;
            previous=mc.options.getCameraType();
            yaw=p.getYRot();
            pitch=p.getXRot();
            p.setXRot(-30);
            mc.setCameraEntity(r);
        }
        if (active.isRemoved() || active.level()!=mc.level || mc.getCameraEntity()!=active
                || !mc.level.hasChunkAt(active.blockPosition())) {
            Siege.NET.sendToServer(new Siege.Steer(active.getId(),0,0,true));
            restore();
            return;
        }
        mc.options.setCameraType(CameraType.FIRST_PERSON);
        boolean cancel=mc.options.keyShift.isDown() || mc.screen!=null || !mc.isWindowActive();
        Siege.NET.sendToServer(new Siege.Steer(active.getId(),p.getYRot(),p.getXRot(),cancel));
        if (cancel) restore();
    }
    @SubscribeEvent public static void angle(ViewportEvent.ComputeCameraAngles e){
        var p=Minecraft.getInstance().player;
        if (active==null || p==null || e.getCamera().getEntity()!=active) return;
        float noise=active.interference()*.01f;
        double time=active.tickCount+e.getPartialTick();
        e.setYaw(p.getYRot()+noise*.68f*(float)Math.sin(time*2.7));
        e.setPitch(p.getXRot()+noise*.38f*(float)Math.cos(time*1.9));
        e.setRoll(noise*.54f*(float)Math.sin(time*.7));
    }
    @SubscribeEvent public static void stopWalking(MovementInputUpdateEvent e){
        if (!flying()) return;
        var input=e.getInput();
        input.forwardImpulse=input.leftImpulse=0;
        input.up=input.down=input.left=input.right=input.jumping=input.shiftKeyDown=false;
    }
    @SubscribeEvent public static void blockUse(InputEvent.InteractionKeyMappingTriggered e){
        if (flying()){e.setSwingHand(false);e.setCanceled(true);}
    }
    @SubscribeEvent public static void hands(RenderHandEvent e){if (active!=null) e.setCanceled(true);}
    private static void stripe(BufferBuilder b,PoseStack pose,float x,float y,float width,float height,int color){
        var m=pose.last().pose();
        b.vertex(m,x,y,0).color(color).endVertex();
        b.vertex(m,x,y+height,0).color(color).endVertex();
        b.vertex(m,x+width,y+height,0).color(color).endVertex();
        b.vertex(m,x+width,y,0).color(color).endVertex();
    }

    private static void analog(RenderGuiEvent.Post e,int signal){
        int w=e.getWindow().getGuiScaledWidth(),h=e.getWindow().getGuiScaledHeight();
        var pose=e.getGuiGraphics().pose();
        int tick=active.tickCount;
        var rng=new java.util.Random(tick*3919L);
        RenderSystem.enableBlend();
        RenderSystem.defaultBlendFunc();
        RenderSystem.disableDepthTest();
        RenderSystem.setShader(GameRenderer::getPositionColorShader);
        RenderSystem.setShaderColor(1,1,1,1);
        var b=Tesselator.getInstance().getBuilder();
        b.begin(VertexFormat.Mode.QUADS,DefaultVertexFormat.POSITION_COLOR);
        stripe(b,pose,0,0,w,h,signal==100?0xed172727:0x21004239);
        for(int i=0;i<h;i+=3) stripe(b,pose,0,i,w,1,0x3100070e);
        float roll=(tick+e.getPartialTick())*2.2f%(h+36)-36;
        for(int i=0;i<20;i++) stripe(b,pose,0,roll+i,w,1,((20-i)<<24)|0x98ffe8);
        int count=w*h/200+signal*18;
        for(int i=0;i<count;i++){
            int alpha=rng.nextInt(35+signal);
            stripe(b,pose,rng.nextInt(w),rng.nextInt(h),1+rng.nextFloat()*(2+signal*.1f),.8f,
                (alpha<<24)|(rng.nextBoolean()?0xd5ffeb:0x021317));
        }
        for(int i=0;i<signal/5;i++){
            stripe(b,pose,0,rng.nextInt(h),w,1+rng.nextFloat()*2,
                rng.nextBoolean()?0x385bfaff:0x38d64553);
        }
        BufferUploader.drawWithShader(b.end());
        RenderSystem.enableDepthTest();
        RenderSystem.disableBlend();
    }
    @SubscribeEvent public static void hud(RenderGuiEvent.Post e){
        Minecraft mc=Minecraft.getInstance();
        if (active==null || mc.options.hideGui || mc.player==null) return;
        int x=e.getWindow().getGuiScaledWidth()/2,y=e.getWindow().getGuiScaledHeight()/2;
        var pose=e.getGuiGraphics();
        int noise=active.interference();
        analog(e,noise);
        int color=noise>60?0xffff8668:0xff70ffd0;
        pose.drawString(mc.font,"CAM 01   •   "+(100-noise)+"%",10,10,color);
        if (noise==100){
            pose.drawCenteredString(mc.font,net.minecraft.network.chat.Component.translatable("siege.signal.lost"),x,y,color);
            return;
        }
        for(int i:new int[]{-1,1}){
            pose.fill(x+10*i,y,x+19*i,y+1,color);
            pose.fill(x,y+10*i,x+1,y+19*i,color);
            pose.fill(x-90,y+i*44,x+90,y+i*44+1,0x8850c9b0);
        }
        pose.drawCenteredString(mc.font,"FE   •   Y "+active.getBlockY()+"   •   "+
            (int)active.distanceTo(mc.player)+" м",x,y-56,color);
        pose.drawCenteredString(mc.font,"Shift — отменить полёт",x,y+49,color);
    }

    static class Renderer extends EntityRenderer<GuidedRocket> {
        private final ItemStack model=new ItemStack(LaunchPad.ROUND.get());
        Renderer(EntityRendererProvider.Context c){super(c);}
        @Override public ResourceLocation getTextureLocation(GuidedRocket r){
            return net.minecraft.client.renderer.texture.TextureAtlas.LOCATION_BLOCKS;
        }
        @Override public void render(GuidedRocket r,float yaw,float partial,PoseStack pose,MultiBufferSource buffers,int light){
            if (active==r) return;
            pose.pushPose();
            pose.mulPose(Axis.YP.rotationDegrees(-yaw));
            pose.mulPose(Axis.XP.rotationDegrees(90+r.getXRot()));
            pose.translate(0,-.8,0);
            pose.scale(1.8f,1.8f,1.8f);
            Minecraft.getInstance().getItemRenderer().renderStatic(model,net.minecraft.world.item.ItemDisplayContext.FIXED,
                light,net.minecraft.client.renderer.texture.OverlayTexture.NO_OVERLAY,pose,buffers,r.level(),r.getId());
            pose.popPose();
        }
    }
}
