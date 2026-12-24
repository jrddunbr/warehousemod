package org.ja4.warehousemod;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.UUIDUtil;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Mth;
import net.minecraft.util.StringRepresentable;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityTicker;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.world.level.material.PushReaction;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

final class BayBlock extends Block implements EntityBlock {
    static final EnumProperty<Kind> KIND = EnumProperty.create("panel", Kind.class);
    static final IntegerProperty ROW = IntegerProperty.create("row", 0, 2);
    static final IntegerProperty COLUMN = IntegerProperty.create("column", 0, 2);
    private static final int ROOF_BOTTOM = 13;
    private static final int MANUAL_DOOR_ROW_TICKS = 20;

    enum Kind implements StringRepresentable {
        WALL("wall_panel", false), WINDOW("window_panel", false), PERSONNEL("personnel_surround", false),
        DOOR("roll_up_door", false), ROOF("roof_panel", true), DECK("mezzanine_deck", true),
        CEILING("ceiling_panel", true);

        final String id;
        final boolean horizontal;
        Kind(String id, boolean horizontal) { this.id = id; this.horizontal = horizontal; }
        @Override public String getSerializedName() { return id; }
        ItemStack kit() { return new ItemStack(WarehouseMod.catalogItem(id)); }
    }

    BayBlock(Properties properties) {
        super(properties.noLootTable().pushReaction(PushReaction.IMMOVEABLE));
        registerDefaultState(defaultBlockState().setValue(KIND, Kind.WALL)
            .setValue(BlockStateProperties.AXIS, Direction.Axis.Z).setValue(BlockStateProperties.OPEN, false)
            .setValue(ROW, 0).setValue(COLUMN, 0));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(KIND, BlockStateProperties.AXIS, BlockStateProperties.OPEN, ROW, COLUMN);
    }

    @Override
    public BlockEntity newBlockEntity(BlockPos pos, BlockState state) { return new Part(pos, state); }

    @Override
    public <T extends BlockEntity> BlockEntityTicker<T> getTicker(Level level, BlockState state, BlockEntityType<T> type) {
        return level instanceof ServerLevel && type == WarehouseMod.BAY_ENTITY.get()
            ? (world, pos, block, entity) -> ((Part) entity).tick((ServerLevel) world) : null;
    }

