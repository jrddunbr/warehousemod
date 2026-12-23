package org.ja4.warehousemod;

import java.util.Map;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.world.level.material.PushReaction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.ScheduledTickAccess;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.RotatedPillarBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

final class BeamBlock extends RotatedPillarBlock {
    static final Map<Direction, BooleanProperty> BOLTED = Map.of(
        Direction.DOWN, BlockStateProperties.DOWN, Direction.UP, BlockStateProperties.UP,
        Direction.NORTH, BlockStateProperties.NORTH, Direction.SOUTH, BlockStateProperties.SOUTH,
        Direction.WEST, BlockStateProperties.WEST, Direction.EAST, BlockStateProperties.EAST);
    private static final VoxelShape VERTICAL = Shapes.or(Block.box(3, 0, 3, 5, 16, 13),
        Block.box(11, 0, 3, 13, 16, 13), Block.box(5, 0, 7, 11, 16, 9));
    private static final VoxelShape EAST_WEST = Shapes.or(Block.box(0, 3, 3, 16, 5, 13),
        Block.box(0, 11, 3, 16, 13, 13), Block.box(0, 5, 7, 16, 11, 9));
    private static final VoxelShape NORTH_SOUTH = Shapes.or(Block.box(3, 3, 0, 13, 5, 16),
        Block.box(3, 11, 0, 13, 13, 16), Block.box(7, 5, 0, 9, 11, 16));

    BeamBlock(Properties properties) {
        super(properties.pushReaction(PushReaction.IMMOVEABLE));
        BlockState state = defaultBlockState();
        for (BooleanProperty connection : BOLTED.values()) state = state.setValue(connection, false);
        registerDefaultState(state);
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        super.createBlockStateDefinition(builder);
        for (BooleanProperty connection : BOLTED.values()) builder.add(connection);
    }

    @Override
    public BlockState getStateForPlacement(BlockPlaceContext context) {
        return defaultBlockState().setValue(AXIS, context.getClickedFace().getAxis());
    }

