package dev.siege;

import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.*;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.*;
import net.minecraft.world.level.Explosion;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraftforge.common.Tags;
import net.minecraft.world.phys.*;
import net.minecraftforge.event.*;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import java.util.*;

@Mod.EventBusSubscriber(modid="siege")
public final class Shockwave {
    static final int RADIUS=88;
    private static final int DEPTH=40;
    private static final int BATCH=96;
    private static final int PRESSURE=128, FRONT_BATCH=640;
    private static final Map<ServerLevel,Deque<Shockwave>> waves=new IdentityHashMap<>();
    private static final List<BlockPos> columns=columns();
    private final Vec3 center;
    private final Explosion blast;
    private int cursor;
    private int front;
    private final Set<UUID> hit=new HashSet<>();

    // Visit each column once, from the impact outwards. Bound the work per level tick.
    private static List<BlockPos> columns(){
        List<BlockPos> result=new ArrayList<>();
        for(int x=-PRESSURE;x<=PRESSURE;x++) for(int z=-PRESSURE;z<=PRESSURE;z++)
            if (x*x+z*z<PRESSURE*PRESSURE) result.add(new BlockPos(x,0,z));
        result.sort(Comparator.comparingDouble(v->v.distSqr(BlockPos.ZERO)));
        return result;
    }

    private Shockwave(ServerLevel l,GuidedRocket source,Vec3 pos){
        center=pos;
        blast=new Explosion(l,source,pos.x,pos.y,pos.z,RADIUS,false,Explosion.BlockInteraction.DESTROY);
    }
    static void start(ServerLevel l,GuidedRocket source,Vec3 pos){
        Shockwave wave=new Shockwave(l,source,pos);
        if (ForgeEventFactory.onExplosionStart(l,wave.blast)) return;
        waves.computeIfAbsent(l,key->new ArrayDeque<>()).add(wave);
        l.playSound(null,BlockPos.containing(pos),SoundEvents.GENERIC_EXPLODE,SoundSource.BLOCKS,18,.5f);
        l.playSound(null,BlockPos.containing(pos),SoundEvents.WARDEN_SONIC_BOOM,SoundSource.BLOCKS,16,.51f);
        l.playSound(null,BlockPos.containing(pos),SoundEvents.LIGHTNING_BOLT_THUNDER,SoundSource.BLOCKS,22,.58f);
        l.sendParticles(ParticleTypes.FLASH,pos.x,pos.y+2,pos.z,2,1,1,1,0);
        l.sendParticles(ParticleTypes.EXPLOSION_EMITTER,pos.x,pos.y+2,pos.z,12,5,4,5,0);
        for(int y=1;y<=35;y+=3){
            int spread=y<27?4:14;
            l.sendParticles(ParticleTypes.CAMPFIRE_SIGNAL_SMOKE,pos.x,pos.y+y,pos.z,35,spread,2,spread,.08);
            l.sendParticles(ParticleTypes.LAVA,pos.x,pos.y+y,pos.z,12,spread,2,spread,.08);
        }
    }

    private static boolean fragile(BlockState s){
        return s.is(Tags.Blocks.GLASS) || s.is(Tags.Blocks.GLASS_PANES) || s.getBlock() instanceof TorchBlock
            || s.getBlock() instanceof LanternBlock || s.getBlock() instanceof FlowerPotBlock
            || s.is(net.minecraft.tags.BlockTags.LEAVES);
    }

    // The pressure front outruns the crater and only breaks fragile materials.
    private void pressure(ServerLevel l,List<BlockPos> blocks,List<Entity> targets){
        if (front>=columns.size()) return;
        if (front==FRONT_BATCH*4)
            l.playSound(null,BlockPos.containing(center),SoundEvents.GENERIC_EXPLODE,SoundSource.BLOCKS,14,.63f);
        BlockPos origin=BlockPos.containing(center);
        double inner=front==0?0:Math.sqrt(columns.get(front-1).distSqr(BlockPos.ZERO));
        int end=Math.min(front+FRONT_BATCH,columns.size());
        double outer=end==columns.size()?PRESSURE:Math.sqrt(columns.get(end-1).distSqr(BlockPos.ZERO));
        for(;front<end;front++){
            BlockPos delta=columns.get(front);
            BlockPos column=origin.offset(delta);
            if (!l.hasChunkAt(column) || !l.getWorldBorder().isWithinBounds(column)) continue;
            int height=l.getHeight(Heightmap.Types.WORLD_SURFACE,column.getX(),column.getZ());
            int half=(int)Math.sqrt(PRESSURE*PRESSURE-delta.distSqr(BlockPos.ZERO));
            int top=Math.min(height-1,origin.getY()+half);
            int bottom=Math.max(l.getMinBuildHeight(),origin.getY()-half);
            // Keep the search close to the surface, even for an airborne detonation.
            bottom=Math.max(bottom,Math.min(origin.getY(),height)-32);
            BlockPos.MutableBlockPos pos=column.mutable();
            for(int y=top;y>=bottom;y--){
                pos.setY(y);
                var s=l.getBlockState(pos);
                if (!s.isAir() && fragile(s) && s.getDestroySpeed(l,pos)>=0 &&
                        s.getExplosionResistance(l,pos,blast)<100) blocks.add(pos.immutable());
            }
            if (front%32==0 && height>=bottom && height<=top+1)
                l.sendParticles(ParticleTypes.CLOUD,column.getX()+.5,height+.5,column.getZ()+.5,6,.45,.22,.45,.12);
        }
        targets.addAll(l.getEntities((Entity)null,new AABB(center,center).inflate(outer+1),
            e->e instanceof LivingEntity && !e.isSpectator() && !e.ignoreExplosion()
                && e.distanceToSqr(center)<=outer*outer && e.distanceToSqr(center)>=inner*inner
                && hit.add(e.getUUID())));
    }

