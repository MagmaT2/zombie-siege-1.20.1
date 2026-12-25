package dev.siege;

import com.mojang.brigadier.arguments.IntegerArgumentType;
import net.minecraft.commands.Commands;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.*;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.world.effect.*;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.*;
import net.minecraft.world.level.block.BaseFireBlock;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.phys.*;
import net.minecraftforge.event.RegisterCommandsEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.network.PacketDistributor;
import java.util.*;

@Mod.EventBusSubscriber(modid="siege")
public class Game extends SavedData {
    int difficulty = 2;
    int waveSize=10;
    boolean digging = true, fire = true, spawning = true;
    private static final int PULSE=4, LASER_LIMIT=15*20, RECHARGE=10*20;
    private long nextWave;

    static Game get(ServerLevel level) {
        return level.getServer().overworld().getDataStorage().computeIfAbsent(Game::load,Game::new,"siege");
    }
    static Game load(CompoundTag t) {
        Game g = new Game();
        if (t.contains("waveSize")) g.waveSize=Math.max(0,Math.min(50,t.getInt("waveSize")));
        g.difficulty = t.getInt("difficulty");
        g.digging = t.getBoolean("dig");
        g.fire = t.getBoolean("fire");
        g.spawning = t.getBoolean("spawn");
        return g;
    }
    public CompoundTag save(CompoundTag t) {
        t.putInt("waveSize",waveSize);
        t.putInt("difficulty",difficulty);
        t.putBoolean("dig",digging);
        t.putBoolean("fire",fire);
        t.putBoolean("spawn",spawning);
        return t;
    }
    static CompoundTag stats(Player p) {
        CompoundTag root = p.getPersistentData();
        if (!root.contains(Player.PERSISTED_NBT_TAG)) root.put(Player.PERSISTED_NBT_TAG,new CompoundTag());
        return root.getCompound(Player.PERSISTED_NBT_TAG);
    }
    static int power(Player p) {
        CompoundTag s = stats(p);
        if (p.isCreative() && s.contains("siege_override")) return s.getInt("siege_override");
        return naturalPower(s,p.experienceLevel);
    }
    static int naturalPower(CompoundTag s,int xp) {
        // Older saves used a fixed base of four after the first death.
        int base=s.contains("siege_laser_base") ? s.getInt("siege_laser_base")
                : s.contains("siege_respawn_xp") ? 4 : 1;
        int levels=Math.max(0,xp-s.getInt("siege_respawn_xp"));
        int tea=s.getInt("siege_tea")-s.getInt("siege_tea_at_death");
        return Math.min(100,base+tea+levels/5);
    }
    @SubscribeEvent(priority=net.minecraftforge.eventbus.api.EventPriority.LOWEST)
    public static void onDeath(net.minecraftforge.event.entity.living.LivingDeathEvent e) {
        if (e.getEntity() instanceof ServerPlayer p) {
            CompoundTag s=stats(p);
            s.putInt("siege_death_power",naturalPower(s,p.experienceLevel));
        }
    }
    @SubscribeEvent
    public static void respawn(net.minecraftforge.event.entity.player.PlayerEvent.PlayerRespawnEvent e) {
        if (e.isEndConquered() || !(e.getEntity() instanceof ServerPlayer p)) return;
        applyDeathPenalty(stats(p),p.experienceLevel);
    }
    static void applyDeathPenalty(CompoundTag s,int xp) {
        int before=s.contains("siege_death_power") ? s.getInt("siege_death_power") : naturalPower(s,xp);
        s.remove("siege_death_power");
        s.putInt("siege_laser_base",Math.max(1,before-4));
        s.putInt("siege_tea_at_death",s.getInt("siege_tea"));
        s.putInt("siege_respawn_xp",xp);
        if (s.contains("siege_override"))
            s.putInt("siege_override",Math.max(1,s.getInt("siege_override")-4));
    }

