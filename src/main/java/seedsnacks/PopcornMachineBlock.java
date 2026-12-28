package seedsnacks;

import com.mojang.serialization.MapCodec;
import net.minecraft.core.BlockPos;
import net.minecraft.world.Containers;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.AbstractFurnaceBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityTicker;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

/** 沿用熔炉的朝向、点亮状态、右键交互及比较器输出。 */
public final class PopcornMachineBlock extends AbstractFurnaceBlock {
    private static final MapCodec<PopcornMachineBlock> CODEC = simpleCodec(PopcornMachineBlock::new);
    private static final VoxelShape SHAPE = Shapes.or(
            Block.box(0.5, 0, 0.5, 15.5, 4, 15.5),
            Block.box(1, 4, 1, 15, 12, 15),
            Block.box(0, 12, 0, 16, 16, 16));

    public PopcornMachineBlock(Properties properties) {
        super(properties);
    }

    @Override
    protected MapCodec<PopcornMachineBlock> codec() {
        return CODEC;
    }

    @Override
    protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return SHAPE;
    }

    @Override
    public PopcornMachineBlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return new PopcornMachineBlockEntity(pos, state);
    }

    @Override
    protected void openContainer(Level level, BlockPos pos, Player player) {
        if (level.getBlockEntity(pos) instanceof PopcornMachineBlockEntity machine) {
            player.openMenu(machine);
        }
    }

    @Override
    public <T extends BlockEntity> BlockEntityTicker<T> getTicker(Level level, BlockState state, BlockEntityType<T> type) {
        return level.isClientSide ? null : createTickerHelper(type, SeedSnacks.MACHINE_ENTITY.get(),
                PopcornMachineBlockEntity::serverTick);
    }

    @Override
    protected void onRemove(BlockState state, Level level, BlockPos pos, BlockState next, boolean moved) {
        if (!level.isClientSide && !next.is(this)
                && level.getBlockEntity(pos) instanceof PopcornMachineBlockEntity machine) {
            machine.dropBatch(level);
            Containers.dropContentsOnDestroy(state, next, level, pos);
        }
        super.onRemove(state, level, pos, next, moved);
    }
}
