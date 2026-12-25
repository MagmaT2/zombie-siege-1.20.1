package dev.siege;

import net.minecraft.core.*;
import net.minecraft.nbt.CompoundTag;
import net.minecraftforge.common.capabilities.*;
import net.minecraftforge.common.util.LazyOptional;
import net.minecraftforge.energy.IEnergyStorage;
import net.minecraft.network.chat.Component;

import net.minecraft.world.entity.player.*;
import net.minecraft.world.inventory.*;
import net.minecraft.world.item.*;
import net.minecraft.world.item.crafting.RecipeType;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.entity.*;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.registries.*;

public class Heater extends FurnaceBlock {
    static final DeferredRegister<Block> BLOCKS=DeferredRegister.create(ForgeRegistries.BLOCKS,"siege");
    static final DeferredRegister<BlockEntityType<?>> TYPES=DeferredRegister.create(ForgeRegistries.BLOCK_ENTITY_TYPES,"siege");
    static final RegistryObject<Heater> BLOCK=BLOCKS.register("tea_heater",Heater::new);
    static final RegistryObject<BlockEntityType<Tank>> TYPE=TYPES.register("tea_heater",
        ()->BlockEntityType.Builder.of(Tank::new,BLOCK.get()).build(null));
    static void register(IEventBus bus) {
        BLOCKS.register(bus);
        TYPES.register(bus);
        Siege.ITEMS.register("tea_heater",()->new BlockItem(BLOCK.get(),new Item.Properties()));
    }

    Heater() { super(Properties.copy(Blocks.FURNACE)); }
    @Override public BlockEntity newBlockEntity(BlockPos pos,BlockState state) {return new Tank(pos,state);}
    @Override protected void openContainer(Level l,BlockPos pos,Player p) {
        if (l.getBlockEntity(pos) instanceof Tank tank) p.openMenu(tank);
    }
    @Override public <T extends BlockEntity> BlockEntityTicker<T> getTicker(Level l,BlockState s,BlockEntityType<T> type) {
        return l.isClientSide?null:createTickerHelper(type,TYPE.get(),Tank::heat);
    }

    public static class Tank extends AbstractFurnaceBlockEntity {
        static final int TIME=100, CAPACITY=2048;
        final PowerPort power = new PowerPort(this, CAPACITY);
        Tank(BlockPos pos,BlockState state) {super(TYPE.get(),pos,state,RecipeType.SMELTING);}
        @Override protected Component getDefaultName(){return Component.translatable("block.siege.tea_heater");}
        @Override protected AbstractContainerMenu createMenu(int id,Inventory inv){
            ContainerData gauge=new ContainerData(){
                public int getCount(){return 4;}
                public int get(int index){
                    if (index<2 && dataAccess.get(0)==0 && power.getEnergyStored()>0) return index==0?power.getEnergyStored():CAPACITY;
                    return dataAccess.get(index);
                }
                public void set(int index,int value){dataAccess.set(index,value);}
            };
            return new FurnaceMenu(id,inv,this,gauge){
                @Override protected boolean canSmelt(ItemStack s){return s.is(Siege.TEA.get());}
                @Override protected boolean isFuel(ItemStack s){return coal(s);}
            };
        }
        @Override public void load(CompoundTag tag){
            super.load(tag);
            power.load(tag);
        }
        @Override protected void saveAdditional(CompoundTag tag){
            super.saveAdditional(tag);
            tag.putInt("FE",power.getEnergyStored());
        }
        @Override public boolean canPlaceItem(int slot,ItemStack s) {
            return slot==0?s.is(Siege.TEA.get()):slot==1 && coal(s);
        }
        static boolean coal(ItemStack s){return s.is(Items.COAL)||s.is(Items.CHARCOAL);}
        private LazyOptional<IEnergyStorage> port = LazyOptional.of(() -> power);
        @Override public <T> LazyOptional<T> getCapability(Capability<T> cap, net.minecraft.core.Direction side) {
            if (cap == ForgeCapabilities.ENERGY && !isRemoved()) return port.cast();
            return super.getCapability(cap, side);
        }
        @Override public void invalidateCaps() {
            super.invalidateCaps();
            port.invalidate();
        }
        @Override public void reviveCaps() {
            super.reviveCaps();
            port = LazyOptional.of(() -> power);
        }

        static void heat(Level l,BlockPos pos,BlockState state,Tank h) {
            var data=h.dataAccess;
            var input=h.items.get(0);
            var fuel=h.items.get(1);
            var out=h.items.get(2);
            if (HotTea.expired(out,l)) {
                out=new ItemStack(Siege.TEA.get(),out.getCount());
                h.items.set(2,out);
                h.setChanged();
            }
            boolean ready=input.is(Siege.TEA.get()) && (out.isEmpty() || out.is(Siege.HOT.get()) && out.getCount()<64);
            int burn=data.get(0);
            if (ready && burn==0 && h.power.getEnergyStored()<4 && coal(fuel)) {
                fuel.shrink(1);
                burn=1600;
            }
            boolean running=ready && (burn>0 || h.power.getEnergyStored()>=4);
            if (running) {
                if (burn>0) burn--;
                else h.power.consume(4);
                int progress=data.get(2)+1;
                if (progress>=TIME) {
                    input.shrink(1);
                    if (out.isEmpty()) h.items.set(2,HotTea.fresh(l));
                    else out.grow(1);
                    progress=0;
                }
                data.set(0,burn);
                data.set(1,1600);
                data.set(2,progress);
                data.set(3,TIME);
                h.setChanged();
            }
            if (!input.is(Siege.TEA.get()) && data.get(2)!=0) {data.set(2,0);h.setChanged();}
            if (state.getValue(LIT)!=running) l.setBlockAndUpdate(pos,state.setValue(LIT,running));
        }
    }
}
