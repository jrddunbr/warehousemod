package org.ja4.warehousemod;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockSetType;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.jspecify.annotations.Nullable;

final class PersonnelDoorBlock extends DoorBlock {
    private static final VoxelShape CENTER_X = box(7, 0, 0, 9, 16, 16);
    private static final VoxelShape CENTER_Z = box(0, 0, 7, 16, 16, 9);

    PersonnelDoorBlock(Properties properties) { super(BlockSetType.COPPER, properties); }

    @Override
    protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        if (state.getValue(OPEN)) return super.getShape(state, level, pos, context);
        return state.getValue(FACING).getAxis() == Direction.Axis.X ? CENTER_X : CENTER_Z;
    }

    @Override
    public @Nullable BlockState getStateForPlacement(BlockPlaceContext context) {
        BlockState state = super.getStateForPlacement(context);
        if (state == null) return null;

        BlockPos pos = context.getClickedPos();
        Direction.Axis normal;
        if (isJamb(context.getLevel().getBlockState(pos.west()), Direction.Axis.Z, 0)
            && isJamb(context.getLevel().getBlockState(pos.east()), Direction.Axis.Z, 2)) {
            normal = Direction.Axis.Z;
        } else if (isJamb(context.getLevel().getBlockState(pos.north()), Direction.Axis.X, 0)
            && isJamb(context.getLevel().getBlockState(pos.south()), Direction.Axis.X, 2)) {
            normal = Direction.Axis.X;
        } else {
            return state;
        }
        if (state.getValue(FACING).getAxis() == normal || context.getPlayer() == null) return state;
        for (Direction facing : context.getNearestLookingDirections()) {
            if (facing.getAxis() == normal) return state.setValue(FACING, facing);
        }
        return state;
    }

    private static boolean isJamb(BlockState state, Direction.Axis normal, int column) {
        return state.is(WarehouseMod.BAY.get()) && state.getValue(BayBlock.KIND) == BayBlock.Kind.PERSONNEL
            && state.getValue(BlockStateProperties.AXIS) == normal && state.getValue(BayBlock.COLUMN) == column
            && state.getValue(BayBlock.ROW) == 0;
    }
}
