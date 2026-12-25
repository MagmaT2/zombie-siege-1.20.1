package dev.siege;

import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.network.syncher.*;
import net.minecraft.server.level.*;
import net.minecraft.sounds.*;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.*;
import net.minecraft.world.entity.projectile.*;
import net.minecraft.world.level.*;
import net.minecraft.world.phys.*;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.network.PacketDistributor;
import net.minecraftforge.registries.RegistryObject;
import java.util.*;

@Mod.EventBusSubscriber(modid="siege")
public class GuidedRocket extends Projectile {
    static final RegistryObject<EntityType<GuidedRocket>> TYPE=VioletOrb.TYPES.register("guided_rocket",()->
        EntityType.Builder.<GuidedRocket>of(GuidedRocket::new,MobCategory.MISC).sized(.42f,.42f)
            .clientTrackingRange(32).updateInterval(1).noSave().build("siege:guided_rocket"));
    static void register(){}
    private static final Map<UUID,GuidedRocket> ACTIVE=new HashMap<>();
    private float yaw,pitch;
    private long lastInput;
    private UUID pilot;
    private boolean armed;
    private int flightTicks;
    private Vec3 clientTarget;
    public GuidedRocket(EntityType<? extends GuidedRocket> type,Level l){super(type,l);}
    private static final EntityDataAccessor<Integer> NOISE=SynchedEntityData.defineId(GuidedRocket.class,EntityDataSerializers.INT);
    private int lostTicks;
    @Override protected void defineSynchedData(){entityData.define(NOISE,0);}
    int interference(){return entityData.get(NOISE);}
    @Override protected float getEyeHeight(Pose pose,EntityDimensions size){return 0;}
    @Override public boolean isPickable(){return false;}
    // Apply incoming positions during tick so the nose camera interpolates between frames.
    @Override public void lerpTo(double x,double y,double z,float yaw,float pitch,int steps,boolean teleport){
        if (teleport || !level().isClientSide){
            clientTarget=null;
            super.lerpTo(x,y,z,yaw,pitch,steps,teleport);
        } else {
            clientTarget=new Vec3(x,y,z);
            setRot(yaw,pitch);
        }
    }

    static boolean launch(ServerPlayer p,BlockPos pad){
        ServerLevel l=p.serverLevel();
        if (ACTIVE.containsKey(p.getUUID()) || p.isPassenger() || p.isFallFlying()) return false;
        for (int i=1;i<=9;i++) {
            if (!l.isEmptyBlock(pad.above(i)) || l.isOutsideBuildHeight(pad.above(i))){
                p.displayClientMessage(Component.translatable("siege.pad.blocked"),true);
                return false;
            }
        }
        GuidedRocket r=new GuidedRocket(TYPE.get(),l);
        r.setPos(Vec3.atCenterOf(pad).add(0,2.1,0));
        r.setOwner(p);
        r.pilot=p.getUUID();
        r.setRot(p.getYRot(),-90);
        r.yaw=p.getYRot();
        r.pitch=-30;
        r.lastInput=l.getGameTime();
        if (!l.addFreshEntity(r)) return false;
        ACTIVE.put(r.pilot,r);
        VioletOrb.control(p,10);
        l.playSound(null,pad,SoundEvents.FIREWORK_ROCKET_LAUNCH,SoundSource.BLOCKS,5,.55f);
        l.playSound(null,pad,SoundEvents.WARDEN_SONIC_BOOM,SoundSource.BLOCKS,6,.58f);
        l.playSound(null,pad,SoundEvents.GENERIC_EXPLODE,SoundSource.BLOCKS,5,.52f);
        l.sendParticles(ParticleTypes.CAMPFIRE_COSY_SMOKE,r.getX(),pad.getY()+1.1,r.getZ(),36,.5,.1,.5,.06);
        Siege.NET.send(PacketDistributor.PLAYER.with(()->p),new Siege.Update(-5,r.getId()));
        return true;
    }

