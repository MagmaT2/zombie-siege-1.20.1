package dev.siege;

import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraftforge.common.capabilities.*;
import net.minecraftforge.common.util.LazyOptional;
import net.minecraftforge.energy.IEnergyStorage;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.*;
import net.minecraft.world.*;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.*;
import net.minecraft.world.level.*;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.entity.*;
import net.minecraft.world.level.block.state.*;
import net.minecraft.world.level.block.state.properties.*;
import net.minecraft.world.phys.BlockHitResult;

import net.minecraftforge.registries.RegistryObject;

public class LaunchPad extends Block implements EntityBlock {
    static final int COST=250000;
    static final BooleanProperty LOADED=BlockStateProperties.OCCUPIED;
    static final RegistryObject<LaunchPad> PAD=Heater.BLOCKS.register("launcher",LaunchPad::new);
    static final RegistryObject<BlockEntityType<Cell>> CELL=Heater.TYPES.register("launcher",
        ()->BlockEntityType.Builder.of(Cell::new,PAD.get()).build(null));
    static final RegistryObject<Item> ROUND=Siege.ITEMS.register("guided_rocket",()->new Item(
        new Item.Properties().stacksTo(1).rarity(Rarity.RARE)));
    static void register(){
        Siege.ITEMS.register("launcher",()->new BlockItem(PAD.get(),new Item.Properties()));
        GuidedRocket.register();
    }
    LaunchPad(){
        super(Properties.copy(Blocks.IRON_BLOCK).strength(6,30).noOcclusion());
        registerDefaultState(stateDefinition.any().setValue(LOADED,false));
    }
    @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block,BlockState> builder){
        builder.add(LOADED);
    }
    @Override public BlockEntity newBlockEntity(BlockPos pos,BlockState state){return new Cell(pos,state);}
    @Override public void onRemove(BlockState state,Level l,BlockPos pos,BlockState next,boolean moving){
        if (!state.is(next.getBlock()) && state.getValue(LOADED)) popResource(l,pos,new ItemStack(ROUND.get()));
        super.onRemove(state,l,pos,next,moving);
    }
    @Override public InteractionResult use(BlockState state,Level l,BlockPos pos,Player player,
                                           InteractionHand hand,BlockHitResult hit){
        if (l.isClientSide) return InteractionResult.SUCCESS;
        if (!(player instanceof ServerPlayer p) || !(l.getBlockEntity(pos) instanceof Cell cell)
                || p.isSpectator() || !p.mayBuild()) return InteractionResult.FAIL;
        boolean loaded=state.getValue(LOADED);
        ItemStack held=p.getItemInHand(hand);
        if (!loaded && held.is(ROUND.get())){
            if (!p.isCreative()) held.shrink(1);
            l.setBlockAndUpdate(pos,state.setValue(LOADED,true));
            l.playSound(null,pos,SoundEvents.PISTON_EXTEND,SoundSource.BLOCKS,1,.6f);
            loaded=true;
        } else if (loaded && p.isShiftKeyDown() && held.isEmpty()){
            l.setBlockAndUpdate(pos,state.setValue(LOADED,false));
            ItemStack missile=new ItemStack(ROUND.get());
            if (!p.addItem(missile)) p.drop(missile,false);
            loaded=false;
        } else if (loaded && held.isEmpty() && cell.power.getEnergyStored()>=COST){
            if (GuidedRocket.launch(p,pos)) {
                cell.power.consume(COST);
                cell.setChanged();
                l.setBlockAndUpdate(pos,state.setValue(LOADED,false));
            }
            return InteractionResult.CONSUME;
        }
        p.displayClientMessage(Component.translatable(loaded?"siege.pad.loaded":"siege.pad.empty",cell.power.getEnergyStored(),COST),true);
        return InteractionResult.CONSUME;
    }

    public static class Cell extends BlockEntity {
        final PowerPort power = new PowerPort(this, COST);
        Cell(BlockPos pos,BlockState state){super(CELL.get(),pos,state);}
        @Override public void load(CompoundTag n){super.load(n);power.load(n);}
        @Override protected void saveAdditional(CompoundTag n){super.saveAdditional(n);n.putInt("FE",power.getEnergyStored());}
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
    }
}
