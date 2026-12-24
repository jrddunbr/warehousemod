package org.ja4.warehousemod;

import com.mojang.serialization.Codec;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.TreeSet;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.UUIDUtil;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityTicker;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.material.PushReaction;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

final class ElevatorBlocks {
    private static final int MAX_RISE = 24;
    private static final int STEP_TICKS = 5;
    private static final int FE_PER_BLOCK = 100;
    private static final int FRAME_HEIGHT = 4;
    private static final int MAX_FRAMES = MAX_RISE / FRAME_HEIGHT + 1;

    private ElevatorBlocks() { }

    static void autoLink(ServerLevel level, MachineBlock.Machine station, Player player) {
        BlockPos pos = station.getBlockPos();
        var nearby = new HashSet<Shaft>();
        for (BlockPos cell : BlockPos.betweenClosed(pos.offset(-6, 0, -6), pos.offset(6, 0, 6))) {
            if (level.isLoaded(cell) && level.getBlockEntity(cell) instanceof Link part) {
                Shaft shaft = part.shaft(level);
                if (shaft != null && shaft.frames > 0 && shaft.prefabStationPosition(pos)) nearby.add(shaft);
            }
        }
        nearby.stream().sorted(Comparator.comparingDouble(shaft -> shaft.root().distSqr(pos)))
            .anyMatch(shaft -> link(level, shaft.root(), station, player));
    }

    static final class FrameItem extends Item {
        FrameItem(Properties properties) { super(properties); }

        @Override
        public InteractionResult useOn(UseOnContext context) {
            if (!(context.getLevel() instanceof ServerLevel level)) return InteractionResult.SUCCESS;
            Player player = context.getPlayer();
            if (player == null) return InteractionResult.FAIL;
            BlockPos clicked = context.getClickedPos();
            BlockEntity clickedEntity = level.getBlockEntity(clicked);
            Shaft shaft = clickedEntity instanceof Link part ? part.shaft(level)
                : clickedEntity instanceof MachineBlock.Machine machine ? machine.shaft : null;

            if (shaft != null) {
                if (shaft.frames == 0 || !shaft.canAddFrame(level, player)) return badPlacement(player);
            } else {
                if (context.getClickedFace() != Direction.UP) return badPlacement(player);
                Direction front = context.getHorizontalDirection();
                BlockPos root = clicked.relative(front);
                BlockState state = WarehouseMod.PREFAB_BASE.get().defaultBlockState()
                    .setValue(BlockStateProperties.HORIZONTAL_FACING, front);
                var base = new MachineBlock.Machine(root, state).shaft;
                if (!base.canStartPrefab(level, player)) return badPlacement(player);
                level.setBlockAndUpdate(root, state);
                shaft = shaft(level, root);
                if (shaft == null) return badPlacement(player);
            }
            shaft.addFrame(level);
            context.getItemInHand().consume(1, player);
            return InteractionResult.SUCCESS;
        }

        private static InteractionResult badPlacement(Player player) {
            MachineBlock.tell(player, "elevator_frame_clearance");
            return InteractionResult.FAIL;
        }
    }

    static boolean link(ServerLevel level, BlockPos root, MachineBlock.Machine station, Player player) {
        Shaft shaft = shaft(level, root);
        if (shaft == null) return false;
        if (station.controller != null && (!root.equals(station.controller) || !shaft.id.equals(station.controllerId))) {
            if (!level.isLoaded(station.controller)) return false;
            Shaft existing = shaft(level, station.controller);
            if (existing != null && existing.id.equals(station.controllerId)) return false;
            station.controller = null;
            station.controllerId = null;
        }
        return shaft.addStation(level, station, player);
    }

    static void unlink(ServerLevel level, MachineBlock.Machine station) {
        Shaft shaft = station.controller == null ? null : shaft(level, station.controller);
        if (shaft != null && shaft.id.equals(station.controllerId)) {
            shaft.removeStation(level, station.getBlockPos().getY() - 1);
        }
    }