    static void steer(ServerPlayer p,Siege.Steer input){
        if (p==null) return;
        GuidedRocket r=ACTIVE.get(p.getUUID());
        if (r==null || r.getId()!=input.id() || r.level()!=p.level()) return;
        if (r.lostTicks>0) return;
        if (input.abort()){r.discard();return;}
        if (!Float.isFinite(input.yaw()) || !Float.isFinite(input.pitch())) return;
        r.yaw=Mth.wrapDegrees(input.yaw());
        r.pitch=Mth.clamp(input.pitch(),-90,90);
        r.lastInput=p.level().getGameTime();
        r.armed=true;
    }

    @SubscribeEvent public static void checkLink(TickEvent.LevelTickEvent e){
        if (e.phase!=TickEvent.Phase.END || !(e.level instanceof ServerLevel l)) return;
        for (GuidedRocket r : List.copyOf(ACTIVE.values())){
            if (r.level()!=l) continue;
            ServerPlayer p=l.getServer().getPlayerList().getPlayer(r.pilot);
            if (p==null || p.level()!=l || !p.isAlive() || p.isSpectator() || r.isRemoved()
                    || l.getGameTime()-r.lastInput>40 || r.tickCount>600){
                ACTIVE.remove(r.pilot,r);
                if (!r.isRemoved()) r.discard();
                if (p!=null) Siege.NET.send(PacketDistributor.PLAYER.with(()->p),new Siege.Update(-6,r.getId()));
            }
        }
    }
    @SubscribeEvent public static void unload(net.minecraftforge.event.level.LevelEvent.Unload e){
        if (e.getLevel() instanceof ServerLevel l) ACTIVE.values().removeIf(r->r.level()==l);
    }

    @Override public void tick(){
        super.tick();
        if (level().isClientSide){
            if (clientTarget!=null) {
                setPos(clientTarget);
                clientTarget=null;
            }
            Vec3 tail=position().subtract(getLookAngle().scale(1.7));
            for (int i=0;i<4;i++){
                double dx=random.nextGaussian()*.08,dz=random.nextGaussian()*.08;
                level().addParticle(i==0?ParticleTypes.LARGE_SMOKE:ParticleTypes.FLAME,
                    tail.x+dx,tail.y,tail.z+dz,dx,.01,dz);
            }
            return;
        }
        ServerLevel l=(ServerLevel)level();
        if (pilot==null || ACTIVE.get(pilot)!=this || !(getOwner() instanceof ServerPlayer player)
                || !player.isAlive() || player.level()!=level() || player.isSpectator()){
            discard();
            return;
        }
        if (!armed) return;
        if (lostTicks==0) entityData.set(NOISE,Jammer.interference(l,position()));
        if (interference()==100){
            if (++lostTicks==1) {
                player.displayClientMessage(Component.translatable("siege.signal.lost"),true);
                player.playNotifySound(SoundEvents.BEACON_DEACTIVATE,SoundSource.BLOCKS,1,1.3f);
            }
            if (lostTicks>=9) {
                Shockwave.start(l,this,position());
                discard();
                return;
            }
        }
        boolean lift=flightTicks++<10;
        setRot(yaw,lift?-90:pitch);
        Vec3 motion=getLookAngle().scale(lift?.55:1.55);
        Vec3 dest=position().add(motion);
        BlockPos next=BlockPos.containing(dest);
        if (!l.getWorldBorder().isWithinBounds(next) || l.isOutsideBuildHeight(next)
                || !l.hasChunkAt(next) || !l.isPositionEntityTicking(next)){
            if (lostTicks>0) Shockwave.start(l,this,position());
            else player.displayClientMessage(Component.translatable("siege.pad.range"),true);
            discard();
            return;
        }
        setDeltaMovement(motion);
        HitResult hit=ProjectileUtil.getHitResultOnMoveVector(this,this::canHitEntity);
        if (hit.getType()!=HitResult.Type.MISS && !net.minecraftforge.event.ForgeEventFactory.onProjectileImpact(this,hit)){
            if (!lift || lostTicks>0) Shockwave.start(l,this,hit.getLocation());
            discard();
            return;
        }
        setPos(dest);
    }
}
