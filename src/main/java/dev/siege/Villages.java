package dev.siege;

import net.minecraft.core.*;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.*;
import net.minecraft.sounds.*;
import net.minecraft.world.Difficulty;
import net.minecraft.world.entity.*;
import net.minecraft.world.entity.ai.village.poi.*;
import net.minecraft.world.entity.item.PrimedTnt;
import net.minecraft.world.entity.monster.*;
import net.minecraft.world.entity.npc.Villager;
import net.minecraft.world.entity.projectile.Snowball;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.*;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.*;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.living.LivingEvent;
import net.minecraftforge.event.level.ExplosionEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import java.util.*;

@Mod.EventBusSubscriber(modid="siege")
public class Villages {
    private static final String DEFENCE="siege.defence";
    private static final String LAST="siege_last_wave";
    private static final Map<Villager,Long> reload=new WeakHashMap<>();

    @SubscribeEvent
    public static void patrol(TickEvent.LevelTickEvent event) {
        if (event.phase!=TickEvent.Phase.END || !(event.level instanceof ServerLevel l)
                || l.dimension()!=Level.OVERWORLD || l.getGameTime()%80!=0 || l.players().isEmpty()) return;
        Game g=Game.get(l);
        long day=l.getDayTime();
        long time=Math.floorMod(day,24000);
        boolean night=time>=13000 && time<22700 && l.getDifficulty()!=Difficulty.PEACEFUL
                && l.getGameRules().getBoolean(GameRules.RULE_DOMOBSPAWNING) && g.waveSize>0;
        long phase=Math.floorDiv(day,24000)*2+(time>=18000?2:1);
        for (ServerPlayer p : l.players()) {
            if (p.isSpectator() || !p.isAlive()) continue;
            var bell=l.getPoiManager().findClosest(holder->holder.is(PoiTypes.MEETING),
                pos->l.hasChunkAt(pos),p.blockPosition(),64,PoiManager.Occupancy.ANY);
            BlockPos center=bell.orElse(p.blockPosition());
            if (!night || Game.stats(p).getLong(LAST)==phase || !l.canSeeSky(p.blockPosition()) && bell.isEmpty()
                    && p.getY()<l.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES,p.getBlockX(),p.getBlockZ())-10) continue;
            for (ServerPlayer other : l.players()) {
                if (other.distanceToSqr(p)<96*96 || center.closerToCenterThan(other.position(),64))
                    Game.stats(other).putLong(LAST,phase);
            }
            int amount=0;
            for (int i=0;i<g.waveSize*5 && amount<g.waveSize;i++)
                if (spawn(l,center,p,bell.isPresent())) amount++;
            for (ServerPlayer other : l.players())
                if (other.distanceToSqr(p)<96*96)
                    other.displayClientMessage(Component.literal("Ночная волна • "+amount+" зомби"),false);
        }
    }

    private static boolean spawn(ServerLevel l,BlockPos center,ServerPlayer player,boolean village) {
        double angle=l.random.nextDouble()*2*Math.PI;
        int r=(village?32:22)+l.random.nextInt(8);
        BlockPos column=center.offset((int)(r*Math.cos(angle)),0,(int)(r*Math.sin(angle)));
        if (!l.hasChunkAt(column) || !l.getWorldBorder().isWithinBounds(column)) return false;
        BlockPos pos=l.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES,column);
        if (Math.abs(pos.getY()-center.getY())>12 || l.hasNearbyAlivePlayer(pos.getX(),pos.getY(),pos.getZ(),12)
                || !l.getBlockState(pos.below()).isFaceSturdy(l,pos.below(),Direction.UP)) return false;
        Zombie z=new Zombie(l);
        z.moveTo(pos.getX()+.5,pos.getY(),pos.getZ()+.5,0,0);
        if (!z.checkSpawnObstruction(l)) return false;
        z.finalizeSpawn(l,l.getCurrentDifficultyAt(pos),MobSpawnType.EVENT,null,null);
        if (!l.addFreshEntity(z)) return false;
        if (village) {
            var target=l.getNearestEntity(Villager.class,net.minecraft.world.entity.ai.targeting.TargetingConditions
                .forCombat().ignoreLineOfSight().ignoreInvisibilityTesting(),z,pos.getX(),pos.getY(),pos.getZ(),
                new AABB(center).inflate(20,10,20));
            if (target!=null) z.setTarget(target);
        }
        if (z.getTarget()==null && z.canAttack(player)) z.setTarget(player);
        if (z.getTarget()==null) z.getNavigation().moveTo(center.getX(),center.getY(),center.getZ(),1);
        return true;
    }

    @SubscribeEvent
    public static void defend(LivingEvent.LivingTickEvent event) {
        if (!(event.getEntity() instanceof Villager v) || !(v.level() instanceof ServerLevel l)
                || v.isBaby() || v.isNoAi() || (v.tickCount+v.getId())%20!=0
                || reload.getOrDefault(v,0L)>l.getGameTime()) return;
        Zombie target=l.getEntitiesOfClass(Zombie.class,v.getBoundingBox().inflate(18,6,18),
            z->z.isAlive() && !(z instanceof ZombifiedPiglin) && v.hasLineOfSight(z)).stream()
            .min(Comparator.comparingDouble(v::distanceToSqr)).orElse(null);
        if (target==null) return;
        if (v.isSleeping()) v.stopSleeping();
        v.getLookControl().setLookAt(target,90,90);
        boolean gas=v.distanceToSqr(target)<64 || l.random.nextBoolean();
        Vec3 start=v.getEyePosition();
        Vec3 delta=target.position().add(0,.35,0).subtract(start);
        if (gas) {
            Snowball ball=new Snowball(l,v);
            ball.setItem(new ItemStack(Siege.GAS.get()));
            ball.setDeltaMovement(delta.scale(1/13.1).add(0,.2,0));
            l.addFreshEntity(ball);
        } else {
            PrimedTnt t=new PrimedTnt(l,start.x,start.y-.45,start.z,v);
            t.addTag(DEFENCE);
            t.setFuse(26);
            t.setDeltaMovement(delta.scale(1/19.2).add(0,.55,0));
            l.addFreshEntity(t);
        }
        reload.put(v,l.getGameTime()+110+l.random.nextInt(50));
        l.playSound(null,v.blockPosition(),gas?SoundEvents.SNOWBALL_THROW:SoundEvents.TNT_PRIMED,
            SoundSource.NEUTRAL,.75f,1);
    }

    @SubscribeEvent
    public static void friendlyFire(ExplosionEvent.Detonate event) {
        Entity source=event.getExplosion().getExploder();
        if (source instanceof PrimedTnt && source.getTags().contains(DEFENCE)) {
            event.getAffectedBlocks().clear();
            event.getAffectedEntities().removeIf(e->!(e instanceof Zombie));
        }
    }
}
