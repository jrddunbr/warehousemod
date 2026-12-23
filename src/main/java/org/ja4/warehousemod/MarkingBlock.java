package org.ja4.warehousemod;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.component.DataComponents;
import net.minecraft.world.item.component.BlockItemStateProperties;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.util.StringRepresentable;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.item.DyeItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.ScheduledTickAccess;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;

final class MarkingBlock extends Block {
    enum Pattern implements StringRepresentable {
        STRAIGHT, CORNER, JUNCTION, ARROW, CROSSWALK, HAZARD;
        @Override public String getSerializedName() { return name().toLowerCase(java.util.Locale.ROOT); }
    }

    static final EnumProperty<Pattern> PATTERN = EnumProperty.create("pattern", Pattern.class);
    static final EnumProperty<DyeColor> COLOR = EnumProperty.create("color", DyeColor.class);
    private static final VoxelShape SHAPE = box(0, 0, 0, 16, 1, 16);

    MarkingBlock(Properties properties) {
        super(properties);
        registerDefaultState(defaultBlockState().setValue(PATTERN, Pattern.STRAIGHT).setValue(COLOR, DyeColor.YELLOW)
            .setValue(BlockStateProperties.HORIZONTAL_FACING, Direction.NORTH));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(PATTERN, COLOR, BlockStateProperties.HORIZONTAL_FACING);
    }

    @Override
    protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return SHAPE;
    }

    @Override
    protected BlockState updateShape(BlockState state, LevelReader level, ScheduledTickAccess ticks, BlockPos pos,
            Direction side, BlockPos neighbor, BlockState other, RandomSource random) {
        return side == Direction.DOWN && !supports(level, pos) ? Blocks.AIR.defaultBlockState() : state;
    }

    private static boolean supports(LevelReader level, BlockPos pos) {
        return level.getBlockState(pos.below()).isFaceSturdy(level, pos.below(), Direction.UP);
    }

    @Override
    protected ItemStack getCloneItemStack(LevelReader level, BlockPos pos, BlockState state, boolean data) {
        ItemStack stack = new ItemStack(WarehouseMod.catalogItem("marking_" + state.getValue(PATTERN).getSerializedName()));
        stack.set(DataComponents.BLOCK_STATE, BlockItemStateProperties.EMPTY.with(COLOR, state));
        return stack;
    }

    @Override
    protected InteractionResult useItemOn(ItemStack stack, BlockState state, Level level, BlockPos pos, Player player,
            InteractionHand hand, BlockHitResult hit) {
        DyeColor dye = stack.getItem() instanceof DyeItem ? DyeColor.getColor(stack) : null;
        if (dye != null && state.getValue(COLOR) != dye) {
            if (!level.isClientSide()) {
                level.setBlock(pos, state.setValue(COLOR, dye), UPDATE_ALL);
                stack.consume(1, player);
            }
            return InteractionResult.SUCCESS;
        }
        if (!stack.is(WarehouseMod.WRENCH.get())) return InteractionResult.PASS;
        if (!level.isClientSide()) {
            if (player.isShiftKeyDown()) {
                Pattern current = state.getValue(PATTERN);
                level.setBlock(pos, state.setValue(PATTERN, Pattern.values()[(current.ordinal() + 1) % Pattern.values().length]), UPDATE_ALL);
            } else {
                var facing = BlockStateProperties.HORIZONTAL_FACING;
                level.setBlock(pos, state.setValue(facing, state.getValue(facing).getClockWise()), UPDATE_ALL);
            }
        }
        return InteractionResult.SUCCESS;
    }

    static final class MarkingItem extends Item {
        private final Pattern pattern;
        MarkingItem(Properties properties, Pattern pattern) { super(properties); this.pattern = pattern; }

        @Override
        public InteractionResult use(Level level, Player player, InteractionHand hand) {
            if (!player.isShiftKeyDown()) return InteractionResult.PASS;
            Pattern next = Pattern.values()[(pattern.ordinal() + 1) % Pattern.values().length];
            ItemStack old = player.getItemInHand(hand);
            ItemStack replacement = new ItemStack(WarehouseMod.catalogItem("marking_" + next.getSerializedName()), old.getCount());
            replacement.applyComponents(old.getComponentsPatch());
            if (!level.isClientSide()) WarehouseMod.overlay(player, replacement.getHoverName());
            return InteractionResult.SUCCESS.heldItemTransformedTo(replacement);
        }

        @Override
        public InteractionResult useOn(UseOnContext context) {
            Level level = context.getLevel();
            BlockPos pos = context.getClickedPos().relative(context.getClickedFace());
            Player player = context.getPlayer();
            if (player == null || !level.getWorldBorder().isWithinBounds(pos) || level.isOutsideBuildHeight(pos)
                || !level.getBlockState(pos).canBeReplaced() || !supports(level, pos)) return InteractionResult.FAIL;
            BlockState state = context.getItemInHand().getOrDefault(DataComponents.BLOCK_STATE, BlockItemStateProperties.EMPTY)
                .apply(WarehouseMod.MARKING.get().defaultBlockState()).setValue(PATTERN, pattern)
                .setValue(BlockStateProperties.HORIZONTAL_FACING, context.getHorizontalDirection());
            if (level instanceof ServerLevel && level.setBlock(pos, state, UPDATE_ALL)) {
                context.getItemInHand().consume(1, player);
            }
            return InteractionResult.SUCCESS;
        }
    }
}