    private boolean step(ServerLevel l){
        List<BlockPos> blocks=blast.getToBlow();
        blocks.clear();
        BlockPos origin=BlockPos.containing(center);
        List<Entity> targets=new ArrayList<>();
        pressure(l,blocks,targets);
        int end=Math.min(cursor+BATCH,columns.size());
        for(;cursor<end;cursor++){
            BlockPos delta=columns.get(cursor);
            if (delta.distSqr(BlockPos.ZERO)>=RADIUS*RADIUS) break;
            BlockPos column=origin.offset(delta);
            if (!l.hasChunkAt(column) || !l.getWorldBorder().isWithinBounds(column)) continue;
            double profile=1-delta.distSqr(BlockPos.ZERO)/(RADIUS*RADIUS);
            int bottom=column.getY()-(int)Math.round(DEPTH*profile*profile);
            int top=column.getY()+(int)(44*Math.sqrt(profile));
            BlockPos.MutableBlockPos pos=column.mutable();
            for(int y=top;y>=bottom;y--){
                pos.setY(y);
                if (l.isOutsideBuildHeight(pos)) continue;
                var state=l.getBlockState(pos);
                if (!state.isAir() && state.getDestroySpeed(l,pos)>=0 &&
                    state.getExplosionResistance(l,pos,blast)<100 && state.getFluidState().isEmpty())
                    blocks.add(pos.immutable());
            }
            if (cursor%48==0) l.sendParticles(ParticleTypes.EXPLOSION,column.getX()+.5,
                column.getY()+2,column.getZ()+.5,2,1,1,1,0);
        }
        ForgeEventFactory.onExplosionDetonate(l,blast,targets,PRESSURE*2);
        for (Entity target:targets){
            Vec3 dir=target.position().subtract(center);
            double intensity=Math.max(0,1-dir.length()/PRESSURE);
            target.hurt(l.damageSources().explosion(blast),(float)(100*intensity*intensity));
            if (target instanceof net.minecraft.world.entity.player.Player p && p.isCreative()) continue;
            Vec3 push=dir.normalize().scale(3*intensity);
            target.push(push.x,intensity,push.z);
            target.hurtMarked=true;
        }
        boolean shattered=false;
        for (BlockPos pos:blocks) {
            var state=l.getBlockState(pos);
            if (!shattered && (state.is(Tags.Blocks.GLASS) || state.is(Tags.Blocks.GLASS_PANES))){
                shattered=true;
                l.playSound(null,pos,SoundEvents.GLASS_BREAK,SoundSource.BLOCKS,3,.8f);
                l.sendParticles(new net.minecraft.core.particles.BlockParticleOption(ParticleTypes.BLOCK,state),
                    pos.getX()+.5,pos.getY()+.5,pos.getZ()+.5,18,.5,.5,.5,.25);
            }
            if (!state.isAir()) state.onBlockExploded(l,pos,blast);
        }
        return front==columns.size() && (cursor==columns.size() || columns.get(cursor).distSqr(BlockPos.ZERO)>=RADIUS*RADIUS);
    }
    @SubscribeEvent public static void tick(TickEvent.LevelTickEvent e){
        if (e.phase!=TickEvent.Phase.END || !(e.level instanceof ServerLevel l)) return;
        var queue=waves.get(l);
        if (queue==null) return;
        var wave=queue.remove();
        if (!wave.step(l)) queue.add(wave);
        if (queue.isEmpty()) waves.remove(l);
    }
    @SubscribeEvent public static void unload(net.minecraftforge.event.level.LevelEvent.Unload e){
        waves.remove(e.getLevel());
    }
}
