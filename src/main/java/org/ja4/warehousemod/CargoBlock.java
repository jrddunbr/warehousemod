package org.ja4.warehousemod;

import java.util.List;
import java.util.ArrayList;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.NonNullList;
import net.minecraft.core.UUIDUtil;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.TagKey;
import net.minecraft.util.StringRepresentable;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.SimpleMenuProvider;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.MenuType;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.item.component.ItemContainerContents;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityTicker;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.world.level.material.PushReaction;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

final class CargoBlock extends Block implements EntityBlock {
    static final EnumProperty<Load> LOAD = EnumProperty.create("load", Load.class);
    static final IntegerProperty SECTION = IntegerProperty.create("section", 0, 4);
    static final EnumProperty<Column> COLUMN = EnumProperty.create("column", Column.class);
    enum Column implements StringRepresentable {
        LEGACY, LEFT, CENTER, RIGHT;
        @Override public String getSerializedName() { return name().toLowerCase(java.util.Locale.ROOT); }
    }
    static final TagKey<Item> BULK = TagKey.create(Registries.ITEM, WarehouseMod.id("bulk_materials"));
    private static final VoxelShape SLATS = box(0, 0, 0, 16, 2, 16);
    private static final VoxelShape POSTS = Shapes.or(box(0, 0, 0, 2, 16, 2), box(14, 0, 0, 16, 16, 2),
        box(0, 0, 14, 2, 16, 16), box(14, 0, 14, 16, 16, 16));
    private final boolean rack;

    enum Load implements StringRepresentable {
        NONE(0), EMPTY(0), CRATE(9), BUNDLE(4);

        final int slots;
        Load(int slots) { this.slots = slots; }
        @Override public String getSerializedName() { return name().toLowerCase(java.util.Locale.ROOT); }

        static Load of(ItemStack pallet) {
            if (pallet.isEmpty()) return NONE;
            return switch (pallet.getOrDefault(DataComponents.CUSTOM_DATA, CustomData.EMPTY).copyTag().getStringOr("Package", "")) {
                case "crate" -> CRATE;
                case "bundle" -> BUNDLE;
                default -> EMPTY;
            };
        }
    }

    CargoBlock(Properties properties, boolean rack) {
        super(properties.noLootTable().pushReaction(PushReaction.IMMOVEABLE));
        this.rack = rack;
        registerDefaultState(defaultBlockState().setValue(SECTION, 0).setValue(LOAD, rack ? Load.NONE : Load.EMPTY)
            .setValue(COLUMN, Column.LEGACY).setValue(BlockStateProperties.HORIZONTAL_FACING, Direction.NORTH));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(SECTION, LOAD, COLUMN, BlockStateProperties.HORIZONTAL_FACING);
    }

    @Override
    public BlockEntity newBlockEntity(BlockPos pos, BlockState state) { return new Storage(pos, state); }

    @Override
    public <T extends BlockEntity> BlockEntityTicker<T> getTicker(Level level, BlockState state, BlockEntityType<T> type) {
        return rack && level instanceof ServerLevel && type == WarehouseMod.CARGO_ENTITY.get()
            ? (world, pos, block, entity) -> ((Storage) entity).checkRack((ServerLevel) world) : null;
    }

