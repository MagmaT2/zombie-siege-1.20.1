package dev.siege;

import net.minecraft.client.Minecraft;

import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.world.entity.monster.*;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RenderGuiEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import java.util.*;

@Mod.EventBusSubscriber(modid="siege",value=Dist.CLIENT)
public class Radar {
    static final Map<AbstractClientPlayer,Integer> infection=new WeakHashMap<>();
    static void receive(Siege.Infection message){
        var level=Minecraft.getInstance().level;
        if (level!=null && level.getEntity(message.player()) instanceof AbstractClientPlayer p){
            if (message.age()==0) infection.remove(p);
            else infection.put(p,message.age());
        }
    }
    private static List<Zombie> detected=List.of();
    private static int lastTick=-1;

    @SubscribeEvent public static void hud(RenderGuiEvent.Post event){
        Minecraft mc=Minecraft.getInstance();
        var p=mc.player;
        if (p==null || mc.options.hideGui || p.isSpectator()) return;
        var pose=event.getGuiGraphics();
        int age=infection.getOrDefault(p,0);
        if (age>0) {
            int left=Math.max(0,Outbreak.LIMIT-age);
            String line=left==0?"Зомби • нужен антидот":String.format("Заражение %d%%  %d:%02d",100*age/Outbreak.LIMIT,left/60,left%60);
            int y=event.getWindow().getGuiScaledHeight()-64;
            pose.fill(4,y,mc.font.width(line)+12,y+14,0xb00b1214);
            pose.drawString(mc.font,line,8,y+3,left<300?0xff7357:0xbaed70);
        }
        if (!p.isHolding(Outbreak.RADAR.get())) {detected=List.of();lastTick=-1;return;}
        if (lastTick!=p.tickCount) {
            lastTick=p.tickCount;
            detected=p.level().getEntitiesOfClass(Zombie.class,p.getBoundingBox().inflate(48),
                z->z.isAlive() && !(z instanceof ZombifiedPiglin) && p.distanceToSqr(z)<=48*48);
        }
        int x=44,y=47;
        pose.fill(x-38,y-42,x+39,y+44,0xbd06171b);
        for(int i=-31;i<=31;i++){
            int h=(int)Math.round(Math.sqrt(31*31-i*i));
            pose.fill(x+i,y-h,x+i+1,y+h+1,0x5529675b);
            pose.fill(x+i,y-h,x+i+1,y-h+1,0xff51aa91);
            pose.fill(x+i,y+h,x+i+1,y+h+1,0xff51aa91);
        }
        pose.fill(x-30,y,x+31,y+1,0x8048bfac);
        pose.fill(x,y-30,x+1,y+31,0x8048bfac);
        pose.fill(x-2,y,x+3,y+2,0xffffffff);
        pose.fill(x-1,y-3,x+2,y,0xffffffff);
        double yaw=Math.toRadians(p.getYRot()),nearest=49;
        boolean king=false;
        for(Zombie z:detected) {
            double dx=z.getX()-p.getX(),dz=z.getZ()-p.getZ();
            int u=x-(int)Math.round((dx*Math.cos(yaw)+dz*Math.sin(yaw))*.625);
            int v=y-(int)Math.round((dz*Math.cos(yaw)-dx*Math.sin(yaw))*.625);
            boolean boss=z instanceof King;
            king|=boss;
            int r=boss?2:1;
            pose.fill(u-r,v-r,u+r+1,v+r+1,boss?0xffffca42:0xffff5252);
            nearest=Math.min(nearest,p.distanceTo(z));
        }
        pose.drawCenteredString(mc.font,king?"КОРОЛЬ":"▲ 48 м",x,y-41,king?0xffcd46:0x82fbe4);
        pose.drawCenteredString(mc.font,"×"+detected.size()+(nearest<=48?"  "+Math.round(nearest)+" м":""),x,y+34,0xffffff);
    }
}