    @Override
    protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        VoxelShape shape = switch (state.getValue(AXIS)) {
            case X -> EAST_WEST;
            case Y -> VERTICAL;
            case Z -> NORTH_SOUTH;
        };
        for (Direction side : Direction.values()) {
            if (!state.getValue(BOLTED.get(side))) continue;
            shape = Shapes.or(shape, switch (side) {
                case DOWN -> box(5, 0, 5, 11, 5, 11);
                case UP -> box(5, 11, 5, 11, 16, 11);
                case NORTH -> box(5, 5, 0, 11, 11, 5);
                case SOUTH -> box(5, 5, 11, 11, 11, 16);
                case WEST -> box(0, 5, 5, 5, 11, 11);
                case EAST -> box(11, 5, 5, 16, 11, 11);
            });
        }
        return shape;
    }

    @Override
    protected VoxelShape getBlockSupportShape(BlockState state, BlockGetter level, BlockPos pos) {
        // A horizontal sill can carry an ordinary vanilla door in a personnel surround.
        if (state.getValue(AXIS) != Direction.Axis.Y || connects(state, Direction.EAST)
            || connects(state, Direction.WEST) || connects(state, Direction.NORTH) || connects(state, Direction.SOUTH)) {
            return box(0, 15, 0, 16, 16, 16);
        }
        return getShape(state, level, pos, CollisionContext.empty());
    }

    @Override
    protected BlockState updateShape(BlockState state, LevelReader level, ScheduledTickAccess ticks, BlockPos pos,
            Direction side, BlockPos neighborPos, BlockState neighbor, RandomSource random) {
        return !neighbor.is(this) && state.getValue(BOLTED.get(side)) ? state.setValue(BOLTED.get(side), false) : state;
    }

    @Override
    protected void affectNeighborsAfterRemoval(BlockState state, ServerLevel level, BlockPos pos, boolean moved) {
        BayBlock.frameChanged(level, pos);
    }

    static boolean connects(BlockState state, Direction side) {
        return state.is(WarehouseMod.BEAM.get()) && state.getValue(BOLTED.get(side));
    }

    static final class Wrench extends Item {
        Wrench(Properties properties) { super(properties); }

        @Override
        public boolean doesSneakBypassUse(ItemStack stack, LevelReader level, BlockPos pos, Player player) {
            BlockState state = level.getBlockState(pos);
            return state.is(WarehouseMod.MARKING.get()) || state.is(WarehouseMod.PALLET_BLOCK.get())
                || state.is(WarehouseMod.RACK.get());
        }

        @Override
        public InteractionResult useOn(UseOnContext context) {
            var level = context.getLevel();
            var pos = context.getClickedPos();
            BlockState state = level.getBlockState(pos);
            if (!state.is(WarehouseMod.BEAM.get())) return InteractionResult.PASS;
            Player player = context.getPlayer();
            if (player == null) return InteractionResult.PASS;
            Direction side = jointSide(context);
            if (side == null) return InteractionResult.PASS;
            BlockPos neighbor = pos.relative(side);
            BlockState other = level.getBlockState(neighbor);
            if (!player.mayUseItemAt(neighbor, side, context.getItemInHand())) return InteractionResult.FAIL;
            if (level instanceof ServerLevel server && !player.mayInteract(server, neighbor)) return InteractionResult.FAIL;
            boolean wasBolted = connects(state, side) && connects(other, side.getOpposite());
            if (wasBolted && !player.isShiftKeyDown()) return InteractionResult.SUCCESS;
            if (!(level instanceof ServerLevel server)) return InteractionResult.SUCCESS;
            if (!wasBolted && !player.isCreative()) {
                ItemStack bolts = ItemStack.EMPTY;
                for (int index = 0; index < player.getInventory().getContainerSize(); index++) {
                    ItemStack stack = player.getInventory().getItem(index);
                    if (stack.is(WarehouseMod.BOLT.get())) {
                        bolts = stack;
                        break;
                    }
                }
                if (bolts.isEmpty()) {
                    WarehouseMod.overlay(player, Component.translatable("message.warehousemod.needs_bolt"));
                    return InteractionResult.FAIL;
                }
                bolts.shrink(1);
            }
            level.setBlock(pos, state.setValue(BOLTED.get(side), !wasBolted), UPDATE_ALL);
            level.setBlock(neighbor, other.setValue(BOLTED.get(side.getOpposite()), !wasBolted), UPDATE_ALL);
            if (wasBolted) {
                if (!player.isCreative()) player.getInventory().placeItemBackInInventory(new ItemStack(WarehouseMod.BOLT.get()), net.minecraft.util.Prediction.SERVER_ONLY);
                BayBlock.frameChanged(server, pos);
            }
            return InteractionResult.SUCCESS;
        }

        private Direction jointSide(UseOnContext context) {
            BlockPos pos = context.getClickedPos();
            var level = context.getLevel();
            Direction face = context.getClickedFace();
            BlockPos direct = pos.relative(face);
            if (level.isLoaded(direct) && level.getBlockState(direct).is(WarehouseMod.BEAM.get())) return face;

            var hit = context.getClickLocation();
            Direction selected = null;
            double closest = 0.39;
            for (Direction side : Direction.values()) {
                BlockPos neighbor = pos.relative(side);
                if (!level.isLoaded(neighbor) || !level.getBlockState(neighbor).is(WarehouseMod.BEAM.get())) continue;
                double offset = switch (side.getAxis()) {
                    case X -> hit.x - pos.getX();
                    case Y -> hit.y - pos.getY();
                    case Z -> hit.z - pos.getZ();
                };
                double distance = side.getAxisDirection() == Direction.AxisDirection.POSITIVE ? 1 - offset : offset;
                if (distance < closest) {
                    closest = distance;
                    selected = side;
                }
            }
            return selected;
        }
    }
}
