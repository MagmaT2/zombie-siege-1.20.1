package dev.siege;

import org.joml.Vector3f;
import net.minecraft.core.particles.*;
import net.minecraft.network.chat.Component;
import net.minecraft.network.syncher.*;
import net.minecraft.server.level.*;
import net.minecraft.sounds.*;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.*;
import net.minecraft.world.entity.projectile.ThrowableProjectile;
import net.minecraft.world.level.*;
import net.minecraft.world.phys.*;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.network.PacketDistributor;
import net.minecraftforge.registries.*;
import java.util.*;

@Mod.EventBusSubscriber(modid="siege")
public class VioletOrb extends ThrowableProjectile {
    static final DeferredRegister<EntityType<?>> TYPES=DeferredRegister.create(ForgeRegistries.ENTITY_TYPES,"siege");
    static final RegistryObject<EntityType<VioletOrb>> TYPE=TYPES.register("violet_orb",()->
        EntityType.Builder.<VioletOrb>of(VioletOrb::new,MobCategory.MISC).sized(.24f,.24f)
            .clientTrackingRange(10).updateInterval(1).noSave().build("siege:violet_orb"));
    static final int FULL=OrbBalance.FULL, MAX=OrbBalance.MAX;
    static final DustParticleOptions PURPLE=new DustParticleOptions(new Vector3f(.7f,.035f,1f),1.45f);
    private static final EntityDataAccessor<Integer> SIZE=SynchedEntityData.defineId(VioletOrb.class,EntityDataSerializers.INT);
    private static final String POWER="siege_orb_rank", READY="siege_orb_ready";
    private static final Map<ServerPlayer,Long> charging=new WeakHashMap<>();
    private float blast;

    public VioletOrb(EntityType<? extends VioletOrb> type,Level level){super(type,level);}
    @Override protected void defineSynchedData(){entityData.define(SIZE,1);}
    @Override protected float getGravity(){return 0;}
    float size(){return entityData.get(SIZE)/(float)FULL;}
    static int rank(ServerPlayer p){return Mth.clamp(Game.stats(p).getInt(POWER),1,MAX);}
    static int cost(int rank){return OrbBalance.cost(rank);}
    static void upgrade(ServerPlayer p){
        int current=rank(p);
        if (current>=MAX || p.experienceLevel<cost(current)) return;
        p.giveExperienceLevels(-cost(current));
        Game.stats(p).putInt(POWER,current+1);
        p.playNotifySound(SoundEvents.PLAYER_LEVELUP,SoundSource.PLAYERS,.6f,1.3f);
    }
    static void signal(ServerPlayer p,int id){
        Siege.NET.send(PacketDistributor.TRACKING_ENTITY_AND_SELF.with(()->p),new Siege.Update(id,p.getId()));
    }
    static void control(ServerPlayer p,int id){
        ServerLevel l=p.serverLevel();
        long now=l.getGameTime();
        if (id==8) {
            if (charging.containsKey(p)) return;
            long wait=Game.stats(p).getLong(READY)-now;
            if (wait>0) {
                p.displayClientMessage(Component.translatable("siege.orb.wait",(wait+19)/20),true);
                return;
            }
            charging.put(p,now);
            signal(p,-3);
            l.playSound(null,p.blockPosition(),SoundEvents.BEACON_ACTIVATE,SoundSource.PLAYERS,.6f,1.7f);
            return;
        }
        Long start=charging.remove(p);
        if (start==null) return;
        signal(p,-4);
        if (id!=9 || now-start>600) return;
        int ticks=(int)Math.max(1,Math.min(FULL,now-start));
        int power=rank(p);
        VioletOrb orb=new VioletOrb(TYPE.get(),l);
        orb.setOwner(p);
        orb.entityData.set(SIZE,ticks);
        orb.blast=OrbBalance.blast(power,ticks);
        Vec3 eye=p.getEyePosition();
        Vec3 aim=l.clip(new ClipContext(eye,eye.add(p.getLookAngle().scale(100)),
            ClipContext.Block.COLLIDER,ClipContext.Fluid.NONE,p)).getLocation();
        Vec3 from=eye.add(0,-.31,0);
        orb.setPos(from);
        orb.setDeltaMovement(aim.subtract(from).normalize().scale(1.65));
        if (l.addFreshEntity(orb)) {
            int delay=OrbBalance.cooldown(power,ticks);
            Game.stats(p).putLong(READY,now+delay);
            p.displayClientMessage(Component.translatable("siege.orb.wait",(delay+19)/20),true);
            l.playSound(null,p.blockPosition(),SoundEvents.BLAZE_SHOOT,SoundSource.PLAYERS,1,.65f);
        }
    }

    @SubscribeEvent public static void maintain(TickEvent.PlayerTickEvent event){
        if (event.phase!=TickEvent.Phase.END || !(event.player instanceof ServerPlayer p)) return;
        Long start=charging.get(p);
        if (start==null) return;
        long age=p.level().getGameTime()-start;
        if (!p.isAlive() || p.isSpectator() || age>600) control(p,10);
        else if (age%10==0) p.displayClientMessage(Component.translatable("siege.orb.charge",
            Math.min(100,age*100/FULL),rank(p)),true);
    }
    @SubscribeEvent public static void leave(PlayerEvent.PlayerLoggedOutEvent e){charging.remove(e.getEntity());}
    @SubscribeEvent public static void dimension(PlayerEvent.PlayerChangedDimensionEvent e){
        if (e.getEntity() instanceof ServerPlayer p) control(p,10);
    }

    @Override public void tick(){
        if (!level().isClientSide && (tickCount>100 || !level().hasChunkAt(blockPosition()))) {discard();return;}
        super.tick();
        if (level().isClientSide) {
            for (int i=0;i<8;i++){
                Vec3 pos=position().subtract(getDeltaMovement().scale(i/8.0));
                level().addParticle(i%3==0?ParticleTypes.WITCH:PURPLE,pos.x,pos.y,pos.z,0,.025,0);
            }
        }
    }
    @Override protected void onHit(HitResult hit){
        if (!(level() instanceof ServerLevel l) || isRemoved()) return;
        Vec3 v=hit.getLocation();
        discard();
        double spread=.4+blast*.1;
        l.sendParticles(PURPLE,v.x,v.y,v.z,200+(int)(blast*24),spread,spread,spread,.25);
        l.sendParticles(ParticleTypes.DRAGON_BREATH,v.x,v.y,v.z,160,1,1,1,.48);
        l.sendParticles(ParticleTypes.END_ROD,v.x,v.y,v.z,90,.2,.2,.2,.65);
        l.sendParticles(ParticleTypes.FLASH,v.x,v.y,v.z,1,0,0,0,0);
        l.explode(this,v.x,v.y,v.z,blast,net.minecraft.world.level.Level.ExplosionInteraction.TNT);
    }
}
