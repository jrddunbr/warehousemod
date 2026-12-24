package org.ja4.warehousemod;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.RandomSource;
import net.minecraft.util.StringRepresentable;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.ScheduledTickAccess;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.SupportType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.jspecify.annotations.Nullable;

final class HighBayLight extends Block {
    private static final EnumProperty<Mount> MOUNT = EnumProperty.create("mount", Mount.class);

    enum Mount implements StringRepresentable {
        FLUSH("flush", 0), BEAM("beam", 3), SLAB("slab", 8), ROOF("roof", 13);

        private final String name;
        private final int offset;
        private final VoxelShape fixture;

        Mount(String name, int offset) {
            this.name = name;
            this.offset = offset;
            fixture = Shapes.or(box(1, 4, 3, 15, 7, 13), box(6, 7, 6, 10, 16 + offset, 10));
        }

        @Override public String getSerializedName() { return name; }
    }

    HighBayLight(Properties properties) {
        super(properties);
        registerDefaultState(defaultBlockState().setValue(MOUNT, Mount.FLUSH));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(MOUNT);
    }

    @Override
    public @Nullable BlockState getStateForPlacement(BlockPlaceContext context) {
        Mount mount = mounting(context.getLevel(), context.getClickedPos());
        return mount == null ? null : defaultBlockState().setValue(MOUNT, mount);
    }

    @Override
    protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return state.getValue(MOUNT).fixture;
    }

    @Override
    protected boolean canSurvive(BlockState state, LevelReader level, BlockPos pos) {
        return mounting(level, pos) != null;
    }

    private static @Nullable Mount mounting(LevelReader level, BlockPos pos) {
        BlockPos ceiling = pos.above();
        BlockState support = level.getBlockState(ceiling);
        if (support.isFaceSturdy(level, ceiling, Direction.DOWN, SupportType.CENTER)) return Mount.FLUSH;

        // The hanging point needs a solid two-pixel square at the center of the block above.
        double underside = Double.POSITIVE_INFINITY;
        for (AABB box : support.getCollisionShape(level, ceiling).toAabbs()) {
            if (box.minX <= 7 / 16.0 && box.maxX >= 9 / 16.0 && box.minZ <= 7 / 16.0 && box.maxZ >= 9 / 16.0) {
                underside = Math.min(underside, box.minY);
            }
        }
        for (Mount mount : Mount.values()) {
            if (underside == mount.offset / 16.0) return mount;
        }
        return null;
    }

    @Override
    protected BlockState updateShape(BlockState state, LevelReader level, ScheduledTickAccess ticks, BlockPos pos,
            Direction side, BlockPos neighbor, BlockState other, RandomSource random) {
        if (side != Direction.UP) return state;
        Mount mount = mounting(level, pos);
        return mount == null ? Blocks.AIR.defaultBlockState() : state.setValue(MOUNT, mount);
    }
}
