package org.ja4.warehousemod;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.component.DataComponents;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;

final class FramePlanner extends Item {
    FramePlanner(Properties properties) { super(properties); }

    @Override
    public InteractionResult use(Level level, Player player, InteractionHand hand) {
        return toggleMode(level, player, player.getItemInHand(hand));
    }

    @Override
    public InteractionResult useOn(UseOnContext context) {
        Level level = context.getLevel();
        Player player = context.getPlayer();
        if (player == null) return InteractionResult.PASS;
        ItemStack planner = context.getItemInHand();
        if (player.isShiftKeyDown()) return toggleMode(level, player, planner);
        if (!(level instanceof ServerLevel server)) return InteractionResult.SUCCESS;

        // Use a kit in the other hand when there is one. Its type also sets the plane.
        ItemStack offered = player.getItemInHand(context.getHand() == InteractionHand.MAIN_HAND ? InteractionHand.OFF_HAND : InteractionHand.MAIN_HAND);
        BayBlock.Kit kit = offered.getItem() instanceof BayBlock.Kit panel ? panel : null;
        Direction face = context.getClickedFace();
        BayBlock.Geometry bay = target(level, context.getClickedPos(), face, context.getHorizontalDirection(), planner, kit);
        boolean grounded = bay.grounded(level);
        List<BlockPos> frame = bay.frame(grounded);
        int edges = grounded ? frame.size() - 1 : frame.size();
        Map<BlockPos, BlockState> newBeams = new LinkedHashMap<>();
        Map<BlockPos, BlockState> joints = new LinkedHashMap<>();
        for (int index = 0; index < frame.size(); index++) {
            BlockPos pos = frame.get(index);
            if (!BayBlock.canPlaceAt(server, player, face, planner, pos)) return fail(player, "planner_blocked", pos.toShortString());

            BlockState state = level.getBlockState(pos);
            if (!state.is(WarehouseMod.BEAM.get())) {
                if (!state.canBeReplaced() || !BayBlock.clearOfEntities(server, pos)) return fail(player, "planner_blocked", pos.toShortString());
                int adjacent = index == edges ? index - 1 : (index + 1) % frame.size();
                Direction edge = BayBlock.Geometry.edgeDirection(pos, frame.get(adjacent));
                state = WarehouseMod.BEAM.get().defaultBlockState().setValue(BlockStateProperties.AXIS, edge.getAxis());
                newBeams.put(pos, state);
            }
            joints.put(pos, state);
        }

        if (kit != null && !kit.canPlace(server, player, face, offered, bay)) return fail(player, "planner_panel_blocked");

        int bolts = 0;
        for (int index = 0; index < edges; index++) {
            BlockPos from = frame.get(index);
            BlockPos to = frame.get((index + 1) % frame.size());
            Direction edge = BayBlock.Geometry.edgeDirection(from, to);
            BlockState a = joints.get(from);
            BlockState b = joints.get(to);
            if (BeamBlock.connects(a, edge) && BeamBlock.connects(b, edge.getOpposite())) continue;
            bolts++;
            joints.put(from, a.setValue(BeamBlock.BOLTED.get(edge), true));
            joints.put(to, b.setValue(BeamBlock.BOLTED.get(edge.getOpposite()), true));
        }

        Inventory inventory = player.getInventory();
        Item beamItem = WarehouseMod.BEAM.asItem();
        Item boltItem = WarehouseMod.BOLT.get();
        if (!player.isCreative() && (count(inventory, beamItem) < newBeams.size() || count(inventory, boltItem) < bolts)) {
            return fail(player, "planner_materials", newBeams.size(), bolts);
        }

        // Every beam must be in place before setting joints, since beams clear connections to missing neighbors.
        newBeams.forEach((pos, state) -> server.setBlock(pos, state, Block.UPDATE_ALL));
        joints.forEach((pos, state) -> server.setBlock(pos, state, Block.UPDATE_ALL));
        if (!player.isCreative()) {
            consume(inventory, beamItem, newBeams.size());
            consume(inventory, boltItem, bolts);
        }
        if (kit != null) {
            kit.place(server, bay);
            offered.consume(1, player);
        }
        WarehouseMod.overlay(player, Component.translatable("message.warehousemod.planner_built", newBeams.size(), bolts));
        return InteractionResult.SUCCESS;
    }

    static BayBlock.Geometry target(Level level, BlockPos hit, Direction face, Direction facing, ItemStack planner, BayBlock.Kit kit) {
        boolean flat = kit != null ? kit.kind().horizontal : horizontal(planner);
        BlockState clicked = level.getBlockState(hit);
        boolean beam = clicked.is(WarehouseMod.BEAM.get());
        if (!flat && (beam ? clicked.getValue(BlockStateProperties.AXIS) == Direction.Axis.Y : face == Direction.UP)) {
            BayBlock.Geometry grounded = geometry(beam ? hit.below() : hit, facing, false);
            if (grounded.grounded(level)) return grounded;
        }
        return geometry(beam ? hit : hit.relative(face), facing, flat);
    }

    private static BayBlock.Geometry geometry(BlockPos corner, Direction facing, boolean flat) {
        Direction across = facing.getClockWise();
        Direction up = flat ? facing : Direction.UP;
        Direction.Axis normal = flat ? Direction.Axis.Y : facing.getAxis();
        BlockPos opposite = corner.relative(across, 4).relative(up, 4);
        BlockPos min = new BlockPos(Math.min(corner.getX(), opposite.getX()), Math.min(corner.getY(), opposite.getY()),
            Math.min(corner.getZ(), opposite.getZ()));
        Direction column = normal == Direction.Axis.X ? Direction.SOUTH : Direction.EAST;
        Direction row = flat ? Direction.SOUTH : Direction.UP;
        return new BayBlock.Geometry(min.relative(column).relative(row), normal);
    }

    private static boolean horizontal(ItemStack planner) {
        return planner.getOrDefault(DataComponents.CUSTOM_DATA, CustomData.EMPTY).copyTag().getBooleanOr("Horizontal", false);
    }

    private InteractionResult toggleMode(Level level, Player player, ItemStack planner) {
        if (!player.isShiftKeyDown()) return InteractionResult.PASS;
        if (!level.isClientSide()) {
            boolean flat = !horizontal(planner);
            CompoundTag data = planner.getOrDefault(DataComponents.CUSTOM_DATA, CustomData.EMPTY).copyTag();
            data.putBoolean("Horizontal", flat);
            planner.set(DataComponents.CUSTOM_DATA, CustomData.of(data));
            WarehouseMod.overlay(player, Component.translatable(flat ? "message.warehousemod.planner_flat" : "message.warehousemod.planner_wall"));
        }
        return InteractionResult.SUCCESS;
    }

    private static int count(Inventory inventory, Item item) {
        int amount = 0;
        for (int index = 0; index < inventory.getContainerSize(); index++) {
            ItemStack stack = inventory.getItem(index);
            if (stack.is(item)) amount += stack.getCount();
        }
        return amount;
    }

    private static void consume(Inventory inventory, Item item, int amount) {
        for (int index = 0; amount > 0 && index < inventory.getContainerSize(); index++) {
            ItemStack stack = inventory.getItem(index);
            if (stack.is(item)) amount -= inventory.removeItem(index, Math.min(amount, stack.getCount())).getCount();
        }
    }

    private static InteractionResult fail(Player player, String key, Object... args) {
        WarehouseMod.overlay(player, Component.translatable("message.warehousemod." + key, args));
        return InteractionResult.FAIL;
    }
}