    static boolean useStation(ServerLevel level, MachineBlock.Machine station, Player player) {
        Shaft shaft = station.controller == null ? null : shaft(level, station.controller);
        if (shaft == null || !shaft.id.equals(station.controllerId)) return false;
        int stop = station.getBlockPos().getY() - 1;
        if (shaft.height == stop && !shaft.moving()) {
            // A station beside the car advances to the next stop when used from the platform.
            if (shaft.onPlatform(player) && player instanceof ServerPlayer operator) MachineMenu.open(operator, shaft.owner);
            return true;
        }
        return shaft.request(level, stop);
    }

    static boolean onPlatform(ServerLevel level, Entity vehicle) { return platformShaft(level, vehicle) != null; }

    static boolean requestFromPlatform(ServerLevel level, Entity vehicle, boolean up) {
        Shaft shaft = platformShaft(level, vehicle);
        return shaft != null && shaft.stepDestination(level, up ? 1 : -1);
    }

    static boolean inTransit(ServerLevel level, Entity vehicle) {
        Shaft shaft = platformShaft(level, vehicle);
        return shaft != null && shaft.moving();
    }

    private static Shaft platformShaft(ServerLevel level, Entity vehicle) {
        BlockPos at = BlockPos.containing(vehicle.getX(), vehicle.getY() - 0.13, vehicle.getZ());
        return level.isLoaded(at) && level.getBlockState(at).is(WarehouseMod.PLATFORM.get())
            && level.getBlockEntity(at) instanceof Link link ? link.shaft(level) : null;
    }

    private static Shaft shaft(ServerLevel level, BlockPos root) {
        return level.isLoaded(root) && level.getBlockEntity(root) instanceof MachineBlock.Machine machine ? machine.shaft : null;
    }

    static final class Part extends Block implements EntityBlock {
        private final boolean gate;
        Part(Properties properties, boolean gate) {
            super(properties.pushReaction(PushReaction.IMMOVEABLE));
            this.gate = gate;
            registerDefaultState(defaultBlockState().setValue(BlockStateProperties.OPEN, false)
                .setValue(BlockStateProperties.HORIZONTAL_FACING, Direction.NORTH));
        }

        @Override
        protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
            builder.add(BlockStateProperties.OPEN, BlockStateProperties.HORIZONTAL_FACING);
        }

        @Override
        public BlockEntity newBlockEntity(BlockPos pos, BlockState state) { return new Link(pos, state); }

        @Override
        protected VoxelShape getShape(BlockState state, BlockGetter world, BlockPos pos, CollisionContext context) {
            if (!gate) return Shapes.block();
            if (state.getValue(BlockStateProperties.OPEN)) return Shapes.empty();
            return switch (state.getValue(BlockStateProperties.HORIZONTAL_FACING)) {
                case EAST -> box(14, 0, 0, 16, 16, 16);
                case WEST -> box(0, 0, 0, 2, 16, 16);
                case SOUTH -> box(0, 0, 14, 16, 16, 16);
                default -> box(0, 0, 0, 16, 16, 2);
            };
        }

