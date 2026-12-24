package org.ja4.warehousemod;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.function.Consumer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.FunctionGameTestInstance;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.gametest.framework.TestData;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.ProblemReporter;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Input;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.BlockItemStateProperties;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.item.component.ItemContainerContents;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.storage.TagValueInput;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.RegisterGameTestsEvent;
import net.neoforged.neoforge.registries.RegisterEvent;

@EventBusSubscriber(modid = WarehouseMod.ID)
final class WarehouseGameTests {
    private static final Map<String, Consumer<GameTestHelper>> TESTS = new LinkedHashMap<>();

    static {
        TESTS.put("bolted_bay", WarehouseGameTests::boltedBay);
        TESTS.put("frame_planner", WarehouseGameTests::framePlanner);
        TESTS.put("powered_roll_up_door", WarehouseGameTests::door);
        TESTS.put("sealed_pallet", WarehouseGameTests::pallet);
        TESTS.put("rack_removal", WarehouseGameTests::rack);
        TESTS.put("bulk_bundle_menu", WarehouseGameTests::bundle);
        TESTS.put("floor_markings", WarehouseGameTests::markings);
        TESTS.put("scissor_lift", WarehouseGameTests::scissor);
        TESTS.put("generator_and_dock", WarehouseGameTests::power);
        TESTS.put("loaded_freight_elevator", WarehouseGameTests::elevator);
        TESTS.put("survival_recipes", WarehouseGameTests::recipes);
    }

    @SubscribeEvent
    static void functions(RegisterEvent event) {
        TESTS.forEach((name, test) -> event.register(Registries.TEST_FUNCTION, WarehouseMod.id(name), () -> test));
    }

    @SubscribeEvent
    static void tests(RegisterGameTestsEvent event) {
        TESTS.forEach((name, test) -> {
            var id = WarehouseMod.id(name);
            var function = ResourceKey.create(Registries.TEST_FUNCTION, id);
            var environment = event.registerEnvironment(id);
            event.registerTest(id, new FunctionGameTestInstance(function,
                new TestData<>(environment, WarehouseMod.id("workshop"), 180, 1, true)));
        });
    }

    private static void boltedBay(GameTestHelper test) {
        ServerLevel level = test.getLevel();
        Player player = builder(test);
        BlockPos anchor = at(test, 3, 2, 3);
        var geometry = new BayBlock.Geometry(anchor, Direction.Axis.Z);
        var frame = geometry.perimeter();
        for (BlockPos pos : frame) level.setBlockAndUpdate(pos, WarehouseMod.BEAM.get().defaultBlockState());
        BlockPos bottom = geometry.cell(1, -1);
        test.assertTrue(place(player, BayBlock.Kind.PERSONNEL.kit(), bottom, Direction.UP) == InteractionResult.FAIL,
            "Unbolted frames must reject prefabricated panels");
        joinFrame(test, player, geometry);
        test.assertTrue(place(player, BayBlock.Kind.PERSONNEL.kit(), bottom, Direction.UP) == InteractionResult.SUCCESS,
            "A fully bolted frame must accept the personnel-door surround");
        test.assertTrue(level.getBlockState(anchor).is(WarehouseMod.BAY.get()), "The bay anchor should exist");
        var shape = level.getBlockState(anchor).getShape(level, anchor);
        test.assertTrue(shape.min(Direction.Axis.X) == -0.5 && shape.min(Direction.Axis.Y) == -0.5,
            "Panel edges meet both beam centerlines");
        test.assertTrue(level.getBlockState(geometry.cell(1, 0)).isAir(), "Vanilla door lower cell should be open");
        test.assertTrue(level.getBlockState(geometry.cell(1, 1)).isAir(), "Vanilla door upper cell should be open");
        test.assertTrue(place(player, new ItemStack(Items.OAK_DOOR), bottom, Direction.UP) == InteractionResult.SUCCESS,
            "The steel sill supports a vanilla door");
        test.assertTrue(level.getBlockState(geometry.cell(1, 0)).is(Blocks.OAK_DOOR), "The vanilla door occupies the surround");
        level.destroyBlock(bottom, true);
        test.assertTrue(geometry.cells(BayBlock.Kind.PERSONNEL).stream().allMatch(pos -> level.getBlockState(pos).isAir()),
            "Removing a required beam should dismantle the complete panel");
        test.assertTrue(itemCount(level, anchor, BayBlock.Kind.PERSONNEL.kit()) == 1, "Frame failure should drop exactly one kit");
        test.succeed();
    }

