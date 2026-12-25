package dev.siege;

import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.*;
import net.minecraft.world.*;
import net.minecraft.world.entity.*;
import net.minecraft.world.entity.item.PrimedTnt;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.*;
import net.minecraft.world.level.Level;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.javafmlmod.FMLJavaModLoadingContext;
import net.minecraftforge.network.*;
import net.minecraftforge.network.simple.SimpleChannel;
import net.minecraftforge.registries.*;

@Mod("siege")
public class Siege {
    static final DeferredRegister<Item> ITEMS = DeferredRegister.create(ForgeRegistries.ITEMS, "siege");
    static final RegistryObject<Item> HOT = ITEMS.register("hot_chifir",HotTea::new);
    static final RegistryObject<Item> TEA = ITEMS.register("chifir", Tea::new);
    static final DeferredRegister<CreativeModeTab> TABS = DeferredRegister.create(
        net.minecraft.core.registries.Registries.CREATIVE_MODE_TAB, "siege");
    static final RegistryObject<CreativeModeTab> TAB = TABS.register("main", () -> CreativeModeTab.builder()
        .title(net.minecraft.network.chat.Component.translatable("itemGroup.siege"))
        .icon(() -> new ItemStack(TEA.get()))
        .displayItems((params, output) -> ITEMS.getEntries().forEach(item -> output.accept(item.get())))
        .build());
    static final RegistryObject<Item> TNT = ITEMS.register("throwable_tnt", Bomb::new);
    static final RegistryObject<Item> GAS = ITEMS.register("gas_grenade", GasGrenade::new);
    static final DeferredRegister<SoundEvent> SOUNDS = DeferredRegister.create(ForgeRegistries.SOUND_EVENTS,"siege");
    static final RegistryObject<SoundEvent> LASER = SOUNDS.register("laser",
        () -> SoundEvent.createVariableRangeEvent(new ResourceLocation("siege","laser")));
    static final SimpleChannel NET = NetworkRegistry.newSimpleChannel(
        new ResourceLocation("siege","main"), () -> "6", "6"::equals, "6"::equals);

    record Action(int id) {}
    record Update(int id, int value) {}
    record Pose(int player, int ticks) {}
    record Infection(int player,int age) {}
    record Steer(int id,float yaw,float pitch,boolean abort) {}

    public Siege() {
        var bus = FMLJavaModLoadingContext.get().getModEventBus();
        Amulets.register();
        Outbreak.register();
        King.register();
        LaunchPad.register();
        Jammer.register();
        VioletOrb.TYPES.register(bus);
        Lizirium.register();
        Heater.register(bus);
        ITEMS.register(bus);
        TABS.register(bus);
        SOUNDS.register(bus);
        TeaLoot.REGISTER.register(bus);
        NET.messageBuilder(Action.class, 0, NetworkDirection.PLAY_TO_SERVER)
            .encoder((m,b) -> b.writeInt(m.id)).decoder(b -> new Action(b.readInt()))
            .consumerMainThread((m,c) -> Game.action(c.get().getSender(), m.id)).add();
        NET.messageBuilder(Update.class, 1, NetworkDirection.PLAY_TO_CLIENT)
            .encoder((m,b) -> b.writeInt(m.id).writeInt(m.value))
            .decoder(b -> new Update(b.readInt(), b.readInt()))
            .consumerMainThread((m,c) -> Client.receive(m)).add();
        NET.messageBuilder(Pose.class, 2, NetworkDirection.PLAY_TO_CLIENT)
            .encoder((m,b) -> b.writeInt(m.player).writeInt(m.ticks))
            .decoder(b -> new Pose(b.readInt(), b.readInt()))
            .consumerMainThread((m,c) -> Client.pose(m)).add();
        NET.messageBuilder(Infection.class,3,NetworkDirection.PLAY_TO_CLIENT)
            .encoder((m,b)->b.writeInt(m.player).writeInt(m.age))
            .decoder(b->new Infection(b.readInt(),b.readInt()))
            .consumerMainThread((m,c)->Radar.receive(m)).add();
        NET.messageBuilder(Steer.class,4,NetworkDirection.PLAY_TO_SERVER)
            .encoder((m,b)->b.writeInt(m.id).writeFloat(m.yaw).writeFloat(m.pitch).writeBoolean(m.abort))
            .decoder(b->new Steer(b.readInt(),b.readFloat(),b.readFloat(),b.readBoolean()))
            .consumerMainThread((m,c)->GuidedRocket.steer(c.get().getSender(),m)).add();
    }

    static class Tea extends Item {
        Tea() { super(new Properties().stacksTo(64)); }
        public UseAnim getUseAnimation(ItemStack s) { return UseAnim.DRINK; }
        public int getUseDuration(ItemStack s) { return 32; }
        public InteractionResultHolder<ItemStack> use(Level l, Player p, InteractionHand h) {
            return ItemUtils.startUsingInstantly(l,p,h);
        }
        public ItemStack finishUsingItem(ItemStack s, Level l, LivingEntity e) {
            if (e instanceof Player p) {
                if (!l.isClientSide) Game.drink(p,s.is(HOT.get()) && !HotTea.expired(s,l));
                if (!p.isCreative()) {
                    s.shrink(1);
                    ItemStack bottle = new ItemStack(Items.GLASS_BOTTLE);
                    if (s.isEmpty()) return bottle;
                    if (!l.isClientSide && !p.addItem(bottle)) p.drop(bottle,false);
                }
            }
            return s;
        }
    }

    static void launch(Level l,Player p) {
        PrimedTnt t=new PrimedTnt(l,p.getX(),p.getEyeY()-.45,p.getZ(),p);
        t.setDeltaMovement(p.getLookAngle().scale(1.45).add(0,.15,0));
        t.setFuse(45);
        l.addFreshEntity(t);
        l.playSound(null,p.blockPosition(),SoundEvents.TNT_PRIMED,SoundSource.PLAYERS,1,1);
    }

    static class Bomb extends Item {
        Bomb() { super(new Properties().stacksTo(16)); }
        public InteractionResultHolder<ItemStack> use(Level l, Player p, InteractionHand h) {
            ItemStack stack = p.getItemInHand(h);
            if (!l.isClientSide) {
                launch(l,p);
                p.getCooldowns().addCooldown(this,15);
                if (!p.isCreative()) stack.shrink(1);
            }
            return InteractionResultHolder.sidedSuccess(stack,l.isClientSide);
        }
    }
}
