package dev.siege;

import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.*;
import net.minecraft.world.level.Level;
import net.minecraftforge.event.entity.player.PlayerContainerEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import java.util.List;

@Mod.EventBusSubscriber(modid="siege")
public class HotTea extends Siege.Tea {
    static final long LIFE=96000;
    static final String UNTIL="SiegeHotUntil";
    static ItemStack fresh(Level l) {
        ItemStack s=new ItemStack(Siege.HOT.get());
        s.getOrCreateTag().putLong(UNTIL,l.getGameTime()+LIFE);
        return s;
    }
    static boolean expired(ItemStack s,Level l) {
        if (!s.is(Siege.HOT.get())) return false;
        if (!s.hasTag() || !s.getTag().contains(UNTIL)) {
            if (!l.isClientSide) s.getOrCreateTag().putLong(UNTIL,l.getGameTime()+LIFE);
            return false;
        }
        return l.getGameTime()>=s.getTag().getLong(UNTIL);
    }
    static ItemStack cold(ItemStack s) {return new ItemStack(Siege.TEA.get(),s.getCount());}
    // Vanilla requires identical tags. When combining batches, keep the earlier deadline.
    @Override public boolean overrideStackedOnOther(ItemStack carried,net.minecraft.world.inventory.Slot slot,
            net.minecraft.world.inventory.ClickAction action,Player player) {
        ItemStack dest=slot.getItem();
        if (!dest.is(this) || !slot.mayPlace(carried) || !slot.mayPickup(player)
                || !dest.hasTag() || !carried.hasTag() || expired(dest,player.level()) || expired(carried,player.level()))
            return false;
        var a=dest.getTag().copy();
        var b=carried.getTag().copy();
        a.remove(UNTIL);
        b.remove(UNTIL);
        if (!a.equals(b)) return false;
        int n=Math.min(slot.getMaxStackSize(dest)-dest.getCount(),
            action==net.minecraft.world.inventory.ClickAction.SECONDARY?1:carried.getCount());
        if (n<=0) return false;
        dest.getTag().putLong(UNTIL,Math.min(dest.getTag().getLong(UNTIL),carried.getTag().getLong(UNTIL)));
        dest.grow(n);
        carried.shrink(n);
        slot.setChanged();
        return true;
    }
    @Override public void inventoryTick(ItemStack s,Level l,Entity e,int slot,boolean selected) {
        if (!l.isClientSide && e instanceof Player p && expired(s,l)) {
            if (p.getOffhandItem()==s) p.getInventory().setItem(40,cold(s));
            else if (p.getInventory().getItem(slot)==s) p.getInventory().setItem(slot,cold(s));
        }
    }
    @Override public boolean onEntityItemUpdate(ItemStack s,ItemEntity item) {
        if (!item.level().isClientSide && expired(s,item.level())) item.setItem(cold(s));
        return false;
    }
    @SubscribeEvent public static void open(PlayerContainerEvent.Open event) {
        Level l=event.getEntity().level();
        if (!l.isClientSide) for (var slot:event.getContainer().slots) {
            ItemStack s=slot.getItem();
            if (expired(s,l)) slot.set(cold(s));
        }
    }
    @Override public void appendHoverText(ItemStack s,Level l,List<Component> lines,TooltipFlag flag) {
        if (l!=null && s.hasTag() && s.getTag().contains(UNTIL)) {
            long seconds=Math.max(0,(s.getTag().getLong(UNTIL)-l.getGameTime()+19)/20);
            lines.add(Component.literal("До остывания • "+seconds/60+" мин "+seconds%60+" с"));
        }
    }
}