    private static void framePlanner(GameTestHelper test) {
        ServerLevel level = test.getLevel();
        Player player = builder(test);
        player.setYRot(180);
        ItemStack planner = new ItemStack(WarehouseMod.FRAME_PLANNER.get());
        ItemStack panels = BayBlock.Kind.WALL.kit().copyWithCount(2);
        player.setItemInHand(InteractionHand.OFF_HAND, panels);
        ItemStack beams = new ItemStack(WarehouseMod.BEAM.asItem(), 27);
        ItemStack bolts = new ItemStack(WarehouseMod.BOLT.get(), 28);
        player.getInventory().setItem(9, bolts);
        player.getInventory().setItem(10, beams);

        BlockPos corner = at(test, 4, 1, 6);
        var first = new BayBlock.Geometry(corner.east().above(), Direction.Axis.Z);
        BlockPos obstruction = first.cell(1, 1);
        level.setBlockAndUpdate(obstruction, Blocks.STONE.defaultBlockState());
        test.assertTrue(place(player, planner, corner.below(), Direction.UP) == InteractionResult.FAIL,
            "An obstructed panel cancels the entire placement");
        test.assertTrue(level.getBlockState(corner).isAir() && beams.getCount() == 27 && bolts.getCount() == 28 && panels.getCount() == 2,
            "Failed placement leaves both inventory and frame untouched");
        level.removeBlock(obstruction, false);
        player.getInventory().setItem(10, new ItemStack(WarehouseMod.BEAM.asItem(), 15));
        test.assertTrue(place(player, planner, corner.below(), Direction.UP) == InteractionResult.FAIL,
            "The planner requires materials for the entire bay");
        test.assertTrue(level.getBlockState(corner).isAir() && bolts.getCount() == 28 && panels.getCount() == 2,
            "Insufficient beams do not spend bolts or the panel");
        player.getInventory().setItem(10, beams);
        test.assertTrue(place(player, planner, corner.below(), Direction.UP) == InteractionResult.SUCCESS,
            "One use installs an entire wall from the player's inventory");
        test.assertTrue(first.completeFrame(level, first.perimeter()) && first.cells(BayBlock.Kind.WALL).stream()
            .allMatch(pos -> level.getBlockState(pos).is(WarehouseMod.BAY.get())), "The beams are bolted and the panel is installed");
        test.assertTrue(beams.getCount() == 11 && bolts.getCount() == 12 && panels.getCount() == 1,
            "The first bay uses sixteen beams, sixteen bolts, and one panel");

        BlockPos sharedCorner = corner.east(4);
        var second = new BayBlock.Geometry(sharedCorner.east().above(), Direction.Axis.Z);
        test.assertTrue(place(player, planner, sharedCorner, Direction.EAST) == InteractionResult.SUCCESS,
            "Another use on the corner extends the wall");
        test.assertTrue(second.completeFrame(level, second.perimeter()) && first.completeFrame(level, first.perimeter()),
            "Both frames remain bolted along their shared edge");
        test.assertTrue(player.getInventory().getItem(10).isEmpty() && player.getInventory().getItem(9).isEmpty()
            && panels.isEmpty(), "The second bay uses only eleven new beams and twelve bolts");

        player.getInventory().setItem(9, new ItemStack(WarehouseMod.BOLT.get(), 16));
        player.getInventory().setItem(10, new ItemStack(WarehouseMod.BEAM.asItem(), 16));
        player.setItemInHand(InteractionHand.OFF_HAND, BayBlock.Kind.ROOF.kit());
        BlockPos roofCorner = at(test, 4, 7, 6);
        level.setBlockAndUpdate(roofCorner.below(), Blocks.STONE.defaultBlockState());
        var roof = new BayBlock.Geometry(roofCorner.north(3).east(), Direction.Axis.Y);
        test.assertTrue(place(player, planner, roofCorner.below(), Direction.UP) == InteractionResult.SUCCESS
            && roof.completeFrame(level, roof.perimeter())
            && level.getBlockState(roof.anchor()).getValue(BayBlock.KIND) == BayBlock.Kind.ROOF,
            "A roof kit makes a horizontal bay even when the planner is in wall mode");
        test.succeed();
    }

