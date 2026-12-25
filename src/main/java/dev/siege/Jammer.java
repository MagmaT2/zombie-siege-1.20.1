package dev.siege;

import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.*;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.*;
import net.minecraft.world.level.*;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.entity.*;
import net.minecraft.world.level.block.state.*;
import net.minecraft.world.level.block.state.properties.*;
import net.minecraft.world.phys.*;
import net.minecraftforge.registries.RegistryObject;
import java.util.*;

public final class Jammer extends Block implements EntityBlock {
    static final int RANGE=112, FADE=32;
    static final BooleanProperty POWERED=BlockStateProperties.POWERED;
    static final RegistryObject<Jammer> BLOCK=Heater.BLOCKS.register("jammer",Jammer::new);
    static final RegistryObject<BlockEntityType<Node>> TYPE=Heater.TYPES.register("jammer",
        ()->BlockEntityType.Builder.of(Node::new,BLOCK.get()).build(null));
    private static final Map<ServerLevel,Set<BlockPos>> nodes=new WeakHashMap<>();
    static void register(){
        Siege.ITEMS.register("jammer",()->new BlockItem(BLOCK.get(),new Item.Properties()));
    }
    Jammer(){
        super(Properties.copy(Blocks.IRON_BLOCK).strength(5,20).lightLevel(s->s.getValue(POWERED)?9:0));
        registerDefaultState(stateDefinition.any().setValue(POWERED,false));
    }
    @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block,BlockState> b){b.add(POWERED);}
    @Override public BlockEntity newBlockEntity(BlockPos pos,BlockState state){return new Node(pos,state);}
    @Override public void onPlace(BlockState s,Level l,BlockPos pos,BlockState before,boolean moving){
        if (!before.is(this)) update(s,l,pos);
    }
    @Override public void neighborChanged(BlockState s,Level l,BlockPos pos,Block block,BlockPos from,boolean moving){
        update(s,l,pos);
    }
    private void update(BlockState s,Level l,BlockPos pos){
        if (l.isClientSide) return;
        boolean powered=l.hasNeighborSignal(pos);
        if (s.getValue(POWERED)!=powered) l.setBlockAndUpdate(pos,s.setValue(POWERED,powered));
    }
    @Override public InteractionResult use(BlockState state,Level l,BlockPos pos,Player p,InteractionHand hand,BlockHitResult hit){
        if (!p.getItemInHand(hand).isEmpty()) return InteractionResult.PASS;
        if (!l.isClientSide) p.displayClientMessage(Component.translatable(
                state.getValue(POWERED)?"siege.jammer.on":"siege.jammer.off",RANGE),true);
        return InteractionResult.sidedSuccess(l.isClientSide);
    }
    static int interference(ServerLevel l,Vec3 pos){
        Set<BlockPos> loaded=nodes.get(l);
        if (loaded==null) return 0;
        double distance=RANGE+FADE;
        for(BlockPos b:loaded){
            if (!b.closerToCenterThan(pos,distance) || !l.hasChunkAt(b)) continue;
            BlockState s=l.getBlockState(b);
            if(s.is(BLOCK.get()) && s.getValue(POWERED)) distance=pos.distanceTo(Vec3.atCenterOf(b));
        }
        return Math.min(100,(int)((RANGE+FADE-distance)*100/FADE));
    }
    static final class Node extends BlockEntity {
        Node(BlockPos pos,BlockState state){super(TYPE.get(),pos,state);}
        @Override public void onLoad(){
            super.onLoad();
            if(level instanceof ServerLevel l) nodes.computeIfAbsent(l,k->new HashSet<>()).add(worldPosition);
        }
        private void detach(){
            if(level instanceof ServerLevel l && nodes.containsKey(l)) nodes.get(l).remove(worldPosition);
        }
        @Override public void setRemoved(){detach();super.setRemoved();}
        @Override public void onChunkUnloaded(){detach();super.onChunkUnloaded();}
    }
}
