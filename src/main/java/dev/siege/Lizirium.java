package dev.siege;

import net.minecraft.network.chat.Component;
import net.minecraft.world.*;
import net.minecraft.world.entity.*;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.*;
import net.minecraft.world.item.enchantment.*;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.*;
import net.minecraftforge.event.entity.living.LivingHurtEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.registries.RegistryObject;
import java.util.*;

@Mod.EventBusSubscriber(modid="siege")
public class Lizirium {
    static final RegistryObject<Item> GEM=Siege.ITEMS.register("lizirium",()->new Item(new Item.Properties()));
    static void register(){
        ore("lizirium_ore",Blocks.DIAMOND_ORE);
        ore("deepslate_lizirium_ore",Blocks.DEEPSLATE_DIAMOND_ORE);
        Siege.ITEMS.register("lizirium_sword",Blade::new);
        Siege.ITEMS.register("lizirium_pickaxe",Pick::new);
        Siege.ITEMS.register("lizirium_axe",()->new AxeItem(Tiers.DIAMOND,5,-3,tools()));
        Siege.ITEMS.register("lizirium_shovel",()->new ShovelItem(Tiers.DIAMOND,1.5f,-3,tools()));
        Siege.ITEMS.register("lizirium_hoe",()->new HoeItem(Tiers.DIAMOND,-3,0,tools()));
        for (var entry:Map.of("helmet",ArmorItem.Type.HELMET,"chestplate",ArmorItem.Type.CHESTPLATE,
                "leggings",ArmorItem.Type.LEGGINGS,"boots",ArmorItem.Type.BOOTS).entrySet())
            Siege.ITEMS.register("lizirium_"+entry.getKey(),()->new Suit(entry.getValue()));
    }
    static void ore(String id,Block base){
        var block=Heater.BLOCKS.register(id,()->new DropExperienceBlock(Block.Properties.copy(base),
            net.minecraft.util.valueproviders.UniformInt.of(3,7)));
        Siege.ITEMS.register(id,()->new BlockItem(block.get(),new Item.Properties()));
    }
    static Item.Properties tools(){return new Item.Properties();}
    static class Blade extends SwordItem {
        private static final String SHOTS="SiegeTntShots";
        private static final int LIMIT=35;
        private int remaining(ItemStack s){
            return s.hasTag()?LIMIT-net.minecraft.util.Mth.clamp(s.getTag().getInt(SHOTS),0,LIMIT):LIMIT;
        }
        @Override public void appendHoverText(ItemStack s,Level level,List<Component> lines,TooltipFlag flag) {
            lines.add(Component.translatable("siege.ammo",remaining(s),LIMIT));
        }
        Blade(){super(Tiers.DIAMOND,3,-2.4f,new Properties());}
        @Override public InteractionResultHolder<ItemStack> use(Level l,Player p,InteractionHand hand){
            ItemStack s=p.getItemInHand(hand);
            int left=remaining(s);
            if (left==0) {
                if (!l.isClientSide) p.displayClientMessage(Component.translatable("siege.ammo",0,LIMIT),true);
                return InteractionResultHolder.fail(s);
            }
            if (!l.isClientSide && !p.getCooldowns().isOnCooldown(this)) {
                Siege.launch(l,p);
                s.getOrCreateTag().putInt(SHOTS,LIMIT-left+1);
                p.displayClientMessage(Component.translatable("siege.ammo",left-1,LIMIT),true);
                p.getCooldowns().addCooldown(this,40);
                s.hurtAndBreak(1,p,user->user.broadcastBreakEvent(hand));
            }
            return InteractionResultHolder.sidedSuccess(s,l.isClientSide);
        }
    }
    static class Pick extends PickaxeItem {
        Pick(){super(Tiers.DIAMOND,1,-2.8f,tools());}
        @Override public int getEnchantmentLevel(ItemStack s,Enchantment e){
            int level=super.getEnchantmentLevel(s,e);
            return e==Enchantments.BLOCK_FORTUNE?Math.max(3,level):level;
        }
        @Override public Map<Enchantment,Integer> getAllEnchantments(ItemStack s){
            var enchants=new HashMap<>(super.getAllEnchantments(s));
            enchants.merge(Enchantments.BLOCK_FORTUNE,3,Math::max);
            return enchants;
        }
        @Override public boolean isFoil(ItemStack s){return true;}
        @Override public void appendHoverText(ItemStack s,Level l,List<Component> lines,TooltipFlag flag){
            lines.add(Enchantments.BLOCK_FORTUNE.getFullname(3));
        }
    }
    static class Suit extends DyeableArmorItem {
        Suit(ArmorItem.Type slot){super(ArmorMaterials.DIAMOND,slot,new Properties());}
        @Override public int getColor(ItemStack s){return 0xb869ff;}
        @Override public String getArmorTexture(ItemStack s,Entity e,EquipmentSlot slot,String type){
            return "minecraft:textures/models/armor/"+(type==null?"diamond":"leather")+"_layer_"
                +(slot==EquipmentSlot.LEGS?2:1)+(type==null?"":"_overlay")+".png";
        }
        @Override public boolean isValidRepairItem(ItemStack s,ItemStack material){return material.is(GEM.get());}
    }
    @SubscribeEvent public static void blast(LivingHurtEvent event){
        if (!event.getSource().is(net.minecraft.tags.DamageTypeTags.IS_EXPLOSION)) return;
        int pieces=0;
        for (var s:event.getEntity().getArmorSlots()) if (s.getItem() instanceof Suit) pieces++;
        if (pieces==4) event.setCanceled(true);
        else if (pieces>0) event.setAmount(event.getAmount()*(4-pieces)/4f);
    }
}