    private static void door(GameTestHelper test) {
        ServerLevel level = test.getLevel();
        Player player = builder(test);
        BlockPos anchor = at(test, 3, 2, 3);
        var geometry = new BayBlock.Geometry(anchor, Direction.Axis.Z);
        for (BlockPos pos : geometry.perimeter()) level.setBlockAndUpdate(pos, WarehouseMod.BEAM.get().defaultBlockState());
        joinFrame(test, player, geometry);
        place(player, BayBlock.Kind.DOOR.kit(), geometry.cell(1, -1), Direction.UP);
        var door = (BayBlock.Part) level.getBlockEntity(anchor);
        test.assertFalse(door.toggle(level, true), "A door cannot open without charge");
        door.powerPort().restore(250);
        test.assertTrue(door.toggle(level, true), "A powered door should open");
        var obstruction = new Equipment(WarehouseMod.VEHICLE.get(), level);
        obstruction.setPos(Vec3.atBottomCenterOf(geometry.cell(1, 0)));
        level.addFreshEntity(obstruction);
        test.assertFalse(door.toggle(level, false), "A door must stay open while a vehicle obstructs the opening");
        test.assertTrue(door.powerPort().getAmountAsInt() == 150, "An obstructed close should leave energy unchanged");
        obstruction.discard();
        test.assertTrue(door.toggle(level, false), "The door can close after the obstruction is removed");
        test.succeed();
    }

    private static void pallet(GameTestHelper test) {
        ServerLevel level = test.getLevel();
        Player player = builder(test);
        BlockPos floor = at(test, 3, 1, 3);
        ItemStack original = loadedPallet();
        test.assertTrue(place(player, original.copy(), floor.below(), Direction.UP) == InteractionResult.SUCCESS,
            "The pallet item should place through its normal item-use entry point");
        var storage = CargoBlock.storage(level, floor);
        ItemStack cargo = storage.take(level);
        test.assertTrue(ItemStack.matches(original, cargo), "Handling preserves every bit of the sealed cargo stack");
        test.assertTrue(level.getBlockState(floor).isAir(), "Taking the floor pallet removes the old owner");
        test.assertTrue(CargoBlock.putOnFloor(level, floor.east(), cargo), "The retrieved pallet can be staged again");
        level.destroyBlock(floor.east(), true);
        test.assertTrue(itemCount(level, floor.east(), original) == 1, "Breaking the staged pallet drops its cargo exactly once");
        test.succeed();
    }

    private static void rack(GameTestHelper test) {
        ServerLevel level = test.getLevel();
        Player player = builder(test);
        BlockPos bottom = at(test, 3, 1, 3);
        test.assertTrue(place(player, new ItemStack(WarehouseMod.catalogItem("rack")), bottom.below(), Direction.UP) == InteractionResult.SUCCESS,
            "A rack kit installs three shelf levels");
        BlockPos adjacent = bottom.east(3);
        test.assertTrue(place(player, new ItemStack(WarehouseMod.catalogItem("rack")), adjacent.below(), Direction.UP)
            == InteractionResult.SUCCESS, "Rack bays can sit directly beside each other");
        for (int x = -1; x <= 1; x++) {
            for (int height = 0; height < 3; height++) {
                var shelf = CargoBlock.storage(level, bottom.east(x).above(height));
                test.assertTrue(shelf != null && shelf.available(), "All nine positions have an independent pallet slot at "
                    + bottom.east(x).above(height) + " state=" + level.getBlockState(bottom.east(x).above(height)));
            }
        }
        ItemStack pallet = loadedPallet();
        CargoBlock.storage(level, bottom.east().above(2)).setPallet(pallet);
        level.destroyBlock(bottom.above(1), true);
        for (int x = -1; x <= 1; x++) {
            for (int height = 0; height < 3; height++) {
                test.assertTrue(level.getBlockState(bottom.east(x).above(height)).isAir(), "Breaking a shelf removes only its bay");
                test.assertTrue(level.getBlockState(adjacent.east(x).above(height)).is(WarehouseMod.RACK.get()),
                    "The adjacent bay is independent");
            }
        }
        test.assertTrue(itemCount(level, bottom.above(), pallet) == 1, "A loaded shelf drops exactly one intact pallet");
        test.assertTrue(itemCount(level, bottom.above(), new ItemStack(WarehouseMod.catalogItem("rack"))) == 1,
            "The rack kit is recovered once");
        test.succeed();
    }

