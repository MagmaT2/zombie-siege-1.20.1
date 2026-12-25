package dev.siege;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import it.unimi.dsi.fastutil.objects.ObjectArrayList;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.storage.loot.LootContext;
import net.minecraft.world.level.storage.loot.predicates.LootItemCondition;
import net.minecraftforge.common.loot.*;
import net.minecraftforge.registries.*;

public class TeaLoot extends LootModifier {
    static final DeferredRegister<Codec<? extends IGlobalLootModifier>> REGISTER =
        DeferredRegister.create(ForgeRegistries.Keys.GLOBAL_LOOT_MODIFIER_SERIALIZERS,"siege");
    static final RegistryObject<Codec<TeaLoot>> CODEC = REGISTER.register("tea",
        () -> RecordCodecBuilder.create(instance -> codecStart(instance).apply(instance,TeaLoot::new)));

    TeaLoot(LootItemCondition[] conditions) { super(conditions); }

    @Override public Codec<? extends IGlobalLootModifier> codec() { return CODEC.get(); }

    @Override protected ObjectArrayList<ItemStack> doApply(ObjectArrayList<ItemStack> loot,LootContext context) {
        String path = "/" + context.getQueriedLootTableId().getPath() + "/";
        if ((path.contains("/chests/") || path.contains("/chest/") || path.contains("/structures/"))
                && !path.startsWith("/blocks/") && !path.startsWith("/entities/")
                && context.getRandom().nextFloat()<.25f)
            loot.add(new ItemStack(Siege.TEA.get(),1+context.getRandom().nextInt(3)));
        return loot;
    }
}
