package dev.siege;

import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.*;
import net.minecraft.world.*;
import net.minecraft.world.effect.*;
import net.minecraft.world.entity.AreaEffectCloud;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.entity.ai.memory.MemoryModuleType;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.monster.Creeper;
import java.util.Map;
import java.util.WeakHashMap;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.Snowball;
import net.minecraft.world.item.*;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.entity.ProjectileImpactEvent;
import net.minecraftforge.event.entity.living.*;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

@Mod.EventBusSubscriber(modid="siege")
public class GasGrenade extends Item {
    private static final String CLOUD = "siege.gas";

    GasGrenade() { super(new Properties().stacksTo(16)); }

    @Override public InteractionResultHolder<ItemStack> use(Level level,Player player,InteractionHand hand) {
        ItemStack stack = player.getItemInHand(hand);
        if (!level.isClientSide) {
            Snowball projectile = new Snowball(level,player);
            projectile.setItem(stack);
            projectile.shootFromRotation(player,player.getXRot(),player.getYRot(),0,1.25f,.6f);
            level.addFreshEntity(projectile);
            level.playSound(null,player.blockPosition(),SoundEvents.SNOWBALL_THROW,SoundSource.PLAYERS,.8f,.7f);
            player.getCooldowns().addCooldown(this,30);
            if (!player.isCreative()) stack.shrink(1);
        }
        return InteractionResultHolder.sidedSuccess(stack,level.isClientSide);
    }

    @SubscribeEvent
    public static void burst(ProjectileImpactEvent event) {
        if (!(event.getProjectile() instanceof Snowball ball) || !ball.getItem().is(Siege.GAS.get())
                || !(ball.level() instanceof ServerLevel level)) return;
        event.setCanceled(true);
        Vec3 pos = event.getRayTraceResult().getLocation().subtract(ball.getDeltaMovement().normalize().scale(.08));
        ball.discard();
        AreaEffectCloud cloud = new AreaEffectCloud(level,pos.x,pos.y,pos.z);
        cloud.addTag(CLOUD);
        cloud.setWaitTime(0);
        cloud.setRadius(5);
        cloud.setDuration(200);
        cloud.setParticle(ParticleTypes.LARGE_SMOKE);
        level.addFreshEntity(cloud);
        level.sendParticles(ParticleTypes.CLOUD,pos.x,pos.y+.4,pos.z,45,.8,.35,.8,.12);
        level.playSound(null,cloud.blockPosition(),SoundEvents.FIRE_EXTINGUISH,SoundSource.PLAYERS,1.2f,.65f);
    }

    // Some monsters reject potion effects, so track their time in the gas separately.
    private static final Map<Mob,Long> blindedUntil=new WeakHashMap<>();

    static boolean blinded(Mob mob) {
        return blindedUntil.getOrDefault(mob,Long.MIN_VALUE)>mob.level().getGameTime();
    }

    @SubscribeEvent
    public static void loseSight(LivingEvent.LivingTickEvent event) {
        if (!(event.getEntity() instanceof Mob mob) || mob.level().isClientSide
                || (!(mob instanceof Enemy) && mob.getType().getCategory()!=MobCategory.MONSTER)) return;
        if ((mob.tickCount+mob.getId())%5==0) {
            for (AreaEffectCloud c : mob.level().getEntitiesOfClass(AreaEffectCloud.class,
                    mob.getBoundingBox().inflate(.2,5,.2),cloud -> cloud.getTags().contains(CLOUD))) {
                if (mob.distanceToSqr(c)>c.getRadius()*c.getRadius()) continue;
                blindedUntil.put(mob,mob.level().getGameTime()+45);
                mob.addEffect(new MobEffectInstance(MobEffects.BLINDNESS,45));
                mob.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN,45,2));
                break;
            }
        }
        if (blinded(mob)) {
            if (mob.getTarget()!=null) mob.setTarget(null);
            mob.getBrain().eraseMemory(MemoryModuleType.ATTACK_TARGET);
            mob.getNavigation().stop();
            if (mob instanceof Creeper creeper && !creeper.isIgnited()) creeper.setSwellDir(-1);
        }
    }

    @SubscribeEvent
    public static void blockTarget(LivingChangeTargetEvent event) {
        if (event.getNewTarget()!=null && event.getEntity() instanceof Mob mob
                && !mob.level().isClientSide && blinded(mob)) event.setCanceled(true);
    }
}