    private static void bundle(GameTestHelper test) {
        ServerLevel level = test.getLevel();
        ServerPlayer player = test.makeMockServerPlayerInLevel();
        try {
            BlockPos floor = at(test, 4, 1, 4);
            player.setPos(Vec3.atBottomCenterOf(floor.west(2)));
            place(player, new ItemStack(WarehouseMod.PALLET.get()), floor.below(), Direction.UP);
            ItemStack straps = new ItemStack(WarehouseMod.STRAPS.get());
            level.getBlockState(floor).useItemOn(straps, level, player, InteractionHand.MAIN_HAND, hit(floor, Direction.UP));
            level.getBlockState(floor).useWithoutItem(level, player, hit(floor, Direction.UP));
            test.assertTrue(player.containerMenu != player.inventoryMenu, "A staged bundle has a cargo menu");
            var menu = player.containerMenu;
            ItemStack logs = new ItemStack(Items.OAK_LOG, 64);
            test.assertTrue(menu.getSlot(0).mayPlace(logs), "A bulk bundle accepts tagged logs");
            menu.getSlot(0).setByPlayer(logs);
            test.assertFalse(menu.getSlot(1).mayPlace(new ItemStack(Items.BIRCH_LOG)), "A bundle accepts one material at a time");
            test.assertFalse(menu.getSlot(1).mayPlace(new ItemStack(Items.DIAMOND)), "Loose valuables belong in mixed crates");
            test.assertFalse(menu.getSlot(4).mayPlace(logs), "A bundle has four cargo slots");
            var storage = CargoBlock.storage(level, floor);
            test.assertTrue(storage.take(level).isEmpty(), "Another operator cannot move an open pallet");
            player.closeContainer();
            ItemStack taken = storage.take(level);
            test.assertTrue(CargoBlock.Load.of(taken) == CargoBlock.Load.BUNDLE, "The moving pallet retains its bundle");
            test.assertTrue(taken.get(DataComponents.CONTAINER).equals(ItemContainerContents.fromItems(java.util.List.of(logs))),
                "The serializable pallet retains the exact log count");
            test.assertTrue(storage.take(level).isEmpty(), "A second pickup cannot duplicate a moved bundle");
            test.succeed();
        } finally {
            level.getServer().getPlayerList().remove(player);
        }
    }

    private static void markings(GameTestHelper test) {
        ServerLevel level = test.getLevel();
        Player player = builder(test);
        BlockPos mark = at(test, 4, 1, 4);
        ItemStack marking = new ItemStack(WarehouseMod.catalogItem("marking_arrow"));
        marking.set(DataComponents.BLOCK_STATE, BlockItemStateProperties.EMPTY.with(MarkingBlock.COLOR, net.minecraft.world.item.DyeColor.BLUE));
        place(player, marking.copy(), mark.below(), Direction.UP);
        var state = level.getBlockState(mark);
        test.assertTrue(state.getValue(MarkingBlock.COLOR) == net.minecraft.world.item.DyeColor.BLUE, "Crafted marking retains its dye");
        test.assertTrue(state.getCollisionShape(level, mark).isEmpty(), "Markings do not bump vehicles");
        level.destroyBlock(mark, true);
        test.assertTrue(itemCount(level, mark, marking) == 1, "Recovering a marking retains its pattern and dye");
        test.succeed();
    }

