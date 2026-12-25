package dev.siege;

import com.mojang.blaze3d.vertex.*;
import net.minecraft.client.*;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.model.PlayerModel;
import net.minecraft.client.model.geom.*;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.renderer.GameRenderer;
import com.mojang.blaze3d.systems.RenderSystem;
import net.minecraft.client.renderer.entity.*;
import net.minecraft.client.renderer.entity.player.PlayerRenderer;
import net.minecraft.network.chat.Component;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.*;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.util.ObfuscationReflectionHelper;
import org.lwjgl.glfw.GLFW;
import java.util.*;

@Mod.EventBusSubscriber(modid="siege",value=Dist.CLIENT)
public class Client {
    static final KeyMapping ORB = new KeyMapping("key.siege.orb",GLFW.GLFW_KEY_G,"key.categories.siege");
    static boolean holding;
    static final KeyMapping MENU = new KeyMapping("key.siege.menu",GLFW.GLFW_KEY_K,"key.categories.siege");
    static final KeyMapping LASER = new KeyMapping("key.siege.laser",GLFW.GLFW_KEY_V,"key.categories.siege");
    static final Map<AbstractClientPlayer,Beam> beams = new WeakHashMap<>();
    static int cooldown;
    static class Beam {
        LaserBuzz sound;
        double length;
        int remaining;
    }
    @Mod.EventBusSubscriber(modid="siege",value=Dist.CLIENT,bus=Mod.EventBusSubscriber.Bus.MOD)
    public static class Setup {
        @SubscribeEvent
        public static void projectile(EntityRenderersEvent.RegisterRenderers e) {
            e.registerEntityRenderer(VioletOrb.TYPE.get(),OrbRenderer::new);
            e.registerEntityRenderer(GuidedRocket.TYPE.get(),RocketView.Renderer::new);
            e.registerEntityRenderer(King.TYPE.get(),ctx->new net.minecraft.client.renderer.entity.ZombieRenderer(ctx){
                @Override protected void scale(net.minecraft.world.entity.monster.Zombie z,PoseStack pose,float partial){
                    pose.scale(1.63f,1.63f,1.63f);
                }
            });
        }
        @SubscribeEvent
        public static void ores(RegisterColorHandlersEvent.Block event) {
            for (var entry:Heater.BLOCKS.getEntries())
                if (entry.getId().getPath().endsWith("lizirium_ore"))
                    event.register((state,level,pos,index)->0xe29cff,entry.get());
        }
        @SubscribeEvent
        public static void gear(RegisterColorHandlersEvent.Item event) {
            for (var entry:Siege.ITEMS.getEntries())
                if (entry.getId().getPath().contains("lizirium"))
                    event.register((stack,index)->0xd68aff,entry.get());
        }
        @SubscribeEvent
        public static void register(RegisterKeyMappingsEvent e) {
            e.register(MENU);
            e.register(LASER);
            e.register(ORB);
        }
        @SubscribeEvent
        public static void models(EntityRenderersEvent.AddLayers e) {
            for (String skin : e.getSkins()) {
                PlayerRenderer r = e.getSkin(skin);
                if (r==null || r.getModel().getClass()!=PlayerModel.class) continue;
                boolean slim = skin.equals("slim");
                ModelPart root = e.getEntityModels().bakeLayer(slim?ModelLayers.PLAYER_SLIM:ModelLayers.PLAYER);
                ObfuscationReflectionHelper.setPrivateValue(LivingEntityRenderer.class,r,new Motion(root,slim),"f_115290_");
            }
        }
    }

    static int aura,auraDuration;
    static void pose(Siege.Pose m) {
        var level=Minecraft.getInstance().level;
        if (level!=null && level.getEntity(m.player()) instanceof AbstractClientPlayer p) {
            if (m.ticks()==0) Motion.actions.remove(p);
            else Motion.actions.put(p,new Motion.Action(p.tickCount,m.ticks()));
        }
    }