    @Override
    protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        Kind kind = state.getValue(KIND);
        int row = state.getValue(ROW);
        int column = state.getValue(COLUMN);
        int left = column == 0 ? -8 : 0;
        int right = column == 2 ? 24 : 16;
        int bottom = row == 0 ? -8 : 0;
        int top = row == 2 ? 24 : 16;
        Direction.Axis axis = state.getValue(BlockStateProperties.AXIS);
        if (kind == Kind.DECK) return box(left, 0, bottom, right, 16, top);
        if (kind == Kind.DOOR && state.getValue(BlockStateProperties.OPEN)) {
            if (row < 2) return Shapes.empty();
            return axis == Direction.Axis.X
                ? box(6, 13, left, 10, top, right) : box(left, 13, 6, right, top, 10);
        }
        return switch (axis) {
            case X -> box(7, bottom, left, 9, top, right);
            case Z -> box(left, bottom, 7, right, top, 9);
            case Y -> box(left, kind == Kind.CEILING ? 0 : ROOF_BOTTOM, bottom, right, kind == Kind.CEILING ? 3 : 16, top);
        };
    }

    @Override
    protected VoxelShape getBlockSupportShape(BlockState state, BlockGetter level, BlockPos pos) {
        return state.getValue(KIND) == Kind.DECK ? Shapes.block() : super.getBlockSupportShape(state, level, pos);
    }

    @Override
    protected ItemStack getCloneItemStack(LevelReader level, BlockPos pos, BlockState state, boolean data) {
        return state.getValue(KIND).kit();
    }

    @Override
    protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit) {
        if (state.getValue(KIND) != Kind.DOOR) return InteractionResult.PASS;
        if (level instanceof ServerLevel server && level.getBlockEntity(pos) instanceof Part part) {
            Part owner = part.owner(server);
            if (owner != null && !owner.toggle(server, !owner.wantsOpen())) {
                WarehouseMod.overlay(player, Component.translatable("message.warehousemod.door_unavailable"));
            }
        }
        return InteractionResult.SUCCESS;
    }

    @Override
    public BlockState playerWillDestroy(Level level, BlockPos pos, BlockState state, Player player) {
        if (player.isCreative() && level instanceof ServerLevel server && level.getBlockEntity(pos) instanceof Part part) {
            Part owner = part.owner(server);
            if (owner != null) owner.dismantle(server, pos, false);
        }
        return super.playerWillDestroy(level, pos, state, player);
    }

    static void frameChanged(ServerLevel level, BlockPos beam) {
        for (BlockPos candidate : BlockPos.betweenClosed(beam.offset(-3, -3, -3), beam.offset(3, 3, 3))) {
            if (level.isLoaded(candidate) && level.getBlockEntity(candidate) instanceof Part part
                && part.isOwner() && part.geometry().perimeter().contains(beam)) part.validate(level);
        }
    }

    record Geometry(BlockPos anchor, Direction.Axis normal) {
        Direction across() { return normal == Direction.Axis.X ? Direction.SOUTH : Direction.EAST; }
        Direction up() { return normal == Direction.Axis.Y ? Direction.SOUTH : Direction.UP; }
        BlockPos cell(int column, int row) { return anchor.relative(across(), column).relative(up(), row); }

        List<BlockPos> perimeter() {
            List<BlockPos> result = new ArrayList<>(16);
            for (int index = -1; index <= 2; index++) result.add(cell(index, -1));
            for (int index = -1; index <= 2; index++) result.add(cell(3, index));
            for (int index = 3; index >= 0; index--) result.add(cell(index, 3));
            for (int index = 3; index >= 0; index--) result.add(cell(-1, index));
            return result;
        }

        static Direction edgeDirection(BlockPos from, BlockPos to) {
            return Direction.getApproximateNearest(to.getX() - from.getX(), to.getY() - from.getY(), to.getZ() - from.getZ());
        }

        List<BlockPos> cells(Kind kind) {
            List<BlockPos> result = new ArrayList<>(9);
            for (int row = 0; row < 3; row++) {
                for (int column = 0; column < 3; column++) {
                    if (kind != Kind.PERSONNEL || column != 1 || row == 2) result.add(cell(column, row));
                }
            }
            return result;
        }

        boolean grounded(Level level) {
            if (normal == Direction.Axis.Y) return false;
            for (int column = -1; column <= 3; column++) {
                BlockPos floor = cell(column, -1);
                if (!level.isLoaded(floor)) return false;
                BlockState state = level.getBlockState(floor);
                if (state.is(WarehouseMod.BEAM.get()) || !state.isFaceSturdy(level, floor, Direction.UP)) return false;
            }
            return true;
        }

        List<BlockPos> frame(boolean grounded) {
            List<BlockPos> ring = perimeter();
            // The first five positions are the bottom edge, including both lower corners.
            return grounded ? ring.subList(5, ring.size()) : ring;
        }

        boolean completeFrame(Level level) {
            if (perimeter().stream().anyMatch(pos -> !level.isLoaded(pos))) return false;
            boolean grounded = grounded(level);
            List<BlockPos> frame = frame(grounded);
            int edges = grounded ? frame.size() - 1 : frame.size();
            for (int index = 0; index < edges; index++) {
                BlockPos from = frame.get(index);
                BlockPos to = frame.get((index + 1) % frame.size());
                Direction dir = edgeDirection(from, to);
                if (!BeamBlock.connects(level.getBlockState(from), dir)
                    || !BeamBlock.connects(level.getBlockState(to), dir.getOpposite())) return false;
            }
            return true;
        }
    }

    static boolean canPlaceAt(ServerLevel level, Player player, Direction face, ItemStack stack, BlockPos pos) {
        return !level.isOutsideBuildHeight(pos) && level.isLoaded(pos) && level.getWorldBorder().isWithinBounds(pos)
            && player.mayUseItemAt(pos, face, stack) && player.mayInteract(level, pos);
    }

    static boolean clearOfEntities(ServerLevel level, BlockPos pos) {
        return clearOfEntities(level, new AABB(pos));
    }

    private static boolean clearOfEntities(ServerLevel level, AABB bounds) {
        return level.getEntities((net.minecraft.world.entity.Entity) null, bounds,
            entity -> !entity.isSpectator() && entity.blocksBuilding).isEmpty();
    }

    static final class Kit extends Item {
        private final Kind kind;
        Kit(Properties properties, Kind kind) { super(properties); this.kind = kind; }
        Kind kind() { return kind; }

        @Override
        public InteractionResult use(Level level, Player player, InteractionHand hand) {
            if (kind != Kind.ROOF || !(level instanceof ServerLevel server)) return InteractionResult.PASS;
            Vec3 eye = player.getEyePosition(1);
            Vec3 end = player.pick(player.blockInteractionRange(), 1, false).getLocation();
            if (end.y <= eye.y) return InteractionResult.PASS;

            double underside = ROOF_BOTTOM / 16.0;
            for (int y = Mth.floor(eye.y - underside) + 1; y <= Mth.floor(end.y - underside); y++) {
                Vec3 hit = eye.lerp(end, (y + underside - eye.y) / (end.y - eye.y));
                Geometry bay = roofAt(server, hit, y);
                if (bay == null) continue;

                ItemStack stack = player.getItemInHand(hand);
                if (!canPlace(server, player, Direction.DOWN, stack, bay)) {
                    WarehouseMod.overlay(player, Component.translatable("message.warehousemod.needs_bay"));
                    return InteractionResult.FAIL;
                }
                place(server, bay);
                stack.consume(1, player);
                return InteractionResult.SUCCESS_SERVER;
            }
            return InteractionResult.PASS;
        }

        private static Geometry roofAt(ServerLevel level, Vec3 hit, int y) {
            BlockPos opening = BlockPos.containing(hit.x, y, hit.z);
            Geometry nearest = null;
            double distance = Double.MAX_VALUE;
            for (int column = 0; column < 3; column++) {
                for (int row = 0; row < 3; row++) {
                    Geometry bay = new Geometry(opening.offset(-column, 0, -row), Direction.Axis.Y);
                    double candidate = hit.distanceToSqr(Vec3.atCenterOf(bay.cell(1, 1)));
                    if (candidate < distance && bay.completeFrame(level)) {
                        nearest = bay;
                        distance = candidate;
                    }
                }
            }
            return nearest;
        }

        @Override
        public InteractionResult useOn(UseOnContext context) {
            Level level = context.getLevel();
            BlockPos beam = context.getClickedPos();
            if (!level.getBlockState(beam).is(WarehouseMod.BEAM.get())) return InteractionResult.PASS;
            Player player = context.getPlayer();
            if (level.isClientSide()) return InteractionResult.SUCCESS;
            if (!(level instanceof ServerLevel server) || player == null) return InteractionResult.FAIL;
            List<Geometry> candidates = new ArrayList<>();
            for (Direction.Axis axis : Direction.Axis.values()) {
                if (kind.horizontal != (axis == Direction.Axis.Y)) continue;
                Geometry origin = new Geometry(beam, axis);
                for (BlockPos edge : origin.perimeter()) {
                    Geometry geometry = new Geometry(beam.offset(beam.subtract(edge)), axis);
                    if (geometry.completeFrame(level)) candidates.add(geometry);
                }
            }
            Vec3 click = context.getClickLocation().add(Vec3.atLowerCornerOf(context.getClickedFace().getUnitVec3i()).scale(0.75));
            candidates.sort(Comparator.comparingDouble(bay -> click.distanceToSqr(Vec3.atCenterOf(bay.cell(1, 1)))));
            for (Geometry bay : candidates) {
                if (!canPlace(server, player, context.getClickedFace(), context.getItemInHand(), bay)) continue;
                place(server, bay);
                context.getItemInHand().consume(1, player);
                return InteractionResult.SUCCESS;
            }
            WarehouseMod.overlay(player, Component.translatable("message.warehousemod.needs_bay"));
            return InteractionResult.FAIL;
        }

        boolean canPlace(ServerLevel level, Player player, Direction face, ItemStack stack, Geometry bay) {
            if (!bay.cells(kind).stream().allMatch(cell -> canPlaceAt(level, player, face, stack, cell)
                && level.getBlockState(cell).canBeReplaced() && (kind == Kind.ROOF || clearOfEntities(level, cell)))) return false;
            if (kind != Kind.ROOF) return true;
            BlockPos start = bay.anchor();
            return clearOfEntities(level, new AABB(start.getX() - 0.5, start.getY() + ROOF_BOTTOM / 16.0, start.getZ() - 0.5,
                start.getX() + 3.5, start.getY() + 1, start.getZ() + 3.5));
        }

        void place(ServerLevel level, Geometry bay) {
            UUID assembly = UUID.randomUUID();
            BlockState base = WarehouseMod.BAY.get().defaultBlockState().setValue(KIND, kind)
                .setValue(BlockStateProperties.AXIS, bay.normal());
            for (int row = 0; row < 3; row++) {
                for (int column = 0; column < 3; column++) {
                    if (kind == Kind.PERSONNEL && column == 1 && row < 2) continue;
                    BlockPos cell = bay.cell(column, row);
                    level.setBlock(cell, base.setValue(COLUMN, column).setValue(ROW, row), UPDATE_CLIENTS);
                    if (level.getBlockEntity(cell) instanceof Part part) {
                        part.anchor = bay.anchor();
                        part.assembly = assembly;
                        part.setChanged();
                    }
                }
            }
        }
    }

    static final class Part extends BlockEntity {
        private BlockPos anchor;
        private UUID assembly;
        private boolean dismantling;
        private boolean powered;
        private boolean manualOpening;
        private long nextManualStep;
        private final PowerBuffer energy = new PowerBuffer(this, 2000, false);

        Part(BlockPos pos, BlockState state) { super(WarehouseMod.BAY_ENTITY.get(), pos, state); }
        boolean isOwner() { return assembly != null && worldPosition.equals(anchor); }
        Kind kind() { return getBlockState().getValue(KIND); }
        Geometry geometry() { return new Geometry(worldPosition, getBlockState().getValue(BlockStateProperties.AXIS)); }
        private boolean wantsOpen() {
            return nextManualStep != 0 ? manualOpening : getBlockState().getValue(BlockStateProperties.OPEN);
        }
        PowerBuffer powerPort() { return isOwner() && kind() == Kind.DOOR ? energy : null; }

        Part owner(ServerLevel level) {
            if (anchor != null && assembly != null && level.isLoaded(anchor) && level.getBlockEntity(anchor) instanceof Part other
                && other.isOwner() && assembly.equals(other.assembly)) return other;
            return null;
        }

        void tick(ServerLevel level) {
            long now = level.getGameTime();
            boolean checkSignal = Math.floorMod(now + worldPosition.asLong(), 10) == 0;
            if (!checkSignal && (nextManualStep == 0 || now < nextManualStep)) return;
            if (!isOwner()) {
                if (anchor == null || level.isLoaded(anchor) && owner(level) == null) clear(level, worldPosition);
                return;
            }
            if (!validate(level) || kind() != Kind.DOOR) return;
            if (checkSignal) {
                boolean signal = geometry().cells(kind()).stream().anyMatch(level::hasNeighborSignal);
                if (signal != powered && (wantsOpen() == signal || toggle(level, signal))) {
                    powered = signal;
                    setChanged();
                }
            }
            if (nextManualStep != 0 && now >= nextManualStep) advanceManualDoor(level, now);
        }

        boolean validate(ServerLevel level) {
            if (dismantling) return false;
            Geometry bay = geometry();
            List<BlockPos> frame = bay.perimeter();
            List<BlockPos> cells = bay.cells(kind());
            if (frame.stream().anyMatch(pos -> !level.isLoaded(pos)) || cells.stream().anyMatch(pos -> !level.isLoaded(pos))) return false;
            if (!bay.completeFrame(level) || cells.stream().anyMatch(pos -> !owns(level, pos))) {
                dismantle(level, null, level.getGameRules().get(net.minecraft.world.level.gamerules.GameRules.BLOCK_DROPS));
                return false;
            }
            return true;
        }

        boolean owns(ServerLevel level, BlockPos pos) {
            return level.getBlockEntity(pos) instanceof Part part && assembly.equals(part.assembly);
        }

        boolean toggle(ServerLevel level, boolean opening) {
            if (!validate(level)) return false;
            if (wantsOpen() == opening) return true;
            Geometry bay = geometry();
            if (nextDoorRow(level, bay, opening) == -1) {
                nextManualStep = 0;
            } else {
                if (!opening && !openingClear(level, bay)) return false;
                if (energy.spend(100)) {
                    nextManualStep = 0;
                    for (int row = 0; row < 3; row++) setDoorRow(level, bay, row, opening);
                } else {
                    manualOpening = opening;
                    nextManualStep = level.getGameTime() + MANUAL_DOOR_ROW_TICKS;
                }
            }
            setChanged();
            return true;
        }

        private void advanceManualDoor(ServerLevel level, long now) {
            Geometry bay = geometry();
            if (!manualOpening && !openingClear(level, bay)) return;
            int row = nextDoorRow(level, bay, manualOpening);
            if (row >= 0) setDoorRow(level, bay, row, manualOpening);
            nextManualStep = row == -1 || row == (manualOpening ? 2 : 0) ? 0 : now + MANUAL_DOOR_ROW_TICKS;
            setChanged();
        }

        private static int nextDoorRow(ServerLevel level, Geometry bay, boolean opening) {
            for (int index = 0; index < 3; index++) {
                int row = opening ? index : 2 - index;
                if (level.getBlockState(bay.cell(0, row)).getValue(BlockStateProperties.OPEN) != opening) return row;
            }
            return -1;
        }

        private static boolean openingClear(ServerLevel level, Geometry bay) {
            return bay.cells(Kind.DOOR).stream().allMatch(pos -> clearOfEntities(level, pos));
        }

        private static void setDoorRow(ServerLevel level, Geometry bay, int row, boolean opening) {
            for (int column = 0; column < 3; column++) {
                BlockPos pos = bay.cell(column, row);
                level.setBlock(pos, level.getBlockState(pos).setValue(BlockStateProperties.OPEN, opening), UPDATE_ALL);
            }
        }

        void dismantle(ServerLevel level, BlockPos removed, boolean drop) {
            if (dismantling) return;
            dismantling = true;
            if (drop) popResource(level, worldPosition, kind().kit());
            for (BlockPos pos : geometry().cells(kind())) {
                if (!pos.equals(removed) && level.isLoaded(pos) && owns(level, pos)) clear(level, pos);
            }
        }

        private static void clear(ServerLevel level, BlockPos pos) {
            level.setBlock(pos, Blocks.AIR.defaultBlockState(), UPDATE_ALL | UPDATE_SKIP_BLOCK_ENTITY_SIDEEFFECTS);
        }

        @Override
        public void preRemoveSideEffects(BlockPos pos, BlockState state) {
            if (!(level instanceof ServerLevel server)) return;
            Part owner = owner(server);
            if (owner != null) {
                owner.dismantle(server, pos, server.getGameRules().get(net.minecraft.world.level.gamerules.GameRules.BLOCK_DROPS));
            }
        }

        @Override
        protected void saveAdditional(ValueOutput output) {
            super.saveAdditional(output);
            if (assembly != null) {
                output.store("Anchor", BlockPos.CODEC, anchor);
                output.store("Assembly", UUIDUtil.CODEC, assembly);
            }
            output.putInt("Energy", energy.getAmountAsInt());
            output.putBoolean("Powered", powered);
            if (nextManualStep != 0) {
                output.putBoolean("ManualOpening", manualOpening);
                output.putLong("NextManualStep", nextManualStep);
            }
        }

        @Override
        protected void loadAdditional(ValueInput input) {
            super.loadAdditional(input);
            anchor = input.read("Anchor", BlockPos.CODEC).orElse(null);
            assembly = input.read("Assembly", UUIDUtil.CODEC).orElse(null);
            energy.restore(input.getIntOr("Energy", 0));
            powered = input.getBooleanOr("Powered", false);
            manualOpening = input.getBooleanOr("ManualOpening", false);
            nextManualStep = input.getLongOr("NextManualStep", 0);
        }
    }
}
