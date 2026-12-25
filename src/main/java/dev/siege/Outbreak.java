package dev.siege;

import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.*;
import net.minecraft.world.entity.*;
import net.minecraft.world.entity.monster.*;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.*;
import net.minecraft.world.level.Level;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.living.*;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.network.PacketDistributor;
import net.minecraftforge.registries.RegistryObject;

@Mod.EventBusSubscriber(modid="siege")
public class Outbreak {
    static final String AGE="siege_infection";
    static final int LIMIT=1200;
    static final RegistryObject<Item> CURE=Siege.ITEMS.register("antidote",Cure::new);
    static final RegistryObject<Item> RADAR=Siege.ITEMS.register("radar",()->new Item(
        new Item.Properties().stacksTo(1)));
    static final RegistryObject<Item> CROWN=Siege.ITEMS.register("plague_crown",King.Crown::new);
    static void register() {}

    static boolean zombie(Player p){
        return !p.isCreative() && !p.isSpectator() && Game.stats(p).getInt(AGE)>=LIMIT;
    }
    static void sync(ServerPlayer p,int age){
        Siege.NET.send(PacketDistributor.TRACKING_ENTITY_AND_SELF.with(()->p),new Siege.Infection(p.getId(),age));
    }
    @SubscribeEvent public static void bite(LivingDamageEvent e){
        if (!(e.getEntity() instanceof ServerPlayer p) || p.isCreative() || p.isSpectator() || e.getAmount()<=0
                || !(e.getSource().getDirectEntity() instanceof Zombie z) || z instanceof ZombifiedPiglin
                || Game.stats(p).getInt(AGE)>0 || p.getRandom().nextFloat()>=.2f) return;
        Game.stats(p).putInt(AGE,1);
        sync(p,1);
        p.displayClientMessage(Component.translatable("siege.infected"),false);
    }
    @SubscribeEvent public static void immunity(LivingChangeTargetEvent e){
        if (e.getEntity() instanceof Zombie z && !z.level().isClientSide && !(z instanceof King)
                && e.getNewTarget() instanceof Player p && zombie(p)) e.setCanceled(true);
    }
    @SubscribeEvent public static void forget(LivingEvent.LivingTickEvent e){
        if (e.getEntity() instanceof Zombie z && !z.level().isClientSide && !(z instanceof King)
                && z.getTarget() instanceof Player p && zombie(p)) {
            z.setTarget(null);
            z.getNavigation().stop();
        }
    }
    @SubscribeEvent public static void tick(TickEvent.PlayerTickEvent e){
        if (e.phase!=TickEvent.Phase.END || !(e.player instanceof ServerPlayer p) || p.tickCount%20!=0 || !p.isAlive()) return;
        int age=Game.stats(p).getInt(AGE);
        if (age==0) return;
        if (p.isCreative() || p.isSpectator()){sync(p,0);return;}
        if (age<LIMIT) {
            Game.stats(p).putInt(AGE,++age);
            if (age==LIMIT) p.displayClientMessage(Component.translatable("siege.turned"),false);
        }
        sync(p,age);
        if (age>=LIMIT){
            if (p.level().isDay() && p.level().canSeeSky(p.blockPosition()) && !p.isInWaterOrRain()
                    && p.getItemBySlot(EquipmentSlot.HEAD).isEmpty()) p.setSecondsOnFire(3);
        } else if (age>=LIMIT/2) p.causeFoodExhaustion(age>=LIMIT*3/4?.15f:.05f);
    }
    @SubscribeEvent public static void strength(LivingHurtEvent e){
        if (e.getSource().getDirectEntity() instanceof ServerPlayer p && zombie(p))
            e.setAmount(e.getAmount()*1.35f);
    }
    static class Cure extends Item {
        Cure(){super(new Properties().stacksTo(16));}
        @Override public UseAnim getUseAnimation(ItemStack s){return UseAnim.DRINK;}
        @Override public int getUseDuration(ItemStack s){return 32;}
        @Override public InteractionResultHolder<ItemStack> use(Level l,Player p,InteractionHand h){
            return ItemUtils.startUsingInstantly(l,p,h);
        }
        @Override public ItemStack finishUsingItem(ItemStack s,Level level,LivingEntity entity){
            if (entity instanceof ServerPlayer p && Game.stats(p).getInt(AGE)>0) {
                Game.stats(p).remove(AGE);
                sync(p,0);
                p.clearFire();
                if (!p.isCreative()) s.shrink(1);
                p.displayClientMessage(Component.translatable("siege.cured"),false);
            }
            return s;
        }
    }
}