    @SubscribeEvent
    public static void aura(RenderGuiEvent.Post event) {
        Minecraft mc=Minecraft.getInstance();
        if (aura<=0 || mc.player==null || mc.options.hideGui) return;
        int width=event.getWindow().getGuiScaledWidth(), height=event.getWindow().getGuiScaledHeight();
        int radius=Math.max(1,height/7);
        float pulse=(float)Math.sin((mc.player.tickCount+event.getPartialTick())*.105);
        float strength=Math.min(1,aura/35f)*(49+10*pulse+Math.max(0,aura-auraDuration+60));
        for (int i=0;i<radius;i++) {
            float edge=1-(float)i/radius;
            int alpha=(int)(strength*edge*edge);
            if (alpha<4) break;
            int color=(alpha<<24)|(auraDuration==4800?0xff2619:0x199bff);
            var stack=event.getGuiGraphics();
            stack.fill(i,i,width-i,i+1,color);
            stack.fill(i,height-i-1,width-i,height-i,color);
            stack.fill(i,i+1,i+1,height-i-1,color);
            stack.fill(width-i-1,i+1,width-i,height-i-1,color);
        }
    }

    static void send(int action) { Siege.NET.sendToServer(new Siege.Action(action)); }
    static void receive(Siege.Update m) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level==null) return;
        if (m.id()==-5 || m.id()==-6) RocketView.signal(m.value(),m.id()==-5);
        else if (m.id()==-3 || m.id()==-4) {
            if (mc.level.getEntity(m.value()) instanceof AbstractClientPlayer player)
                OrbRenderer.signal(player,m.id()==-3);
        }
        else if (m.id()==-2) aura=auraDuration=m.value();
        else if (m.id()==-1) {
            if (mc.screen==null || mc.screen instanceof OptionsScreen) mc.setScreen(new OptionsScreen(m.value()));
        } else if (mc.level.getEntity(m.id()) instanceof AbstractClientPlayer p) {
            Beam b=beams.computeIfAbsent(p,key -> new Beam());
            b.length=m.value()*.01;
            b.remaining=6;
            if (b.sound==null || b.sound.isStopped()) {
                b.sound=new LaserBuzz(p,b);
                mc.getSoundManager().play(b.sound);
            }
        }
    }
    @SubscribeEvent
    public static void tick(TickEvent.ClientTickEvent e) {
        if (e.phase!=TickEvent.Phase.END) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.player==null) {
            beams.clear(); aura=0; Motion.actions.clear(); holding=false;
            OrbRenderer.charging.clear(); OrbRenderer.released.clear();
            return;
        }
        boolean available=!RocketView.flying() && mc.screen==null && mc.isWindowActive() && mc.player.isAlive() && !mc.player.isSpectator();
        boolean tap=false;
        while (ORB.consumeClick()) tap=true;
        if (available && !holding && (tap || ORB.isDown())) {send(8); holding=true;}
        if (holding && (!available || !ORB.isDown())) {send(available?9:10); holding=false;}
        OrbRenderer.charging.keySet().removeIf(p->p.isRemoved() || p.level()!=mc.level || !p.isAlive());
        if (mc.isPaused()) return;
        if (aura>0) {
            aura--;
            if (aura<auraDuration-10 && !mc.player.hasEffect(net.minecraft.world.effect.MobEffects.JUMP)) aura=0;
        }
        beams.values().removeIf(b -> --b.remaining<=0);
        if (cooldown>0) cooldown--;
        if (mc.screen!=null || RocketView.flying()) return;
        if (MENU.consumeClick()) send(1);
        boolean pressed=false;
        while (LASER.consumeClick()) pressed=true;
        if ((pressed || LASER.isDown()) && cooldown==0) { send(0); cooldown=4; }
    }

    @SubscribeEvent
    public static void render(RenderLevelStageEvent e) {
        if (e.getStage()!=RenderLevelStageEvent.Stage.AFTER_PARTICLES || beams.isEmpty() && OrbRenderer.charging.isEmpty()) return;
        Minecraft mc=Minecraft.getInstance();
        PoseStack pose=e.getPoseStack();
        RenderSystem.enableBlend();
        RenderSystem.defaultBlendFunc();
        RenderSystem.enableDepthTest();
        RenderSystem.depthMask(false);
        RenderSystem.disableCull();
        RenderSystem.setShader(GameRenderer::getPositionColorShader);
        RenderSystem.setShaderColor(1,1,1,1);
        BufferBuilder out=Tesselator.getInstance().getBuilder();
        out.begin(VertexFormat.Mode.QUADS,DefaultVertexFormat.POSITION_COLOR);
        OrbRenderer.held(pose,out,e.getCamera(),e.getPartialTick());
        beams.forEach((p,b) -> {
            if (b.remaining<=0 || p.level()!=mc.level || p.isRemoved() || b.length<.23) return;
            float partial=e.getPartialTick();
            Vec3 dir=p.getViewVector(partial);
            Vec3 eye=p.getEyePosition(partial).subtract(e.getCamera().getPosition());
            Vec3 up=p.getUpVector(partial);
            Vec3 side=dir.cross(up).normalize();
            for (int sign : new int[]{-1,1}) {
                Vec3 from=eye.add(side.scale(.115*sign)).add(dir.scale(.22));
                Vec3 to=eye.add(dir.scale(b.length));
                tube(out,pose,from,to,side,up,.066,15,12);
                tube(out,pose,from,to,side,up,.035,22,82);
                tube(out,pose,from,to,side,up,.014,205,245);
            }
        });
        BufferUploader.drawWithShader(out.end());
        RenderSystem.enableCull();
        RenderSystem.depthMask(true);
        RenderSystem.disableBlend();
    }

    private static void tube(VertexConsumer out,PoseStack pose,Vec3 from,Vec3 to,Vec3 side,Vec3 up,
                             double radius,int green,int alpha) {
        Vec3 a=side.scale(radius);
        for (int i=1;i<=8;i++) {
            double angle=i*Math.PI/4;
            Vec3 b=side.scale(radius*Math.cos(angle)).add(up.scale(radius*Math.sin(angle)));
            for (Vec3 v : new Vec3[]{from.add(a),to.add(a),to.add(b),from.add(b)})
                out.vertex(pose.last().pose(),(float)v.x,(float)v.y,(float)v.z).color(255,green,green,alpha).endVertex();
            a=b;
        }
    }

    static class OptionsScreen extends Screen {
        final int flags;
        OptionsScreen(int flags) { super(Component.literal("Zombie Siege")); this.flags=flags; }
        String toggle(int mask) { return (flags&mask)!=0?"Вкл":"Выкл"; }
        void row(int i,String label) {
            Button button=addRenderableWidget(Button.builder(
                Component.literal(label),b -> {
                    if (i<4) send(i+2);
                    if (i==4) send(7);
                    if (i==5) send(6);
                    if (i==6) send(11);
                    if (i==5 || i==7) onClose();
                }).bounds(width/2-116,height/2-68+i*22,232,20).build());
            button.active=i==6 ? (flags&64)!=0
                : i==7 || ((flags&32)!=0 && (i!=5 || minecraft.player.isCreative()));
        }
        protected void init() {
            row(0,"Сложность зомби — "+new String[]{"","Низкая","Средняя","Высокая"}[flags&3]);
            row(1,"Разрушение зомби — "+toggle(4));
            row(2,"Разрушение лазером — "+toggle(8));
            row(3,"Дополнительный спавн — "+toggle(16));
            int wave=(flags>>16)&255;
            row(4,"Зомби в ночной волне — "+(wave==0?"Выкл":wave));
            row(5,minecraft.player.isCreative()?"Вызвать толпу (до 20)":"Тестовая толпа — только креатив");
            int rank=flags>>>24;
            row(6,rank>=50?"Шар 50/50 • Максимум":"Шар "+rank+"/50 • Улучшить за "+VioletOrb.cost(rank)+" ур.");
            row(7,"Готово");
        }
        public boolean isPauseScreen() { return false; }
        public void render(net.minecraft.client.gui.GuiGraphics pose,int x,int y,float partial) {
            renderBackground(pose);
            pose.drawCenteredString(font,title,width/2,height/2-101,0xffcf72);
            pose.drawCenteredString(font,"Лазер "+((flags>>8)&255)+"/100   •   Опыт "+minecraft.player.experienceLevel+" ур.",width/2,height/2-85,0xffffff);
            super.render(pose,x,y,partial);
        }
    }
}
