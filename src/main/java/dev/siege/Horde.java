package dev.siege;

import net.minecraft.core.*;
import net.minecraft.server.level.*;
import net.minecraft.world.entity.*;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.monster.*;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.*;
import net.minecraft.world.level.*;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.gameevent.GameEvent;
import net.minecraft.world.phys.*;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.Difficulty;
import net.minecraftforge.event.*;
import net.minecraftforge.event.entity.living.*;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraft.network.chat.Component;
import java.util.*;

@Mod.EventBusSubscriber(modid="siege")
public class Horde {
    private static boolean eligible(Zombie z) { return !(z instanceof ZombifiedPiglin); }

    @SubscribeEvent
    public static void spawn(MobSpawnEvent.FinalizeSpawn e) {
        if (e.getSpawnType()!=MobSpawnType.NATURAL || e.getEntity().getType()!=EntityType.ZOMBIE
                || !(e.getLevel() instanceof ServerLevel l)) return;
        Game g = Game.get(l);
        if (!g.spawning || l.random.nextInt(4)>=g.difficulty) return;
        for (int i=0;i<g.difficulty;i++) place(l,e.getEntity().blockPosition(),5,true);
    }
    private static boolean place(ServerLevel l, BlockPos center, int radius, boolean natural) {
        double angle = l.random.nextDouble()*2*Math.PI;
        BlockPos base = center.offset((int)Math.round(Math.cos(angle)*radius),0,(int)Math.round(Math.sin(angle)*radius));
        if (!l.hasChunkAt(base) || !l.getWorldBorder().isWithinBounds(base)) return false;
        for (int dy=3;dy>=-4;dy--) {
            BlockPos pos = base.above(dy);
            if (!l.getBlockState(pos.below()).isFaceSturdy(l,pos.below(),Direction.UP)) continue;
            if (natural && (l.hasNearbyAlivePlayer(pos.getX(),pos.getY(),pos.getZ(),24)
                    || !Monster.checkMonsterSpawnRules(EntityType.ZOMBIE,l,MobSpawnType.NATURAL,pos,l.random))) continue;
            Zombie z = new Zombie(l);
            z.moveTo(pos.getX()+.5,pos.getY(),pos.getZ()+.5,0,0);
            if (!z.checkSpawnObstruction(l)) continue;
            z.finalizeSpawn(l,l.getCurrentDifficultyAt(pos),natural?MobSpawnType.EVENT:MobSpawnType.COMMAND,null,null);
            return l.addFreshEntity(z);
        }
        return false;
    }
    static void wave(ServerPlayer p) {
        ServerLevel l = p.serverLevel();
        int count=0;
        if (l.getDifficulty()!=Difficulty.PEACEFUL)
            for (int i=0;i<100 && count<20;i++)
                if (place(l,p.blockPosition(),7+l.random.nextInt(6),false)) count++;
        p.displayClientMessage(Component.literal("\u0417\u043e\u043c\u0431\u0438 \u0441\u043e\u0437\u0434\u0430\u043d\u043e "+count+" / 20"),false);
    }
    @SubscribeEvent
    public static void noise(VanillaGameEvent e) {
        if (!(e.getLevel() instanceof ServerLevel l)) return;
        GameEvent v = e.getVanillaEvent();
        Player p = e.getCause() instanceof Player player ? player : null;
        int range;
        if (v==GameEvent.EXPLODE) range=48;
        else if (p==null || p.isSpectator() || p.isCreative()) return;
        else if (v==GameEvent.STEP && !p.isCrouching() && p.tickCount%3==0) range=p.isSprinting()?24:10;
        else if (v==GameEvent.BLOCK_DESTROY || v==GameEvent.BLOCK_PLACE || v==GameEvent.PROJECTILE_SHOOT) range=28;
        else return;
        alert(l,BlockPos.containing(e.getEventPosition()),range,p);
    }
    static void alert(ServerLevel l, BlockPos pos, int radius, Player p) {
        for (Zombie z : l.getEntitiesOfClass(Zombie.class,new AABB(pos).inflate(radius),Horde::eligible)) {
            if (GasGrenade.blinded(z) || z.hasEffect(net.minecraft.world.effect.MobEffects.BLINDNESS)
                    || z.getTarget()!=null || !pos.closerToCenterThan(z.position(),radius)) continue;
            if (p!=null && z.canAttack(p)) z.setTarget(p);
            else z.getNavigation().moveTo(pos.getX(),pos.getY(),pos.getZ(),1.1);
        }
    }

    private static class Work {
        BlockPos block;
        int ticks;
    }
    private static final Map<Zombie,Work> work = new WeakHashMap<>();