    private static void scissor(GameTestHelper test) {
        ServerLevel level = test.getLevel();
        ServerPlayer operator = test.makeMockServerPlayerInLevel();
        BlockPos pos = at(test, 6, 1, 6);
        operator.setPos(Vec3.atBottomCenterOf(pos.west(2)));
        place(operator, new ItemStack(WarehouseMod.catalogItem("tall_scissor_lift")), pos.below(), Direction.UP);
        Equipment lift = level.getEntitiesOfClass(Equipment.class, new AABB(pos)).getFirst();
        lift.setOnGround(true);
        lift.charge(600);
        test.assertTrue(operator.startRiding(lift), "A player can board a scissor lift");
        lift.positionRider(operator);
        lift.receive(Equipment.Controls.UP);
        for (int time : new int[]{15, 30, 45, 60}) {
            test.runAtTickTime(time, () -> lift.receive(Equipment.Controls.UP));
        }
        test.runAtTickTime(70, () -> {
            test.assertTrue(Math.abs(lift.extension() - 6) < 0.01, "The tall lift reaches six blocks");
            test.assertTrue(operator.getY() > lift.getY() + 6, "The operator rides up on the platform");
            test.assertTrue(lift.energy() == 0, "Raising the platform spends the battery charge");
            lift.receive(Equipment.Controls.DOWN);
        });
        for (int time : new int[]{85, 100, 115, 130}) {
            test.runAtTickTime(time, () -> lift.receive(Equipment.Controls.DOWN));
        }
        test.runAtTickTime(140, () -> {
            try {
                test.assertTrue(lift.stowed(), "The depleted lift can lower and stow");
                test.succeed();
            } finally {
                operator.stopRiding();
                level.getServer().getPlayerList().remove(operator);
            }
        });
    }

    private static void power(GameTestHelper test) {
        ServerLevel level = test.getLevel();
        Player player = builder(test);
        BlockPos generator = at(test, 3, 1, 3);
        BlockPos dock = generator.east();
        level.setBlockAndUpdate(generator, WarehouseMod.GENERATOR.get().defaultBlockState());
        level.setBlockAndUpdate(dock, WarehouseMod.DOCK.get().defaultBlockState());
        ItemStack coal = new ItemStack(Items.COAL);
        level.getBlockState(generator).useItemOn(coal, level, player, InteractionHand.MAIN_HAND, hit(generator, Direction.UP));
        test.assertTrue(coal.isEmpty(), "Fuel insertion consumes the vanilla fuel");
        BlockPos parking = dock.east(2);
        test.assertTrue(place(player, new ItemStack(WarehouseMod.catalogItem("forklift")), parking.below(), Direction.UP)
            == InteractionResult.SUCCESS, "A forklift can deploy next to the charger");
        var vehicles = level.getEntitiesOfClass(Equipment.class, new AABB(parking));
        test.assertTrue(!vehicles.isEmpty(), "The deployed forklift is present");
        Equipment vehicle = vehicles.getFirst();
        test.succeedWhen(() -> test.assertTrue(vehicle.energy() >= 120,
            "A vanilla-fuel generator powers a dock and charges an unoccupied forklift"));
    }