    @Override
    protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        Load load = state.getValue(LOAD);
        Column column = state.getValue(COLUMN);
        boolean wide = rack && column != Column.LEGACY;
        VoxelShape pallet = load == Load.NONE ? Shapes.empty() : (wide ? box(0, 1, 0, 16, 3, 16) : SLATS);
        VoxelShape cargo = switch (load) {
            case CRATE -> Shapes.or(pallet, box(2, wide ? 3 : 2, 2, 14, 12, 14));
            case BUNDLE -> Shapes.or(pallet, box(1, wide ? 3 : 2, 2, 15, 10, 14));
            default -> pallet;
        };
        if (!rack) return cargo;
        if (!wide) return state.getValue(SECTION) % 2 == 0 ? Shapes.or(POSTS, SLATS, cargo) : POSTS;
        VoxelShape shelf = Shapes.or(box(0, 0, 0, 16, 1, 16), cargo);
        if (column == Column.CENTER) return shelf;
        Direction outside = state.getValue(BlockStateProperties.HORIZONTAL_FACING).getClockWise();
        if (column == Column.LEFT) outside = outside.getOpposite();
        VoxelShape uprights = switch (outside) {
            case WEST -> Shapes.or(box(0, 0, 0, 1, 16, 2), box(0, 0, 14, 1, 16, 16));
            case EAST -> Shapes.or(box(15, 0, 0, 16, 16, 2), box(15, 0, 14, 16, 16, 16));
            case NORTH -> Shapes.or(box(0, 0, 0, 2, 16, 1), box(14, 0, 0, 16, 16, 1));
            default -> Shapes.or(box(0, 0, 15, 2, 16, 16), box(14, 0, 15, 16, 16, 16));
        };
        return Shapes.or(shelf, uprights);
    }

    @Override
    protected InteractionResult useItemOn(ItemStack stack, BlockState state, Level level, BlockPos pos, Player player,
            InteractionHand hand, BlockHitResult hit) {
        if (rack && stack.getItem() instanceof RackItem) return InteractionResult.PASS;
        if (!(stack.is(WarehouseMod.CRATE.get()) || stack.is(WarehouseMod.STRAPS.get()) || stack.is(WarehouseMod.WRENCH.get())
            || rack && stack.is(WarehouseMod.PALLET.get()))) return InteractionResult.TRY_WITH_EMPTY_HAND;
        if (level instanceof ServerLevel server) {
            Storage storage = storage(server, pos);
            if (storage == null) return InteractionResult.FAIL;
            if (stack.is(WarehouseMod.PALLET.get()) && storage.available()) {
                storage.setPallet(stack.copyWithCount(1));
                stack.consume(1, player);
                return InteractionResult.SUCCESS;
            }
            if (storage.viewer != null || storage.pallet.isEmpty()) return InteractionResult.FAIL;
            Load load = Load.of(storage.pallet);
            if (load == Load.EMPTY && !stack.is(WarehouseMod.WRENCH.get())) {
                Load packageType = stack.is(WarehouseMod.CRATE.get()) ? Load.CRATE : Load.BUNDLE;
                ItemStack pallet = storage.pallet.copy();
                CompoundTag data = new CompoundTag();
                data.putString("Package", packageType.getSerializedName());
                pallet.set(DataComponents.CUSTOM_DATA, CustomData.of(data));
                storage.setPallet(pallet);
                stack.consume(1, player);
                return InteractionResult.SUCCESS;
            }
            if (player.isShiftKeyDown() && stack.is(WarehouseMod.WRENCH.get()) && load.slots > 0
                && storage.pallet.getOrDefault(DataComponents.CONTAINER, ItemContainerContents.EMPTY).equals(ItemContainerContents.EMPTY)) {
                storage.setPallet(new ItemStack(WarehouseMod.PALLET.get()));
                player.getInventory().placeItemBackInInventory(new ItemStack(
                    load == Load.CRATE ? WarehouseMod.CRATE.get() : WarehouseMod.STRAPS.get()), net.minecraft.util.Prediction.SERVER_ONLY);
            }
        }
        return InteractionResult.SUCCESS;
    }

    @Override
    protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit) {
        if (level instanceof ServerLevel server && player instanceof ServerPlayer operator) {
            Storage storage = storage(server, pos);
            if (storage != null) storage.open(operator);
        }
        return InteractionResult.SUCCESS;
    }

    @Override
    protected ItemStack getCloneItemStack(LevelReader world, BlockPos pos, BlockState state, boolean data) {
        return new ItemStack(rack ? WarehouseMod.catalogItem("rack") : WarehouseMod.PALLET.get());
    }

    @Override
    public BlockState playerWillDestroy(Level level, BlockPos pos, BlockState state, Player player) {
        if (!rack && player.isCreative() && level.getBlockEntity(pos) instanceof Storage storage
            && Load.of(storage.pallet) == Load.EMPTY) storage.pallet = ItemStack.EMPTY;
        return super.playerWillDestroy(level, pos, state, player);
    }

    static Storage storage(ServerLevel level, BlockPos pos) {
        if (!level.isLoaded(pos) || !(level.getBlockEntity(pos) instanceof Storage part)) return null;
        if (part.shelf()) return part;
        return level.getBlockEntity(pos.below()) instanceof Storage shelf && part.sameRack(shelf) ? shelf : null;
    }

    static boolean putOnFloor(ServerLevel level, BlockPos pos, ItemStack pallet) {
        if (!level.isLoaded(pos) || !level.isLoaded(pos.below()) || !level.getWorldBorder().isWithinBounds(pos)
            || level.isOutsideBuildHeight(pos) || !level.getBlockState(pos).canBeReplaced()
            || !level.getBlockState(pos.below()).isFaceSturdy(level, pos.below(), Direction.UP)
            || !level.getEntities((net.minecraft.world.entity.Entity) null, new AABB(pos).deflate(0.05), entity -> !entity.isSpectator() && entity.blocksBuilding).isEmpty()) return false;
        level.setBlock(pos, WarehouseMod.PALLET_BLOCK.get().defaultBlockState(), UPDATE_ALL);
        if (!(level.getBlockEntity(pos) instanceof Storage storage)) return false;
        storage.setPallet(pallet);
        return true;
    }

    static final class PalletItem extends BlockItem {
        PalletItem(Properties properties) { super(WarehouseMod.PALLET_BLOCK.get(), properties); }

        @Override
        public void onBlockPlacedBy(net.minecraft.world.item.context.BlockPlaceContext context, Level level, BlockPos pos, BlockState state, Player player, ItemStack stack) {
            if (level instanceof ServerLevel && level.getBlockEntity(pos) instanceof Storage storage) {
                storage.setPallet(stack.copyWithCount(1));
            }
        }

        @Override
        public boolean canFitInsideContainerItems() { return false; }
    }

    static final class RackItem extends Item {
        RackItem(Properties properties) { super(properties); }

        @Override
        public InteractionResult useOn(UseOnContext context) {
            if (!(context.getLevel() instanceof ServerLevel level)) return InteractionResult.SUCCESS;
            Player player = context.getPlayer();
            if (player == null) return InteractionResult.FAIL;
            BlockPos clicked = context.getClickedPos();
            Direction facing = context.getHorizontalDirection().getOpposite();
            Direction across = facing.getClockWise();
            BlockPos center = clicked.relative(context.getClickedFace());
            BlockPos root = center.relative(across.getOpposite());
            Storage support = level.getBlockEntity(clicked) instanceof Storage part && part.rack() && !part.legacy() ? part : null;
            boolean stacked = support != null;
            if (stacked) {
                facing = support.getBlockState().getValue(BlockStateProperties.HORIZONTAL_FACING);
                across = support.across();
                root = support.root().above(3);
                if (!hasRackSupport(level, root, across)) return noRackClearance(player);
            }
            for (BlockPos pos : rackCells(root, across, false)) {
                if (!level.isLoaded(pos) || level.isOutsideBuildHeight(pos) || !level.getWorldBorder().isWithinBounds(pos)
                    || !level.getBlockState(pos).canBeReplaced()
                    || !stacked && pos.getY() == root.getY() && !level.getBlockState(pos.below()).isFaceSturdy(level, pos.below(), Direction.UP)
                    || !player.mayUseItemAt(pos, Direction.UP, context.getItemInHand()) || !player.mayInteract(level, pos)
                    || !level.getEntities((net.minecraft.world.entity.Entity) null, new AABB(pos), entity -> !entity.isSpectator() && entity.blocksBuilding).isEmpty()) {
                    return noRackClearance(player);
                }
            }
            UUID rack = UUID.randomUUID();
            List<Column> columns = List.of(Column.LEFT, Column.CENTER, Column.RIGHT);
            for (int column = 0; column < 3; column++) {
                for (int section = 0; section < 3; section++) {
                    BlockPos pos = root.relative(across, column).above(section);
                    BlockState block = WarehouseMod.RACK.get().defaultBlockState().setValue(SECTION, section)
                        .setValue(COLUMN, columns.get(column)).setValue(BlockStateProperties.HORIZONTAL_FACING, facing);
                    level.setBlock(pos, block, UPDATE_ALL);
                    if (level.getBlockEntity(pos) instanceof Storage storage) {
                        storage.rackId = rack;
                        storage.stacked = stacked && pos.equals(root);
                        storage.setChanged();
                    }
                }
            }
            context.getItemInHand().consume(1, player);
            return InteractionResult.SUCCESS;
        }

        private static InteractionResult noRackClearance(Player player) {
            WarehouseMod.overlay(player, Component.translatable("message.warehousemod.rack_clearance"));
            return InteractionResult.FAIL;
        }
    }

    private static boolean hasRackSupport(ServerLevel level, BlockPos root, Direction across) {
        BlockPos lowerRoot = root.below(3);
        return level.getBlockEntity(lowerRoot) instanceof Storage lower && lower.rack() && !lower.legacy()
            && lower.root().equals(lowerRoot) && lower.across() == across
            && rackCells(lowerRoot, across, false).stream().allMatch(pos ->
                level.isLoaded(pos) && level.getBlockEntity(pos) instanceof Storage part && lower.sameRack(part));
    }

    private static List<BlockPos> rackCells(BlockPos root, Direction across, boolean legacy) {
        List<BlockPos> cells = new ArrayList<>(legacy ? 5 : 9);
        for (int column = 0; column < (legacy ? 1 : 3); column++) {
            for (int row = 0; row < (legacy ? 5 : 3); row++) cells.add(root.relative(across, column).above(row));
        }
        return cells;
    }

    static final class Storage extends BlockEntity {
        private ItemStack pallet = ItemStack.EMPTY;
        private UUID rackId;
        private boolean stacked;
        private ServerPlayer viewer;
        private boolean removing;

        Storage(BlockPos pos, BlockState state) { super(WarehouseMod.CARGO_ENTITY.get(), pos, state); }
        int section() { return getBlockState().getValue(SECTION); }
        boolean legacy() { return getBlockState().getValue(COLUMN) == Column.LEGACY; }
        boolean shelf() { return !legacy() || section() % 2 == 0; }
        Direction across() { return getBlockState().getValue(BlockStateProperties.HORIZONTAL_FACING).getClockWise(); }
        BlockPos root() {
            return worldPosition.below(section()).relative(across().getOpposite(), Math.max(0, getBlockState().getValue(COLUMN).ordinal() - 1));
        }
        boolean available() { return viewer == null && pallet.isEmpty() && !removing && !isRemoved(); }
        boolean rack() { return getBlockState().is(WarehouseMod.RACK.get()); }
        boolean sameRack(Storage part) { return rackId != null && rackId.equals(part.rackId); }

        void setPallet(ItemStack stack) {
            pallet = stack;
            setChanged();
            if (level instanceof ServerLevel server) {
                Load load = Load.of(stack);
                if (getBlockState().getValue(LOAD) != load) {
                    server.setBlock(worldPosition, getBlockState().setValue(LOAD, load), UPDATE_CLIENTS);
                }
            }
        }

        ItemStack take(ServerLevel level) {
            if (viewer != null || removing || pallet.isEmpty() || isRemoved()) return ItemStack.EMPTY;
            ItemStack stack = pallet;
            setPallet(ItemStack.EMPTY);
            if (!rack()) level.setBlock(worldPosition, Blocks.AIR.defaultBlockState(), UPDATE_ALL | UPDATE_SKIP_BLOCK_ENTITY_SIDEEFFECTS);
            return stack;
        }

        void open(ServerPlayer player) {
            Load load = Load.of(pallet);
            if (load.slots == 0 || viewer != null || removing) return;
            player.openMenu(new SimpleMenuProvider((id, inventory, user) -> new PalletMenu(id, inventory, this, load),
                Component.translatable("menu.warehousemod." + load.getSerializedName())));
        }

        void checkRack(ServerLevel level) {
            if (removing || Math.floorMod(level.getGameTime() + worldPosition.asLong(), 20) != 0) return;
            if (rackId == null) {
                level.setBlock(worldPosition, Blocks.AIR.defaultBlockState(), UPDATE_ALL | UPDATE_SKIP_BLOCK_ENTITY_SIDEEFFECTS);
                return;
            }
            BlockPos root = root();
            if (!level.isLoaded(root)) return;
            if (!(level.getBlockEntity(root) instanceof Storage base) || !sameRack(base)) {
                removing = true;
                dropPallet(level);
                level.setBlock(worldPosition, Blocks.AIR.defaultBlockState(), UPDATE_ALL | UPDATE_SKIP_BLOCK_ENTITY_SIDEEFFECTS);
            } else if (root.equals(worldPosition)) {
                if (stacked && rackCells(root.below(3), across(), false).stream().allMatch(level::isLoaded)
                    && !hasRackSupport(level, root, across())) {
                    dismantle(level, worldPosition, true);
                    level.setBlock(worldPosition, Blocks.AIR.defaultBlockState(), UPDATE_ALL | UPDATE_SKIP_BLOCK_ENTITY_SIDEEFFECTS);
                    return;
                }
                for (BlockPos cell : rackCells(root, across(), legacy())) {
                    if (level.isLoaded(cell) && (!(level.getBlockEntity(cell) instanceof Storage member) || !sameRack(member))) {
                        dismantle(level, worldPosition, false);
                        level.setBlock(worldPosition, Blocks.AIR.defaultBlockState(), UPDATE_ALL | UPDATE_SKIP_BLOCK_ENTITY_SIDEEFFECTS);
                        break;
                    }
                }
            }
        }

        private void dropPallet(ServerLevel level) {
            if (viewer != null) viewer.closeContainer();
            if (!pallet.isEmpty() && level.getGameRules().get(net.minecraft.world.level.gamerules.GameRules.BLOCK_DROPS)) {
                popResource(level, worldPosition, pallet);
            }
            pallet = ItemStack.EMPTY;
            setChanged();
        }

        @Override
        public void preRemoveSideEffects(BlockPos pos, BlockState state) {
            if (!(level instanceof ServerLevel server) || removing) return;
            if (!rack()) {
                removing = true;
                dropPallet(server);
                return;
            }
            if (rackId == null) return;
            dismantle(server, pos, true);
        }

        private void dismantle(ServerLevel server, BlockPos pos, boolean dropKit) {
            // Remove the loaded root even when the bay crosses a chunk boundary.
            for (BlockPos partPos : rackCells(root(), across(), legacy())) {
                if (!server.isLoaded(partPos)) continue;
                if (!(server.getBlockEntity(partPos) instanceof Storage part) || !sameRack(part)) continue;
                part.removing = true;
                part.dropPallet(server);
                if (!partPos.equals(pos)) server.setBlock(partPos, Blocks.AIR.defaultBlockState(),
                    UPDATE_ALL | UPDATE_SKIP_BLOCK_ENTITY_SIDEEFFECTS);
            }
            if (dropKit && server.getGameRules().get(net.minecraft.world.level.gamerules.GameRules.BLOCK_DROPS)) {
                popResource(server, pos, new ItemStack(WarehouseMod.catalogItem("rack")));
            }
        }

        @Override
        protected void saveAdditional(ValueOutput output) {
            super.saveAdditional(output);
            if (!pallet.isEmpty()) output.store("Pallet", ItemStack.CODEC, pallet);
            if (rackId != null) output.store("Rack", UUIDUtil.CODEC, rackId);
            if (stacked) output.putBoolean("Stacked", true);
        }

        @Override
        protected void loadAdditional(ValueInput input) {
            super.loadAdditional(input);
            pallet = input.read("Pallet", ItemStack.CODEC).filter(stack -> stack.is(WarehouseMod.PALLET.get()))
                .map(stack -> stack.copyWithCount(1)).orElse(ItemStack.EMPTY);
            rackId = input.read("Rack", UUIDUtil.CODEC).orElse(null);
            stacked = input.getBooleanOr("Stacked", false);
        }
    }

    private static final class PalletMenu extends AbstractContainerMenu {
        private final Storage storage;
        private final SimpleContainer contents = new SimpleContainer(9) {
            @Override public void setChanged() { if (ready) save(); }
        };
        private boolean ready;
        private final ServerPlayer player;

        PalletMenu(int id, Inventory inventory, Storage storage, Load load) {
            super(MenuType.GENERIC_9x1, id);
            this.storage = storage;
            this.player = (ServerPlayer) inventory.player;
            storage.viewer = player;
            NonNullList<ItemStack> stacks = NonNullList.withSize(9, ItemStack.EMPTY);
            storage.pallet.getOrDefault(DataComponents.CONTAINER, ItemContainerContents.EMPTY).copyInto(stacks);
            for (int index = 0; index < 9; index++) {
                contents.setItem(index, stacks.get(index).copy());
                addSlot(new Slot(contents, index, 8 + index * 18, 18) {
                    @Override
                    public boolean mayPlace(ItemStack stack) {
                        if (getContainerSlot() >= load.slots || !safeCargo(stack)) return false;
                        if (load == Load.CRATE) return true;
                        if (!stack.is(BULK)) return false;
                        for (int slot = 0; slot < load.slots; slot++) {
                            ItemStack other = contents.getItem(slot);
                            if (slot != getContainerSlot() && !other.isEmpty() && !ItemStack.isSameItemSameComponents(other, stack)) {
                                return false;
                            }
                        }
                        return true;
                    }
                });
            }
            ready = true;
            addStandardInventorySlots(inventory, 8, 49);
        }

        private static boolean safeCargo(ItemStack stack) {
            return stack.getItem().canFitInsideContainerItems() && !stack.has(DataComponents.CONTAINER)
                && !stack.has(DataComponents.BUNDLE_CONTENTS) && !stack.has(DataComponents.BLOCK_ENTITY_DATA);
        }

        private void save() {
            if (storage.viewer != player || storage.pallet.isEmpty()) return;
            NonNullList<ItemStack> stacks = NonNullList.withSize(9, ItemStack.EMPTY);
            for (int index = 0; index < 9; index++) stacks.set(index, contents.getItem(index).copy());
            storage.pallet.set(DataComponents.CONTAINER, ItemContainerContents.fromItems(stacks));
            storage.setChanged();
        }

        @Override
        public boolean stillValid(Player player) {
            return !storage.isRemoved() && !storage.removing && storage.viewer == player
                && player.isWithinBlockInteractionRange(storage.getBlockPos(), 1);
        }

        @Override
        public ItemStack quickMoveStack(Player player, int index) {
            Slot slot = slots.get(index);
            if (!slot.hasItem()) return ItemStack.EMPTY;
            ItemStack stack = slot.getItem();
            ItemStack original = stack.copy();
            if (index < 9 ? !moveItemStackTo(stack, 9, slots.size(), true) : !moveItemStackTo(stack, 0, 9, false)) {
                return ItemStack.EMPTY;
            }
            if (stack.isEmpty()) slot.setByPlayer(ItemStack.EMPTY);
            else slot.setChanged();
            return original;
        }

        @Override
        public void removed(Player player) {
            super.removed(player);
            if (storage.viewer == player) {
                save();
                storage.viewer = null;
            }
        }
    }
}
