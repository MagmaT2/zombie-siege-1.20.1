package dev.siege;

import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.*;
import net.minecraft.sounds.*;
import net.minecraft.world.*;
import net.minecraft.world.effect.*;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.*;
import net.minecraft.world.level.*;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.living.LivingFallEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.network.PacketDistributor;
import net.minecraftforge.registries.RegistryObject;
import java.util.*;

@Mod.EventBusSubscriber(modid="siege")
public class Amulets {
    private static final float IMPACT_HEIGHT=12f;
    static final RegistryObject<Item> IMPACT=Siege.ITEMS.register("impact_amulet",()->new Item(properties().durability(64)));
    static final List<RegistryObject<Item>> WINGS=List.of(wing(1),wing(2),wing(3));
    private static RegistryObject<Item> wing(int tier) {
        return Siege.ITEMS.register("flight_"+tier,()->new Flight(tier));
    }
    private static Item.Properties properties() {
        return new Item.Properties().stacksTo(1).fireResistant();
    }
    static void register() {} // Initialize both sets of items before the item registry fires.

    private static final Map<ServerPlayer,Integer> flights=new WeakHashMap<>();
    private static final Map<ServerPlayer,Landing> landings=new WeakHashMap<>();
    private record Landing(Vec3 origin,long start) {}

    static void pose(ServerPlayer p,int duration) {
        Siege.NET.send(PacketDistributor.TRACKING_ENTITY_AND_SELF.with(()->p),new Siege.Pose(p.getId(),duration));
    }

    static class Flight extends Item {
        final int tier;
        Flight(int tier) { super(properties().durability(32*tier)); this.tier=tier; }

        @Override public InteractionResultHolder<ItemStack> use(Level level,Player player,InteractionHand hand) {
            ItemStack item=player.getItemInHand(hand);
            if (player.isPassenger() || player.isFallFlying() || player.isSpectator())
                return InteractionResultHolder.fail(item);
            if (player instanceof ServerPlayer p && !flights.containsKey(p)) {
                int ticks=tier*100;
                flights.put(p,ticks);
                item.hurtAndBreak(1,p,owner->owner.broadcastBreakEvent(hand));
                landings.remove(p);
                for (var wing : WINGS) p.getCooldowns().addCooldown(wing.get(),ticks+400);
                pose(p,ticks);
                level.playSound(null,p.blockPosition(),SoundEvents.FIREWORK_ROCKET_LAUNCH,SoundSource.PLAYERS,1,.65f);
            }
            return InteractionResultHolder.sidedSuccess(item,level.isClientSide);
        }
    }

    private static ItemStack impact(ServerPlayer p) {
        var inv=p.getInventory();
        for (int i=0;i<inv.getContainerSize();i++) {
            ItemStack stack=inv.getItem(i);
            if (stack.is(IMPACT.get())) return stack;
        }
        return ItemStack.EMPTY;
    }

    @SubscribeEvent
    public static void fall(LivingFallEvent e) {
        if (!(e.getEntity() instanceof ServerPlayer p) || impact(p).isEmpty()) return;
        e.setCanceled(true);
        landing(p,e.getDistance());
    }

    @SubscribeEvent
    public static void creativeFall(net.minecraftforge.event.entity.player.PlayerFlyableFallEvent e) {
        if (e.getEntity() instanceof ServerPlayer p && !p.isSpectator()
                && !impact(p).isEmpty()) landing(p,e.getDistance());
    }

    private static void landing(ServerPlayer p,float distance) {
        if (distance<IMPACT_HEIGHT || p.getCooldowns().isOnCooldown(IMPACT.get()) || flights.containsKey(p)) return;
        ItemStack amulet=impact(p);
        if (amulet.isEmpty()) return;
        amulet.hurtAndBreak(1,p,owner->owner.playSound(SoundEvents.ITEM_BREAK,1,1));
        p.getCooldowns().addCooldown(IMPACT.get(),80);
        ServerLevel level=p.serverLevel();
        Vec3 pos=p.position();
        landings.put(p,new Landing(pos,level.getGameTime()));
        pose(p,-1);
        // Keep the wearer as the source so the blast excludes them from damage.
        level.explode(p,pos.x,pos.y+.2,pos.z,Math.min(4,1.8f+distance*.07f),net.minecraft.world.level.Level.ExplosionInteraction.TNT);
        level.sendParticles(ParticleTypes.EXPLOSION,pos.x,pos.y+.3,pos.z,3,.6,.1,.6,0);
    }

    @SubscribeEvent
    public static void tick(TickEvent.PlayerTickEvent e) {
        if (e.phase!=TickEvent.Phase.END || !(e.player instanceof ServerPlayer p)) return;
        ServerLevel l=p.serverLevel();
        Landing hit=landings.get(p);
        if (hit!=null) {
            long t=l.getGameTime()-hit.start;
            // Dropping into the crater should not interrupt the landing pose.
            if (t>=50 || p.position().subtract(hit.origin).horizontalDistanceSqr()>2 || !p.isAlive()) {
                landings.remove(p);
                pose(p,0);
            } else if (t<35 && t%2==0) {
                for (int i=0;i<10;i++) {
                    double a=2*Math.PI*i/10+t*.16;
                    double radius=1.35+t*.042;
                    l.sendParticles(ParticleTypes.LARGE_SMOKE,hit.origin.x+Math.cos(a)*radius,
                        hit.origin.y+.1,hit.origin.z+Math.sin(a)*radius,2,.15,.06,.15,.018);
                }
            }
        }
        Integer left=flights.get(p);
        if (left==null) return;
        if (left<=0 || p.isShiftKeyDown() || p.isPassenger() || p.isFallFlying() || !p.isAlive() || p.isSpectator()) {
            flights.remove(p);
            pose(p,0);
            if (p.isAlive() && impact(p).isEmpty())
                p.addEffect(new MobEffectInstance(MobEffects.SLOW_FALLING,120));
            return;
        }
        flights.put(p,left-1);
        if (left%10==0) p.addEffect(new MobEffectInstance(MobEffects.LEVITATION,12,0,true,false,false));
        p.fallDistance=0;
        Vec3 direction=p.getLookAngle();
        double rise=Math.max(-.48,Math.min(.78,direction.y+.18));
        if (rise>0 && p.mayBuild()) {
            double y=p.getBoundingBox().maxY+.05;
            for (BlockPos pos : BlockPos.betweenClosed(BlockPos.containing(p.getX()-.29,y,p.getZ()-.29),
                    BlockPos.containing(p.getX()+.29,y+rise,p.getZ()+.29))) {
                if (l.isOutsideBuildHeight(pos) || !l.mayInteract(p,pos)) continue;
                var state=l.getBlockState(pos);
                float hardness=state.getDestroySpeed(l,pos);
                if (!state.isAir() && !state.hasBlockEntity() && hardness>=0 && hardness<=5
                        && !state.getCollisionShape(l,pos).isEmpty()) p.gameMode.destroyBlock(pos.immutable());
            }
        }
        p.setDeltaMovement(direction.x*.7,rise,direction.z*.7);
        p.hurtMarked=true;
        if (left%2==0) l.sendParticles(ParticleTypes.END_ROD,p.getX(),p.getY(),p.getZ(),3,.2,.1,.2,.025);
        if (left%20==0) p.displayClientMessage(Component.literal("Полёт  "+left/20+" с   •   Shift — остановить"),true);
    }

    @SubscribeEvent
    public static void leave(PlayerEvent.PlayerLoggedOutEvent e) {
        landings.remove(e.getEntity());
        flights.remove(e.getEntity());
    }
}