    private static void elevator(GameTestHelper test) {
        ServerLevel level = test.getLevel();
        Player player = builder(test);
        BlockPos base = at(test, 5, 1, 5);
        BlockPos lobbyLeft = base.east(2);
        BlockPos deckCenter = base.south(2);
        int rise = 5;
        var facing = BlockStateProperties.HORIZONTAL_FACING;
        level.setBlockAndUpdate(base, WarehouseMod.ELEVATOR.get().defaultBlockState().setValue(facing, Direction.SOUTH));
        for (int side = -1; side <= 1; side++) {
            for (int depth = 0; depth <= 3; depth++) {
                level.setBlockAndUpdate(base.east(side).above(rise).north(depth),
                    (depth % 2 == 0 ? Blocks.STONE : Blocks.POLISHED_ANDESITE).defaultBlockState());
            }
            if (side != 0) level.setBlockAndUpdate(base.east(side), Blocks.STONE.defaultBlockState());
        }
        BlockPos upperRack = base.north(2).above(rise + 1);
        place(player, new ItemStack(WarehouseMod.catalogItem("rack")), upperRack.below(), Direction.UP);
        BlockPos lower = lobbyLeft.above();
        BlockPos upper = lower.above(rise);
        for (BlockPos station : new BlockPos[]{lower, upper}) {
            level.setBlockAndUpdate(station, WarehouseMod.STATION.get().defaultBlockState().setValue(facing, Direction.SOUTH));
            if (station.equals(lower)) {
                test.assertFalse(ElevatorBlocks.link(level, base, machine(level, station), player), "The lift requires an installed winch");
                level.setBlockAndUpdate(base.below(), WarehouseMod.WINCH.get().defaultBlockState());
            }
            test.assertTrue(ElevatorBlocks.link(level, base, machine(level, station), player), "Each landing links to the shaft");
        }
        // Stage a loaded pallet and transfer it from the floor with the vehicle's real fork logic.
        test.assertTrue(level.getBlockState(deckCenter.east(2).above()).is(WarehouseMod.SHAFT_WALL.get()), "One side is enclosed");
        test.assertTrue(level.getBlockState(deckCenter.west(2).above()).is(WarehouseMod.SHAFT_WALL.get()), "The opposite side is enclosed");
        test.assertTrue(level.getBlockState(base.south(4).above()).is(WarehouseMod.GATE.get()), "The rear has a landing gate");
        place(player, new ItemStack(WarehouseMod.catalogItem("forklift")), deckCenter, Direction.UP);
        Equipment forklift = level.getEntitiesOfClass(Equipment.class, new AABB(deckCenter.above())).getFirst();
        forklift.setPos(forklift.position().add(0, 0, -0.18));
        BlockPos staging = deckCenter.south().above();
        test.assertTrue(CargoBlock.putOnFloor(level, staging, loadedPallet()), "Stage the incoming pallet");
        forklift.setYRot(0);
        forklift.setOnGround(true);
        forklift.charge(2000);
        forklift.transferPallet(level, player);
        test.assertTrue(forklift.load() == CargoBlock.Load.CRATE, "Fork transfer picks up the loaded crate");
        test.assertFalse(ElevatorBlocks.requestFromPlatform(level, forklift, true), "The elevator cannot leave without energy");
        var machine = machine(level, base);
        machine.energy.restore(750);
        BlockPos obstacle = deckCenter.above(4);
        level.setBlockAndUpdate(obstacle, Blocks.STONE.defaultBlockState());
        test.assertFalse(ElevatorBlocks.requestFromPlatform(level, forklift, true), "The elevator rejects an obstructed shaft");
        level.removeBlock(obstacle, false);
        ServerPlayer driver = test.makeMockServerPlayerInLevel();
        driver.setPos(Vec3.atBottomCenterOf(base.west(3).above()));
        test.assertTrue(driver.startRiding(forklift), "The driver boards the loaded forklift");
        forklift.positionRider(driver);
        MachineMenu.open(driver, machine);
        driver.setShiftKeyDown(true);
        driver.rideTick();
        test.assertTrue(driver.getVehicle() == forklift, "Shift in the elevator menu keeps the player seated");
        driver.setShiftKeyDown(false);
        test.assertTrue(driver.containerMenu.clickMenuButton(driver, MachineMenu.UP), "The upper floor button starts the lift");
        driver.closeContainer();
        test.assertTrue(machine.energy.getAmountAsInt() == 250, "Starting the trip reserves only the required energy");
        test.runAtTickTime(10, () -> {
            var saved = machine.saveWithoutMetadata(level.registryAccess());
            level.removeBlockEntity(base);
            var restored = new MachineBlock.Machine(base, level.getBlockState(base));
            restored.loadWithComponents(TagValueInput.create(ProblemReporter.DISCARDING, level.registryAccess(), saved));
            level.setBlockEntity(restored);
        });
        test.runAtTickTime(40, () -> {
            test.assertTrue(level.getBlockState(deckCenter.above(rise)).is(WarehouseMod.PLATFORM.get()), "The platform arrives upstairs");
            test.assertTrue(Math.abs(forklift.getY() - (deckCenter.getY() + rise + 1)) < 0.1, "The same vehicle arrives with the platform");
            test.assertTrue(forklift.load() == CargoBlock.Load.CRATE, "The forklift retains the crate throughout the elevator trip");
            test.assertTrue(level.getBlockState(base.above(rise + 1)).getValue(BlockStateProperties.OPEN), "The destination gate opens on arrival");
            test.assertTrue(machine(level, base).energy.getAmountAsInt() == 250, "A reload does not charge for the trip twice");
            test.assertTrue(driver.getVehicle() == forklift && driver.getY() > forklift.getY(), "The driver remains on the forklift");
            driver.setLastClientInput(new Input(false, true, false, false, false, false, false));
        });
        test.succeedWhen(() -> {
            test.assertTrue(forklift.getZ() < base.getZ(), "The loaded vehicle can drive off the platform");
            try {
                driver.setLastClientInput(Input.EMPTY);
                forklift.setYRot(180);
                forklift.transferPallet(level, driver);
                ItemStack staged = CargoBlock.storage(level, upperRack).take(level);
                test.assertTrue(ItemStack.matches(staged, loadedPallet()), "The upstairs rack receives the original mixed cargo");
            } finally {
                driver.stopRiding();
                level.getServer().getPlayerList().remove(driver);
            }
        });
    }