    @SubscribeEvent
    public static void tick(LivingEvent.LivingTickEvent e) {
        if (!(e.getEntity() instanceof Zombie z) || !eligible(z) || !(z.level() instanceof ServerLevel l)
                || z.isNoAi() || (z.tickCount+z.getId())%5!=0) return;
        Game g = Game.get(l);
        Work w = work.computeIfAbsent(z,key -> new Work());
        boolean grief = net.minecraftforge.event.ForgeEventFactory.getMobGriefingEvent(l,z);
        if (!z.canPickUpLoot()) z.setCanPickUpLoot(true);
        if (grief && (z.tickCount+z.getId())%20==0) collect(l,z);
        LivingEntity target = z.getTarget();
        if (target==null || !target.isAlive()) { w.block=null; w.ticks=0; return; }
        Vec3 delta = target.position().subtract(z.position());
        Vec3 forward = new Vec3(delta.x,0,delta.z).normalize();
        if (z.getNavigation().isDone() && delta.lengthSqr()>3)
            z.getMoveControl().setWantedPosition(target.getX(),target.getY(),target.getZ(),1.1);
        if (delta.y>1 && delta.horizontalDistanceSqr()<25 && !z.isInWater()) {
            int support = l.getEntitiesOfClass(Zombie.class,z.getBoundingBox().inflate(1.2,1.8,1.2),
                a -> a!=z && eligible(a) && a.isAlive() && a.getY()<=z.getY()+.25 && a.getY()+2.1>z.getY()).size();
            if (support>=2) {
                z.setDeltaMovement(forward.scale(.16).add(0,.52,0));
                z.hasImpulse=true;
                z.fallDistance=0;
                return;
            }
        }
        if (!grief || !g.digging || z.getSensing().hasLineOfSight(target) && !z.horizontalCollision) {
            w.block=null; w.ticks=0; return;
        }
        BlockPos front = BlockPos.containing(z.position().add(forward.scale(.85)));
        for (BlockPos pos : new BlockPos[]{front.above(),front}) {
            if (!l.hasChunkAt(pos)) continue;
            var state = l.getBlockState(pos);
            float h = state.getDestroySpeed(l,pos);
            if (h<0 || h>5 || state.hasBlockEntity() || state.getCollisionShape(l,pos).isEmpty()
                    || state.is(net.minecraft.tags.BlockTags.WITHER_IMMUNE)) continue;
            if (!pos.equals(w.block)) { w.block=pos; w.ticks=0; }
            z.swing(InteractionHand.MAIN_HAND);
            int duration = state.getBlock() instanceof DoorBlock ? 50 : 40+(int)(h*45);
            w.ticks+=5*g.difficulty;
            if (w.ticks>=duration) {
                if (state.canEntityDestroy(l,pos,z) && net.minecraftforge.event.ForgeEventFactory.onEntityDestroyBlock(z,pos,state)) l.destroyBlock(pos,true,z);
                w.ticks=0;
            }
            return;
        }
        w.block=null; w.ticks=0;
    }

    // Include materials the vanilla pickup AI has already put in either hand.
    private static void collect(ServerLevel l,Zombie z) {
        List<ItemEntity> drops = l.getEntitiesOfClass(ItemEntity.class,z.getBoundingBox().inflate(1.2),
            d -> d.isAlive() && !d.hasPickUpDelay());
        List<ItemStack> materials = new ArrayList<>();
        materials.add(z.getMainHandItem());
        materials.add(z.getOffhandItem());
        for (ItemEntity d : drops) materials.add(d.getItem());

        if (z.getItemBySlot(EquipmentSlot.FEET).isEmpty() && count(materials,Items.LEATHER)>=4) {
            consume(materials,Items.LEATHER,4);
            z.setItemSlot(EquipmentSlot.FEET,new ItemStack(Items.LEATHER_BOOTS));
        }
        ItemStack hand = z.getMainHandItem();
        if ((hand.isEmpty() || hand.is(Items.STICK) || hand.is(Items.COBBLESTONE))
                && count(materials,Items.STICK)>=1 && count(materials,Items.COBBLESTONE)>=2) {
            consume(materials,Items.STICK,1);
            consume(materials,Items.COBBLESTONE,2);
            if (!hand.isEmpty()) z.spawnAtLocation(hand.copy());
            z.setItemSlot(EquipmentSlot.MAINHAND,new ItemStack(Items.STONE_SWORD));
        }
        for (ItemEntity drop : drops) {
            ItemStack s = drop.getItem();
            if (!s.isEmpty()) {
                EquipmentSlot slot = Mob.getEquipmentSlotForItem(s);
                if (slot==EquipmentSlot.MAINHAND && !(s.getItem() instanceof TieredItem)) slot=EquipmentSlot.OFFHAND;
                if (z.getItemBySlot(slot).isEmpty() && (slot.getType()!=EquipmentSlot.Type.ARMOR || s.canEquip(slot,z))) {
                    z.setItemSlot(slot,s.split(1));
                    z.setDropChance(slot,2);
                }
            }
            if (s.isEmpty()) drop.discard();
            else drop.setItem(s.copy());
        }
    }

    private static int count(List<ItemStack> stacks,Item item) {
        return stacks.stream().filter(s -> s.is(item)).mapToInt(ItemStack::getCount).sum();
    }

    private static void consume(List<ItemStack> stacks,Item item,int amount) {
        for (ItemStack s : stacks) {
            if (!s.is(item)) continue;
            int used = Math.min(amount,s.getCount());
            s.shrink(used);
            amount-=used;
            if (amount==0) break;
        }
    }
}