        @Override
        protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit) {
            if (gate || !state.is(WarehouseMod.PLATFORM.get())) return InteractionResult.PASS;
            if (level instanceof ServerLevel server && level.getBlockEntity(pos) instanceof Link link) {
                Shaft shaft = link.shaft(server);
                if (shaft != null && shaft.onPlatform(player) && player instanceof ServerPlayer operator) {
                    MachineMenu.open(operator, shaft.owner);
                }
            }
            return InteractionResult.SUCCESS;
        }

        @Override
        protected InteractionResult useItemOn(ItemStack stack, BlockState state, Level level, BlockPos pos, Player player,
                InteractionHand hand, BlockHitResult hit) {
            return stack.getItem() instanceof FrameItem ? InteractionResult.PASS : InteractionResult.TRY_WITH_EMPTY_HAND;
        }

        @Override
        public <T extends BlockEntity> BlockEntityTicker<T> getTicker(Level level, BlockState state, BlockEntityType<T> type) {
            return level instanceof ServerLevel && type == WarehouseMod.ELEVATOR_PART.get()
                ? (world, pos, block, entity) -> ((Link) entity).tick((ServerLevel) world) : null;
        }
    }

    static final class Link extends BlockEntity {
        private BlockPos root;
        private UUID id;
        Link(BlockPos pos, BlockState state) { super(WarehouseMod.ELEVATOR_PART.get(), pos, state); }

        Shaft shaft(ServerLevel level) {
            Shaft shaft = root == null ? null : ElevatorBlocks.shaft(level, root);
            return shaft != null && shaft.id.equals(id) ? shaft : null;
        }

        PowerBuffer powerPort() {
            if (!getBlockState().is(WarehouseMod.HOIST.get()) || !(level instanceof ServerLevel server)) return null;
            Shaft shaft = shaft(server);
            return shaft == null ? null : shaft.owner.energy;
        }

        void tick(ServerLevel level) {
            if (Math.floorMod(level.getGameTime() + worldPosition.asLong(), 20) == 0
                && (root == null || level.isLoaded(root) && shaft(level) == null)) clear(level, worldPosition);
        }

        @Override
        protected void saveAdditional(ValueOutput output) {
            super.saveAdditional(output);
            if (root != null) {
                output.store("Controller", BlockPos.CODEC, root);
                output.store("Id", UUIDUtil.CODEC, id);
            }
        }

        @Override
        protected void loadAdditional(ValueInput input) {
            super.loadAdditional(input);
            root = input.read("Controller", BlockPos.CODEC).orElse(null);
            id = input.read("Id", UUIDUtil.CODEC).orElse(null);
        }
    }

    static final class Shaft {
        private final MachineBlock.Machine owner;
        private UUID id = UUID.randomUUID();
        private final TreeSet<Integer> stops = new TreeSet<>();
        private final Map<Integer, BlockPos> prefabStations = new HashMap<>();
        private int height;
        private int target;
        private boolean installed;
        private boolean enclosed;
        private int enclosureTop;
        private int nextStep;
        private int frames;

        Shaft(MachineBlock.Machine owner) {
            this.owner = owner;
            enclosureTop = height = target = owner.getBlockPos().getY();
        }

        private BlockPos root() { return owner.getBlockPos(); }
        private Direction front() { return owner.facing(); }
        private Direction right() { return front().getClockWise(); }
        private boolean moving() { return height != target; }

        private List<BlockPos> deck(int y) {
            List<BlockPos> positions = new ArrayList<>(9);
            for (int depth = 1; depth <= 3; depth++) {
                for (int side = -1; side <= 1; side++) positions.add(root().atY(y).relative(front(), depth).relative(right(), side));
            }
            return positions;
        }

        private List<BlockPos> gates(int y, boolean bothSides) {
            List<BlockPos> positions = new ArrayList<>(bothSides ? 12 : 6);
            for (int depth : bothSides ? new int[]{0, 4} : new int[]{0}) {
                for (int tier = 1; tier <= 2; tier++) {
                    for (int side = -1; side <= 1; side++) {
                        positions.add(shellPos(y + tier, depth, side));
                    }
                }
            }
            return positions;
        }

        private BlockPos shellPos(int y, int depth, int side) {
            return root().atY(y).relative(front(), depth).relative(right(), side);
        }

        private int depth(BlockPos pos) {
            return (pos.getX() - root().getX()) * front().getStepX() + (pos.getZ() - root().getZ()) * front().getStepZ();
        }

        private List<BlockPos> enclosure(int highest) {
            List<BlockPos> positions = new ArrayList<>();
            for (int y = root().getY() + 1; y <= highest + 2; y++) {
                for (int side : new int[]{-2, 2}) {
                    for (int depth = 1; depth <= 3; depth++) positions.add(shellPos(y, depth, side));
                }
                for (int side = -1; side <= 1; side++) {
                    positions.add(shellPos(y, 0, side));
                    positions.add(shellPos(y, 4, side));
                }
            }
            return positions;
        }

        private boolean installedWinch(ServerLevel level) {
            if (frames > 0) {
                BlockPos hoist = hoist(frames);
                return owns(level, hoist) && level.getBlockState(hoist).is(WarehouseMod.HOIST.get());
            }
            return level.getBlockState(root().below()).is(WarehouseMod.WINCH.get());
        }

        private int frameTop(int count) { return root().getY() + count * FRAME_HEIGHT; }

        private BlockPos hoist(int count) { return shellPos(frameTop(count) + 1, 2, 0); }

        private List<BlockPos> entranceThreshold() {
            int base = root().getY();
            return List.of(shellPos(base, 0, -1), shellPos(base, 0, 1));
        }

        private boolean canStartPrefab(ServerLevel level, Player player) {
            return canFill(level, List.of(root()), player) && floorAcross(level, root().getY(), -1)
                && entranceThreshold().stream().allMatch(pos -> usable(level, pos)
                    && (fullWall(level, pos) || canFill(level, List.of(pos), player)))
                && canAddFrame(level, player);
        }

        private boolean canAddFrame(ServerLevel level, Player player) {
            if (moving() || frames >= MAX_FRAMES) return false;
            int next = frames + 1;
            if (!canEnclose(level, player, stops, enclosure(frameTop(next) - 2))
                || !canFill(level, List.of(hoist(next)), player)) return false;
            for (int y = frames == 0 ? root().getY() : frameTop(frames) + 1; y <= frameTop(next); y++) {
                for (BlockPos pos : deck(y)) {
                    if (frames > 0 && pos.equals(hoist(frames)) && owns(level, pos)) continue;
                    if (!canFill(level, List.of(pos), player)) return false;
                }
            }
            return true;
        }

        private void addFrame(ServerLevel level) {
            if (frames == 0) {
                setDeck(level, height);
                for (BlockPos pos : entranceThreshold()) {
                    if (!fullWall(level, pos)) put(level, pos, WarehouseMod.SHAFT_WALL.get().defaultBlockState());
                }
                installed = true;
            } else if (owns(level, hoist(frames))) {
                clear(level, hoist(frames));
            }
            frames++;
            installEnclosure(level, stops, enclosure(frameTop(frames) - 2));
            put(level, hoist(frames), WarehouseMod.HOIST.get().defaultBlockState());
            owner.setChanged();
        }

        private boolean fullWall(ServerLevel level, BlockPos pos) {
            return Block.isShapeFullBlock(level.getBlockState(pos).getCollisionShape(level, pos));
        }

        private boolean readyEnclosure(ServerLevel level) {
            int highest = frames > 0 ? frameTop(frames) - 2 : stops.isEmpty() ? height : stops.last();
            return enclosure(highest).stream()
                .allMatch(pos -> usable(level, pos) && (owns(level, pos) || fullWall(level, pos)));
        }

        private boolean canEnclose(ServerLevel level, Player player, Collection<Integer> levels, List<BlockPos> perimeter) {
            List<BlockPos> openings = new ArrayList<>();
            for (int stop : levels) openings.addAll(gates(stop, true));
            for (BlockPos pos : perimeter) {
                if (!usable(level, pos)) return false;
                if (owns(level, pos)) continue;
                if (!openings.contains(pos) && fullWall(level, pos)) continue;
                if (!canFill(level, List.of(pos), player)) return false;
            }
            return true;
        }

        private void installEnclosure(ServerLevel level, Collection<Integer> levels, List<BlockPos> perimeter) {
            List<BlockPos> openings = new ArrayList<>();
            for (int stop : levels) openings.addAll(gates(stop, true));
            for (BlockPos pos : perimeter) {
                if (!openings.contains(pos) && !fullWall(level, pos)) put(level, pos, WarehouseMod.SHAFT_WALL.get().defaultBlockState());
            }
            for (int stop : levels) {
                for (BlockPos pos : gates(stop, true)) {
                    put(level, pos, gateState(pos, height == stop && boardingFloor(level, stop, depth(pos))));
                }
            }
            enclosed = true;
            enclosureTop = Math.max(enclosureTop, levels.stream().mapToInt(Integer::intValue).max().orElse(height));
            owner.setChanged();
        }

        boolean upgrade(ServerLevel level, Player player) {
            if (!installed || enclosed || moving() || stops.isEmpty() || !installedWinch(level)) return false;
            List<BlockPos> perimeter = enclosure(stops.last());
            if (!canEnclose(level, player, stops, perimeter)) return false;
            installEnclosure(level, stops, perimeter);
            return true;
        }

        private boolean boardingFloor(ServerLevel level, int height, int depth) {
            return floorAcross(level, height, depth)
                && (frames == 0 || floorAcross(level, height, depth == 0 ? -1 : 5));
        }

        private boolean floorAcross(ServerLevel level, int height, int depth) {
            for (int side = -1; side <= 1; side++) {
                BlockPos floor = shellPos(height, depth, side);
                if (!usable(level, floor) || !level.getBlockState(floor).isFaceSturdy(level, floor, Direction.UP)) return false;
            }
            return true;
        }

        private BlockPos stationAt(int y) {
            return frames > 0 ? prefabStations.get(y) : root().atY(y + 1).relative(right(), -2);
        }

        private boolean prefabStationPosition(BlockPos pos) {
            int depth = depth(pos);
            int side = (pos.getX() - root().getX()) * right().getStepX() + (pos.getZ() - root().getZ()) * right().getStepZ();
            return Math.abs(side) <= 2 && (depth >= -2 && depth < 0 || depth > 4 && depth <= 6
                || Math.abs(side) == 2 && (depth == 0 || depth == 4));
        }

        private boolean addStation(ServerLevel level, MachineBlock.Machine station, Player player) {
            if (frames > 0) return addPrefabStation(level, station, player);
            int y = station.getBlockPos().getY() - 1;
            if (y < root().getY() || y > root().getY() + MAX_RISE || station.facing() != front()
                || !stationAt(y).equals(station.getBlockPos()) || moving()) return false;
            if (stops.contains(y)) {
                station.controller = root();
                station.controllerId = id;
                station.setChanged();
                return true;
            }
            if (stops.size() >= 4 || !installed && y != root().getY()
                || stops.stream().anyMatch(stop -> Math.abs(stop - y) < 3)) return false;
            if (!installedWinch(level) || !boardingFloor(level, y, 0)) return false;
            TreeSet<Integer> expanded = new TreeSet<>(stops);
            expanded.add(y);
            List<BlockPos> perimeter = enclosure(expanded.last());
            if (!canEnclose(level, player, expanded, perimeter)) return false;
            if (!installed) {
                List<BlockPos> base = deck(height);
                if (!canFill(level, base, player)) return false;
                setDeck(level, height);
                installed = true;
            }
            installEnclosure(level, expanded, perimeter);
            stops.add(y);
            station.controller = root();
            station.controllerId = id;
            station.setChanged();
            owner.setChanged();
            return true;
        }

        private boolean addPrefabStation(ServerLevel level, MachineBlock.Machine station, Player player) {
            BlockPos pos = station.getBlockPos();
            int y = pos.getY() - 1;
            if (moving() || !prefabStationPosition(pos) || !installedWinch(level) || y < root().getY()
                || y > Math.min(root().getY() + MAX_RISE, frameTop(frames) - 3)
                || !pos.equals(prefabStations.get(y)) && (stops.size() >= 4 || stops.stream().anyMatch(stop -> Math.abs(stop - y) < 3))
                || !level.getBlockState(pos.below()).isFaceSturdy(level, pos.below(), Direction.UP)
                || !boardingFloor(level, y, depth(pos) <= 0 ? 0 : 4)) return false;

            List<BlockPos> opening = gates(y, true);
            if (!canEnclose(level, player, List.of(y), opening)) return false;
            stops.add(y);
            prefabStations.put(y, pos.immutable());
            for (BlockPos part : opening) put(level, part, gateState(part, height == y && boardingFloor(level, y, depth(part))));
            station.controller = root();
            station.controllerId = id;
            station.setChanged();
            owner.setChanged();
            return true;
        }

        private boolean canFill(ServerLevel level, Collection<BlockPos> positions, Player player) {
            for (BlockPos pos : positions) {
                if (!usable(level, pos) || !player.mayInteract(level, pos) || !level.getBlockState(pos).isAir()
                    || !level.getEntities((net.minecraft.world.entity.Entity) null, new AABB(pos), entity -> !entity.isSpectator() && entity.blocksBuilding).isEmpty()) return false;
            }
            return true;
        }

        private boolean usable(ServerLevel level, BlockPos pos) {
            return level.isLoaded(pos) && !level.isOutsideBuildHeight(pos) && level.getWorldBorder().isWithinBounds(pos);
        }

        private boolean stepDestination(ServerLevel level, int direction) {
            Integer stop = direction > 0 ? stops.higher(height) : stops.lower(height);
            return stop != null && request(level, stop);
        }

        private boolean request(ServerLevel level, int stop) {
            if (!installed || !enclosed || !installedWinch(level) || stops.size() < 2 || moving() || stop == height || !stops.contains(stop) || !ready(level)
                || !clearRoute(level, stop) || !gateClear(level) || riders(level) == null) return false;
            int cost = FE_PER_BLOCK * Math.abs(stop - height);
            if (!owner.energy.spend(cost)) return false;
            setGate(level, height, false);
            target = stop;
            nextStep = STEP_TICKS;
            owner.setChanged();
            return true;
        }

        private boolean ready(ServerLevel level) {
            return deck(height).stream().allMatch(pos -> usable(level, pos) && owns(level, pos) && level.getBlockState(pos).is(WarehouseMod.PLATFORM.get()))
                && (!enclosed || installedWinch(level) && readyEnclosure(level))
                && stops.stream().allMatch(stop -> gates(stop, enclosed).stream().allMatch(pos -> usable(level, pos)
                    && owns(level, pos) && level.getBlockState(pos).is(WarehouseMod.GATE.get())));
        }

        private boolean clearRoute(ServerLevel level, int stop) {
            int min = Math.min(height, stop);
            int max = Math.max(height, stop) + 3;
            for (int floor = min; floor <= max; floor++) {
                if (floor == height) continue;
                for (BlockPos pos : deck(floor)) {
                    if (!usable(level, pos) || !level.getBlockState(pos).isAir()) return false;
                }
            }
            return true;
        }

        private BlockState gateState(BlockPos pos, boolean open) {
            Direction towardShaft = depth(pos) == 0 ? front() : front().getOpposite();
            return WarehouseMod.GATE.get().defaultBlockState().setValue(BlockStateProperties.HORIZONTAL_FACING, towardShaft)
                .setValue(BlockStateProperties.OPEN, open);
        }

        private boolean gateClear(ServerLevel level) {
            for (BlockPos pos : gates(height, enclosed)) {
                VoxelShape shape = gateState(pos, false).getCollisionShape(level, pos);
                for (AABB bounds : shape.toAabbs()) {
                    if (!level.getEntities((net.minecraft.world.entity.Entity) null, bounds.move(pos), entity -> !entity.isSpectator() && entity.blocksBuilding).isEmpty()) return false;
                }
            }
            return true;
        }

        private void setGate(ServerLevel level, int stop, boolean open) {
            if (!stops.contains(stop)) return;
            for (BlockPos pos : gates(stop, enclosed)) {
                if (owns(level, pos)) level.setBlock(pos, gateState(pos, open && boardingFloor(level, stop, depth(pos))), Block.UPDATE_ALL);
            }
        }

        private AABB floorBounds() {
            List<BlockPos> floor = deck(height);
            AABB bounds = new AABB(floor.getFirst());
            for (BlockPos pos : floor) bounds = bounds.minmax(new AABB(pos));
            return bounds;
        }

        boolean onPlatform(Entity entity) {
            AABB floor = floorBounds();
            return entity.getY() >= height + 0.86 && entity.getY() <= height + 2.0
                && floor.contains(entity.getX(), height + 0.5, entity.getZ());
        }

        int availableDirections(Player player) {
            if (!enclosed || moving() || !onPlatform(player) || !(player.level() instanceof ServerLevel level)
                || !installedWinch(level)) return 0;
            return (stops.lower(height) == null ? 0 : 1 << MachineMenu.DOWN)
                | (stops.higher(height) == null ? 0 : 1 << MachineMenu.UP);
        }

        boolean select(ServerLevel level, Player player, int button) {
            if ((availableDirections(player) & (1 << button)) == 0) return false;
            if (!stepDestination(level, button == MachineMenu.UP ? 1 : -1)) {
                MachineBlock.tell(player, "elevator_unavailable");
                return false;
            }
            return true;
        }

        private List<Entity> riders(ServerLevel level) {
            AABB floor = floorBounds();
            AABB scan = new AABB(floor.minX, height + 0.98, floor.minZ, floor.maxX, height + 3.55, floor.maxZ);
            List<Entity> riders = new ArrayList<>();
            int vehicleCount = 0;
            for (Entity entity : level.getEntities((Entity) null, scan, entity -> !entity.isSpectator() && !entity.isPassenger())) {
                if (entity instanceof Equipment equipment) {
                    if (equipment.kind().basket || !equipment.stowed() || ++vehicleCount > 1) return null;
                } else if (!(entity instanceof Player)) {
                    if (entity.blocksBuilding) return null;
                    continue;
                }
                AABB box = entity instanceof Equipment vehicle ? vehicle.travelBounds() : entity.getBoundingBox();
                if (entity.getY() < height + 0.82 || box.minX < floor.minX || box.maxX > floor.maxX
                    || box.minZ < floor.minZ || box.maxZ > floor.maxZ) return null;
                riders.add(entity);
            }
            return riders;
        }

        void tick(ServerLevel level) {
            if (Math.floorMod(level.getGameTime() + root().asLong(), 20) == 0) {
                for (int stop : List.copyOf(stops)) {
                    BlockPos pos = stationAt(stop);
                    if (pos == null || level.isLoaded(pos) && (!(level.getBlockEntity(pos) instanceof MachineBlock.Machine station)
                        || !id.equals(station.controllerId))) removeStation(level, stop);
                }
                if (frames > 0 && !moving() && gateClear(level)) setGate(level, height, true);
            }
            if (!moving() || --nextStep > 0) return;
            nextStep = STEP_TICKS;
            if (!ready(level) || !clearRoute(level, target)) return;
            List<Entity> riders = riders(level);
            if (riders == null) return;
            int direction = Integer.signum(target - height);
            int next = height + direction;
            for (Entity rider : riders) {
                if (!riderHasClearance(level, rider, direction)) return;
                for (Entity passenger : rider.getIndirectPassengers()) {
                    if (!riderHasClearance(level, passenger, direction)) return;
                }
            }
            for (BlockPos pos : deck(height)) clear(level, pos);
            setDeck(level, next);
            for (Entity rider : riders) {
                rider.teleportRelative(0, direction, 0);
                rider.setOnGround(true);
                rider.resetFallDistance();
                for (Entity passenger : rider.getIndirectPassengers()) passenger.resetFallDistance();
                rider.getPassengers().forEach(rider::positionRider);
            }
            height = next;
            if (!moving()) setGate(level, height, true);
            owner.setChanged();
        }

        private boolean riderHasClearance(ServerLevel level, Entity rider, int direction) {
            AABB target = (rider instanceof Equipment vehicle ? vehicle.travelBounds() : rider.getBoundingBox())
                .move(0, direction, 0).deflate(0.001);
            if (direction < 0) target = target.setMinY(Math.max(target.minY, height + 1));
            if (target.minY >= target.maxY) return true;
            return !level.getBlockCollisions(rider, target).iterator().hasNext();
        }

        private boolean owns(ServerLevel level, BlockPos pos) {
            return level.isLoaded(pos) && level.getBlockEntity(pos) instanceof Link link && id.equals(link.id);
        }

        private void setDeck(ServerLevel level, int y) {
            for (BlockPos pos : deck(y)) put(level, pos, WarehouseMod.PLATFORM.get().defaultBlockState());
        }

        private void put(ServerLevel level, BlockPos pos, BlockState state) {
            level.setBlock(pos, state, Block.UPDATE_ALL);
            if (level.getBlockEntity(pos) instanceof Link link) {
                link.root = root();
                link.id = id;
                link.setChanged();
            }
        }

        private void removeStation(ServerLevel level, int stop) {
            if (!stops.remove(stop)) return;
            prefabStations.remove(stop);
            for (BlockPos pos : gates(stop, enclosed)) {
                if (!owns(level, pos)) continue;
                if (enclosed) put(level, pos, WarehouseMod.SHAFT_WALL.get().defaultBlockState());
                else clear(level, pos);
            }
            owner.setChanged();
        }

        void remove(ServerLevel level) {
            if (!installed) return;
            for (BlockPos pos : deck(height)) {
                if (owns(level, pos)) clear(level, pos);
            }
            if (enclosed) {
                int highest = frames > 0 ? frameTop(frames) - 2 : Math.max(root().getY(), enclosureTop);
                for (BlockPos pos : enclosure(highest)) {
                    if (owns(level, pos)) clear(level, pos);
                }
            }
            if (frames > 0) {
                BlockPos hoist = hoist(frames);
                if (owns(level, hoist)) clear(level, hoist);
                for (BlockPos threshold : entranceThreshold()) {
                    if (owns(level, threshold)) clear(level, threshold);
                }
                if (level.getGameRules().get(net.minecraft.world.level.gamerules.GameRules.BLOCK_DROPS)) {
                    Block.popResource(level, root(), new ItemStack(WarehouseMod.catalogItem("elevator_frame"), frames));
                }
            }
            for (int stop : stops) {
                for (BlockPos pos : gates(stop, enclosed)) {
                    if (owns(level, pos)) clear(level, pos);
                }
                BlockPos station = stationAt(stop);
                if (station != null && level.isLoaded(station) && level.getBlockEntity(station) instanceof MachineBlock.Machine machine
                    && id.equals(machine.controllerId)) {
                    machine.controller = null;
                    machine.controllerId = null;
                    machine.setChanged();
                }
            }
        }

        void save(ValueOutput output) {
            output.store("ShaftId", UUIDUtil.CODEC, id);
            output.store("Stops", Codec.INT.listOf(), List.copyOf(stops));
            output.putInt("Height", height);
            output.putInt("Target", target);
            output.putBoolean("Installed", installed);
            output.putBoolean("Enclosed", enclosed);
            output.putInt("EnclosureTop", enclosureTop);
            if (frames > 0) {
                output.putInt("Frames", frames);
                output.store("PrefabStations", BlockPos.CODEC.listOf(), List.copyOf(prefabStations.values()));
            }
        }

        void load(ValueInput input) {
            id = input.read("ShaftId", UUIDUtil.CODEC).orElse(id);
            int base = root().getY();
            height = Math.clamp(input.getIntOr("Height", base), base, base + MAX_RISE);
            target = Math.clamp(input.getIntOr("Target", height), base, base + MAX_RISE);
            installed = input.getBooleanOr("Installed", false);
            enclosed = input.getBooleanOr("Enclosed", false);
            enclosureTop = Math.clamp(input.getIntOr("EnclosureTop", base), base, base + MAX_RISE);
            frames = Math.clamp(input.getIntOr("Frames", 0), 0, MAX_FRAMES);
            prefabStations.clear();
            input.read("PrefabStations", BlockPos.CODEC.listOf()).orElse(List.of()).forEach(pos ->
                prefabStations.put(pos.getY() - 1, pos));
            stops.clear();
            input.read("Stops", Codec.INT.listOf()).orElse(List.of()).stream()
                .filter(stop -> stop >= base && stop <= base + MAX_RISE).distinct().limit(4).forEach(stops::add);
        }
    }

    private static void clear(ServerLevel level, BlockPos pos) {
        level.setBlock(pos, Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL | Block.UPDATE_SKIP_BLOCK_ENTITY_SIDEEFFECTS);
    }
}