    // Positive result is the remaining lockout, -1 rejects a duplicate pulse.
    static int laserPulse(CompoundTag s,long now) {
        long end=s.getLong("siege_laser_end");
        if (now<end) return -1;
        int used=s.getInt("siege_laser_used");
        if (now-end>=RECHARGE) used=0;
        if (used>=LASER_LIMIT) return (int)(end+RECHARGE-now);
        s.putLong("siege_laser_end",now+PULSE);
        s.putInt("siege_laser_used",used+PULSE);
        return 0;
    }
    static void drink(Player p,boolean hot) {
        int duration=hot?4800:2400;
        int bonus=hot?1:0;
        if (p instanceof ServerPlayer sp)
            Siege.NET.send(PacketDistributor.PLAYER.with(()->sp),new Siege.Update(-2,duration));
        for (var effect : List.of(MobEffects.JUMP,MobEffects.DIG_SPEED,MobEffects.MOVEMENT_SPEED,
                MobEffects.HEALTH_BOOST,MobEffects.ABSORPTION))
            p.addEffect(new MobEffectInstance(effect,duration,1+bonus));
        p.addEffect(new MobEffectInstance(MobEffects.REGENERATION,hot?4800:400,1+bonus));
        p.addEffect(new MobEffectInstance(MobEffects.FIRE_RESISTANCE,duration,bonus));
        p.addEffect(new MobEffectInstance(MobEffects.LUCK,duration,bonus));
        CompoundTag s = stats(p);
        s.putInt("siege_tea",s.getInt("siege_tea")+1);
        p.displayClientMessage(Component.literal("Чефирок × "+s.getInt("siege_tea")+"   •   Сила "+power(p)),true);
    }
    @SubscribeEvent
    public static void commands(RegisterCommandsEvent e) {
        e.getDispatcher().register(Commands.literal("laserpower").requires(c -> c.getEntity() instanceof Player p && p.isCreative())
            .then(Commands.argument("value",IntegerArgumentType.integer(0,100)).executes(c -> {
                Player p = c.getSource().getPlayerOrException();
                int n = IntegerArgumentType.getInteger(c,"value");
                if (n==0) stats(p).remove("siege_override");
                else stats(p).putInt("siege_override",n);
                p.displayClientMessage(Component.literal("Сила лазера "+power(p)),false);
                return 1;
            })));
    }
    static void action(ServerPlayer p, int id) {
        if (p==null || !p.isAlive() || p.isSpectator()) return;
        ServerLevel l = p.serverLevel();
        if (id>=8 && id<=10) { VioletOrb.control(p,id); return; }
        if (id==11) VioletOrb.upgrade(p);
        if (id==0) {
            long now = l.getGameTime();
            int wait=laserPulse(stats(p),now);
            if (wait!=0) {
                if (wait>0) p.displayClientMessage(Component.literal("Лазер • Перезарядка "+((wait+19)/20)+" с"),true);
                return;
            }
            shoot(p,l);
            return;
        }
        Game g = get(l);
        boolean admin = p.hasPermissions(2) || l.getServer().isSingleplayerOwner(p.getGameProfile());
        if (admin && id>=2 && id<=7) {
            switch(id) {
                case 2 -> g.difficulty = g.difficulty%3+1;
                case 3 -> g.digging = !g.digging;
                case 4 -> g.fire = !g.fire;
                case 5 -> g.spawning = !g.spawning;
                case 7 -> g.waveSize=(g.waveSize+5)%55;
                case 6 -> {
                    if (!p.isCreative()) return;
                    if (l.getGameTime()<g.nextWave) {
                        p.displayClientMessage(Component.literal("Подожди 10 секунд между волнами"),true);
                    } else {
                        g.nextWave = l.getGameTime()+200;
                        Horde.wave(p);
                    }
                    return;
                }
            }
            g.setDirty();
        }
        int flags = g.difficulty | (g.digging?4:0) | (g.fire?8:0) | (g.spawning?16:0) | (admin?32:0);
        int rank=VioletOrb.rank(p);
        if (rank<VioletOrb.MAX && p.experienceLevel>=VioletOrb.cost(rank)) flags|=64;
        Siege.NET.send(PacketDistributor.PLAYER.with(() -> p),new Siege.Update(-1,
            flags | power(p)<<8 | g.waveSize<<16 | rank<<24));
    }

    private static void sparks(ServerLevel l, Vec3 point) {
        l.sendParticles(ParticleTypes.SMOKE,point.x,point.y,point.z,6,.08,.08,.08,.045);
        l.sendParticles(ParticleTypes.ELECTRIC_SPARK,point.x,point.y,point.z,9,.09,.09,.09,.15);
        l.sendParticles(ParticleTypes.FLAME,point.x,point.y,point.z,3,.04,.05,.04,.035);
    }

    private static void shoot(ServerPlayer p, ServerLevel l) {
        int n = power(p);
        Vec3 start = p.getEyePosition(), end = start.add(p.getLookAngle().scale(24+n*.6));
        BlockHitResult hit = l.clip(new ClipContext(start,end,ClipContext.Block.COLLIDER,ClipContext.Fluid.NONE,p));
        Vec3 stop = hit.getLocation();
        for (var target : l.getEntities(p,new AABB(start,stop).inflate(.5),e -> e.isPickable() && !e.isSpectator())) {
            var contact = target.getBoundingBox().inflate(.12).clip(start,stop);
            if (contact.isEmpty()) continue;
            if (target instanceof Player other && !p.canHarmPlayer(other)) continue;
            if (target.hurt(p.damageSources().playerAttack(p),4+n*1.5f)) {
                target.setSecondsOnFire(4);
                sparks(l,contact.get());
            }
        }
        Siege.NET.send(PacketDistributor.TRACKING_ENTITY_AND_SELF.with(() -> p),
            new Siege.Update(p.getId(),(int)(100*start.distanceTo(stop))));
        if (hit.getType()==HitResult.Type.BLOCK) sparks(l,stop.subtract(p.getLookAngle().scale(.08)));
        Horde.alert(l,p.blockPosition(),32,p);
        if (!get(l).fire || hit.getType()==HitResult.Type.MISS || !p.mayBuild()) return;
        BlockPos pos = hit.getBlockPos();
        if (!l.hasChunkAt(pos) || !l.mayInteract(p,pos)) return;
        var state = l.getBlockState(pos);
        float hardness = state.getDestroySpeed(l,pos);
        if (hardness<0 || hardness>2+n*.6 || state.hasBlockEntity()) return;
        if (p.gameMode.destroyBlock(pos) && l.isEmptyBlock(pos) && BaseFireBlock.canBePlacedAt(l,pos,hit.getDirection()))
            l.setBlockAndUpdate(pos,BaseFireBlock.getState(l,pos));
    }
}
