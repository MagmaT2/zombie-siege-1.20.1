package dev.siege;

import net.minecraft.core.*;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.*;
import net.minecraft.sounds.*;
import net.minecraft.world.*;
import net.minecraft.world.entity.*;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.monster.Zombie;
import net.minecraft.world.item.*;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.*;
import net.minecraft.world.phys.*;
import net.minecraftforge.event.ForgeEventFactory;
import net.minecraftforge.event.entity.EntityAttributeCreationEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.registries.RegistryObject;

@Mod.EventBusSubscriber(modid="siege",bus=Mod.EventBusSubscriber.Bus.MOD)
public class King extends Zombie {
    static void register() {}
    static final RegistryObject<EntityType<King>> TYPE=VioletOrb.TYPES.register("infected_king",()->
        EntityType.Builder.of(King::new,MobCategory.MONSTER).sized(.99f,3.18f).clientTrackingRange(10)
                .build("siege:infected_king"));
    @SubscribeEvent public static void attributes(EntityAttributeCreationEvent e){
        e.put(TYPE.get(),Zombie.createAttributes().add(Attributes.MAX_HEALTH,320).add(Attributes.ATTACK_DAMAGE,12)
            .add(Attributes.MOVEMENT_SPEED,.29).add(Attributes.ARMOR,10).add(Attributes.FOLLOW_RANGE,48)
            .add(Attributes.KNOCKBACK_RESISTANCE,.85).build());
    }
    private final ServerBossEvent bar=new ServerBossEvent(getDisplayName(),
        BossEvent.BossBarColor.RED,BossEvent.BossBarOverlay.NOTCHED_10);
    private int roar=100,slam=80;
    public King(EntityType<? extends King> type,Level level){
        super(type,level);
        xpReward=150;
        setPersistenceRequired();
        setItemSlot(EquipmentSlot.HEAD,new ItemStack(Items.GOLDEN_HELMET));
        setItemSlot(EquipmentSlot.MAINHAND,new ItemStack(Items.NETHERITE_AXE));
        setDropChance(EquipmentSlot.MAINHAND,0);
    }
    @Override protected boolean isSunSensitive(){return false;}
    @Override protected boolean convertsInWater(){return false;}
    @Override public void startSeenByPlayer(ServerPlayer p){super.startSeenByPlayer(p);bar.addPlayer(p);}
    @Override public void stopSeenByPlayer(ServerPlayer p){super.stopSeenByPlayer(p);bar.removePlayer(p);}
    @Override protected void customServerAiStep(){
        super.customServerAiStep();
        bar.setProgress(getHealth()/getMaxHealth());
        if (!(level() instanceof ServerLevel l) || getTarget()==null || GasGrenade.blinded(this)) return;
        boolean rage=getHealth()<=getMaxHealth()/2;
        if (--roar<=0){
            roar=rage?240:400;
            playSound(SoundEvents.ZOMBIE_VILLAGER_CURE,1,.6f);
            int room=16-l.getEntitiesOfClass(Zombie.class,getBoundingBox().inflate(24)).size();
            for(int i=0;i<Math.min(room,rage?6:4);i++){
                double a=i*Math.PI/3;
                BlockPos pos=blockPosition().offset((int)Math.round(4*Math.cos(a)),0,(int)Math.round(4*Math.sin(a)));
                if (!l.hasChunkAt(pos)) continue;
                for(int dy=2;dy>=-2;dy--){
                    BlockPos base=pos.above(dy);
                    if (!l.getBlockState(base.below()).isFaceSturdy(l,base.below(),Direction.UP)) continue;
                    Zombie z=new Zombie(l);
                    z.moveTo(base.getX()+.5,base.getY(),base.getZ()+.5,0,0);
                    if (!z.checkSpawnObstruction(l)) continue;
                    z.setTarget(getTarget());
                    l.addFreshEntity(z);
                    l.sendParticles(ParticleTypes.SOUL,z.getX(),z.getY()+1,z.getZ(),16,.4,.6,.4,.05);
                    break;
                }
            }
        }
        if (--slam<=0 && distanceToSqr(getTarget())<81){
            slam=rage?100:160;
            swing(InteractionHand.MAIN_HAND);
            playSound(SoundEvents.GENERIC_EXPLODE,1,.65f);
            Vec3 forward=getTarget().position().subtract(position()).multiply(1,0,1).normalize();
            for(int i=0;i<60;i++){
                double a=i*Math.PI/30;
                l.sendParticles(ParticleTypes.POOF,getX()+5*Math.cos(a),getY()+.25,getZ()+5*Math.sin(a),3,.2,.1,.2,.06);
            }
            for(LivingEntity victim:l.getEntitiesOfClass(LivingEntity.class,getBoundingBox().inflate(6,2,6),
                    v->!(v instanceof Zombie) && !v.isSpectator() && distanceToSqr(v)<36)){
                if (victim.hurt(damageSources().mobAttack(this),rage?12:8)){
                    Vec3 push=victim.position().subtract(position()).normalize();
                    victim.push(push.x*1.3,.55,push.z*1.3);
                    victim.hurtMarked=true;
                }
            }
            if (!ForgeEventFactory.getMobGriefingEvent(l,this)) return;
            Vec3 side=new Vec3(-forward.z,0,forward.x);
            for (int d=1;d<=4;d++) for(int w=-1;w<=1;w++) for(int y=0;y<4;y++){
                BlockPos pos=BlockPos.containing(position().add(forward.scale(d)).add(side.scale(w))).above(y);
                if (!l.hasChunkAt(pos)) continue;
                var state=l.getBlockState(pos);
                float hardness=state.getDestroySpeed(l,pos);
                if (!state.isAir() && hardness>=0 && hardness<=5 && !state.hasBlockEntity()
                        && state.canEntityDestroy(l,pos,this) && ForgeEventFactory.onEntityDestroyBlock(this,pos,state))
                    l.destroyBlock(pos,true,this);
            }
        }
    }

    static class Crown extends Item {
        Crown(){super(new Properties().stacksTo(1).rarity(Rarity.EPIC));}
        @Override public InteractionResult useOn(UseOnContext c){
            if (c.getClickedFace()!=Direction.UP || c.getLevel().getDifficulty()==Difficulty.PEACEFUL) return InteractionResult.FAIL;
            if (!(c.getLevel() instanceof ServerLevel l)) return InteractionResult.SUCCESS;
            BlockPos pos=c.getClickedPos().above();
            King k=new King(TYPE.get(),l);
            k.moveTo(pos.getX()+.5,pos.getY(),pos.getZ()+.5,0,0);
            if (!k.checkSpawnObstruction(l) || !l.getEntitiesOfClass(King.class,k.getBoundingBox().inflate(64)).isEmpty()
                    || !l.addFreshEntity(k)) return InteractionResult.FAIL;
            if (c.getPlayer()!=null && k.canAttack(c.getPlayer())) k.setTarget(c.getPlayer());
            if (c.getPlayer()==null || !c.getPlayer().isCreative()) c.getItemInHand().shrink(1);
            k.playSound(SoundEvents.WITHER_SPAWN,1,.65f);
            return InteractionResult.CONSUME;
        }
    }
}