    private static void recipes(GameTestHelper test) {
        var recipes = test.getLevel().getServer().getRecipeManager();
        for (String name : new String[]{"steel_sheet", "bolt", "wall_panel", "rack", "forklift", "elevator_controller",
                "warehouse_guide", "markings_blue"}) {
            var key = ResourceKey.create(Registries.RECIPE, WarehouseMod.id(name));
            test.assertTrue(recipes.byKey(key).isPresent(), "Survival recipe is loaded: " + name);
        }
        test.succeed();
    }

    private static MachineBlock.Machine machine(ServerLevel level, BlockPos pos) {
        return (MachineBlock.Machine) level.getBlockEntity(pos);
    }

    private static void joinFrame(GameTestHelper test, Player player, BayBlock.Geometry bay) {
        var frame = bay.perimeter();
        for (int index = 0; index < frame.size(); index++) {
            BlockPos from = frame.get(index);
            BlockPos to = frame.get((index + 1) % frame.size());
            Direction direction = Direction.getApproximateNearest(to.getX() - from.getX(), to.getY() - from.getY(), to.getZ() - from.getZ());
            test.assertTrue(place(player, new ItemStack(WarehouseMod.WRENCH.get()), from, direction) == InteractionResult.SUCCESS,
                "Wrench joins two adjacent beams at " + from);
        }
    }

    private static Player builder(GameTestHelper test) {
        Player player = test.makeMockPlayer(GameType.SURVIVAL);
        player.setPos(Vec3.atBottomCenterOf(at(test, 1, 1, 1)));
        player.setYRot(0);
        player.getInventory().setItem(9, new ItemStack(WarehouseMod.BOLT.get(), 64));
        return player;
    }

    private static BlockPos at(GameTestHelper test, int x, int y, int z) {
        return test.absolutePos(new BlockPos(x, y, z));
    }

    private static InteractionResult place(Player player, ItemStack stack, BlockPos pos, Direction side) {
        player.setItemInHand(InteractionHand.MAIN_HAND, stack);
        return stack.getItem().useOn(new UseOnContext(player, InteractionHand.MAIN_HAND, hit(pos, side)));
    }

    private static BlockHitResult hit(BlockPos pos, Direction side) {
        return new BlockHitResult(Vec3.atCenterOf(pos).relative(side, 0.49), side, pos, false);
    }

    private static ItemStack loadedPallet() {
        ItemStack pallet = new ItemStack(WarehouseMod.PALLET.get());
        CompoundTag data = new CompoundTag();
        data.putString("Package", "crate");
        pallet.set(DataComponents.CUSTOM_DATA, CustomData.of(data));
        ItemStack named = new ItemStack(Items.DIAMOND, 11);
        named.set(DataComponents.CUSTOM_NAME, net.minecraft.network.chat.Component.literal("Inventory check"));
        pallet.set(DataComponents.CONTAINER, ItemContainerContents.fromItems(java.util.List.of(named, new ItemStack(Items.OAK_LOG, 17))));
        return pallet;
    }

    private static int itemCount(ServerLevel level, BlockPos pos, ItemStack stack) {
        return level.getEntitiesOfClass(ItemEntity.class, new AABB(pos).inflate(4),
            drop -> ItemStack.isSameItemSameComponents(drop.getItem(), stack)).stream().mapToInt(drop -> drop.getItem().getCount()).sum();
    }
}
