package org.ja4.warehousemod;

import java.util.LinkedHashMap;
import java.util.List;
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
import net.minecraft.world.level.block.state.properties.SlabType;
import net.minecraft.world.level.storage.TagValueInput;
import net.minecraft.world.level.storage.TagValueOutput;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.event.RegisterGameTestsEvent;
import net.neoforged.neoforge.registries.RegisterEvent;

@EventBusSubscriber(modid = WarehouseMod.ID)
final class WarehouseGameTests {
    private static final Map<String, Consumer<GameTestHelper>> TESTS = new LinkedHashMap<>();

    static {
        TESTS.put("bolted_bay", WarehouseGameTests::boltedBay);
        TESTS.put("frame_planner", WarehouseGameTests::framePlanner);
        TESTS.put("roof_from_scissor_lift", WarehouseGameTests::roofFromScissorLift);
        TESTS.put("roll_up_door", WarehouseGameTests::door);
        TESTS.put("equipment_spawn_collision", WarehouseGameTests::equipmentSpawnCollision);
        TESTS.put("sealed_pallet", WarehouseGameTests::pallet);
        TESTS.put("rack_removal", WarehouseGameTests::rack);
        TESTS.put("stacked_rack", WarehouseGameTests::stackedRack);
        TESTS.put("high_bay_light", WarehouseGameTests::highBayLight);
        TESTS.put("bulk_bundle_menu", WarehouseGameTests::bundle);
        TESTS.put("floor_markings", WarehouseGameTests::markings);
        TESTS.put("scissor_lift", WarehouseGameTests::scissor);
        TESTS.put("raised_scissor_travel", WarehouseGameTests::raisedScissorTravel);
        TESTS.put("raised_forklift_travel", WarehouseGameTests::raisedForkliftTravel);
        TESTS.put("generator_and_dock", WarehouseGameTests::power);
        TESTS.put("loaded_freight_elevator", WarehouseGameTests::elevator);
        TESTS.put("prefab_freight_elevator", WarehouseGameTests::prefabElevator);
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
        BlockPos lower = geometry.cell(1, 0);
        level.destroyBlock(lower, false);
        player.setYRot(90);
        test.assertTrue(place(player, new ItemStack(WarehouseMod.PERSONNEL_DOOR.asItem()), bottom, Direction.UP).consumesAction(),
            "The centered door installs in the same surround");
        for (BlockPos half : List.of(lower, lower.above())) {
            var door = level.getBlockState(half);
            var leaf = door.getCollisionShape(level, half);
            test.assertTrue(door.is(WarehouseMod.PERSONNEL_DOOR.get()) && leaf.min(Direction.Axis.Z) == 7 / 16.0
                && leaf.max(Direction.Axis.Z) == 9 / 16.0, "Both halves align flush with the wall even when placed at an angle");
        }
        level.getBlockState(lower.above()).useWithoutItem(level, player, hit(lower.above(), Direction.NORTH));
        for (BlockPos half : List.of(lower, lower.above())) {
            var door = level.getBlockState(half);
            var leaf = door.getCollisionShape(level, half);
            test.assertTrue(door.getValue(BlockStateProperties.OPEN) && leaf.max(Direction.Axis.X) - leaf.min(Direction.Axis.X) == 3 / 16.0,
                "Using the upper half opens both halves and clears the middle of the entrance");
        }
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

        BlockPos corner = at(test, 4, 2, 6);
        level.setBlockAndUpdate(corner.below(), Blocks.STONE.defaultBlockState());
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
        test.assertTrue(first.completeFrame(level) && first.cells(BayBlock.Kind.WALL).stream()
            .allMatch(pos -> level.getBlockState(pos).is(WarehouseMod.BAY.get())), "The beams are bolted and the panel is installed");
        test.assertTrue(beams.getCount() == 11 && bolts.getCount() == 12 && panels.getCount() == 1,
            "The first bay uses sixteen beams, sixteen bolts, and one panel");

        BlockPos sharedCorner = corner.east(4);
        var second = new BayBlock.Geometry(sharedCorner.east().above(), Direction.Axis.Z);
        test.assertTrue(place(player, planner, sharedCorner, Direction.EAST) == InteractionResult.SUCCESS,
            "Another use on the corner extends the wall");
        test.assertTrue(second.completeFrame(level) && first.completeFrame(level),
            "Both frames remain bolted along their shared edge");
        test.assertTrue(player.getInventory().getItem(10).isEmpty() && player.getInventory().getItem(9).isEmpty()
            && panels.isEmpty(), "The second bay uses only eleven new beams and twelve bolts");

        player.getInventory().setItem(9, new ItemStack(WarehouseMod.BOLT.get(), 12));
        player.getInventory().setItem(10, new ItemStack(WarehouseMod.BEAM.asItem(), 11));
        player.setItemInHand(InteractionHand.OFF_HAND, BayBlock.Kind.CEILING.kit());
        BlockPos header = corner.above(4);
        var ceiling = new BayBlock.Geometry(header.north(3).east(), Direction.Axis.Y);
        test.assertTrue(place(player, planner, header, Direction.DOWN) == InteractionResult.SUCCESS
            && ceiling.completeFrame(level)
            && level.getBlockState(ceiling.anchor()).getValue(BayBlock.KIND) == BayBlock.Kind.CEILING,
            "Clicking the underside of the wall header installs a ceiling on its shared frame edge");
        test.assertTrue(level.getBlockState(ceiling.anchor()).getShape(level, ceiling.anchor()).max(Direction.Axis.Y) == 3 / 16.0,
            "The ceiling panel hangs on the lower face of the frame");

        player.getInventory().setItem(9, new ItemStack(WarehouseMod.BOLT.get(), 17));
        player.getInventory().setItem(10, new ItemStack(WarehouseMod.BEAM.asItem(), 18));
        player.setItemInHand(InteractionHand.OFF_HAND, BayBlock.Kind.WALL.kit());
        BlockPos ground = at(test, 4, 0, 11);
        var grounded = new BayBlock.Geometry(ground.east().above(), Direction.Axis.Z);
        test.assertTrue(place(player, planner, ground, Direction.UP) == InteractionResult.SUCCESS
            && grounded.grounded(level) && grounded.completeFrame(level), "A solid floor takes the place of the bottom beam");
        test.assertTrue(level.getBlockState(grounded.anchor()).is(WarehouseMod.BAY.get())
            && level.getBlockState(ground.east()).is(Blocks.STONE), "The wall sits flush on the original floor");
        test.assertTrue(player.getInventory().getItem(10).getCount() == 7 && player.getInventory().getItem(9).getCount() == 7,
            "The grounded wall uses eleven beams and ten bolts");
        test.assertTrue(place(player, planner, ground.east(4).above(), Direction.EAST) == InteractionResult.SUCCESS,
            "Clicking the bottom of an existing upright extends the grounded wall");
        test.assertTrue(player.getInventory().getItem(10).isEmpty() && player.getInventory().getItem(9).isEmpty(),
            "The adjacent grounded wall shares the upright");
        level.removeBlock(ground.east(2), false);
        var unsupportedPanel = (BayBlock.Part) level.getBlockEntity(grounded.anchor());
        test.assertFalse(unsupportedPanel.validate(level), "A gap in the foundation invalidates the open-bottom frame");
        test.succeed();
    }

    private static void roofFromScissorLift(GameTestHelper test) {
        ServerLevel level = test.getLevel();
        Player builder = builder(test);
        var roof = new BayBlock.Geometry(at(test, 5, 8, 5), Direction.Axis.Y);
        var upperRoof = new BayBlock.Geometry(roof.anchor().above(), Direction.Axis.Y);
        for (var frame : List.of(roof, upperRoof)) {
            for (BlockPos beam : frame.perimeter()) level.setBlockAndUpdate(beam, WarehouseMod.BEAM.get().defaultBlockState());
            joinFrame(test, builder, frame);
        }

        BlockPos center = roof.cell(1, 1);
        BlockPos parking = center.below(7);
        test.assertTrue(place(builder, new ItemStack(WarehouseMod.catalogItem("compact_scissor_lift")), parking.below(), Direction.UP)
            == InteractionResult.SUCCESS, "The scissor lift can park under the center of the roof");
        Equipment lift = level.getEntitiesOfClass(Equipment.class, new AABB(parking)).getFirst();
        Player operator = builder;
        try {
            operator.setPos(Vec3.atBottomCenterOf(parking.west(2)));
            test.assertTrue(operator.startRiding(lift), "The operator boards the lift");
            lift.positionRider(operator);
            operator.setXRot(-90);
            ItemStack kit = BayBlock.Kind.ROOF.kit();
            operator.setItemInHand(InteractionHand.MAIN_HAND, kit);
            test.assertTrue(kit.use(level, operator, InteractionHand.MAIN_HAND) == InteractionResult.PASS && kit.getCount() == 1,
                "The roof stays out of normal reach with the lift lowered");

            CompoundTag state = new CompoundTag();
            state.putInt("Kind", Equipment.Kind.COMPACT_LIFT.ordinal());
            state.putFloat("Extension", 3);
            lift.readAdditionalSaveData(TagValueInput.create(ProblemReporter.DISCARDING, level.registryAccess(), state));
            lift.positionRider(operator);
            level.setBlockAndUpdate(center.below(), Blocks.STONE.defaultBlockState());
            test.assertTrue(kit.use(level, operator, InteractionHand.MAIN_HAND) == InteractionResult.PASS && kit.getCount() == 1,
                "A block between the rider and the roof stops targeting");
            level.removeBlock(center.below(), false);

            BlockPos obstruction = roof.cell(0, 0);
            level.setBlockAndUpdate(obstruction, Blocks.STONE.defaultBlockState());
            test.assertTrue(kit.use(level, operator, InteractionHand.MAIN_HAND) == InteractionResult.FAIL && kit.getCount() == 1
                && level.getBlockState(upperRoof.cell(1, 1)).isAir(), "An obstructed lower bay keeps the kit and does not select the roof above it");
            level.removeBlock(obstruction, false);

            test.assertTrue(kit.use(level, operator, InteractionHand.MAIN_HAND).consumesAction() && kit.isEmpty(),
                "Right-clicking upward from the center of the lift fits the roof");
            test.assertTrue(roof.cells(BayBlock.Kind.ROOF).stream().allMatch(pos -> level.getBlockState(pos).is(WarehouseMod.BAY.get()))
                && level.getBlockState(upperRoof.cell(1, 1)).isAir(), "Only the nearest roof bay is filled");
            test.succeed();
        } finally {
            operator.stopRiding();
        }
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
        door.powerPort().restore(250);
        test.assertTrue(door.toggle(level, true), "A powered door should open");
        test.assertTrue(geometry.cells(BayBlock.Kind.DOOR).stream().allMatch(pos ->
            level.getBlockState(pos).getValue(BlockStateProperties.OPEN)), "Powered opening clears every row immediately");
        var obstruction = new Equipment(WarehouseMod.VEHICLE.get(), level);
        obstruction.setPos(Vec3.atBottomCenterOf(geometry.cell(1, 0)));
        level.addFreshEntity(obstruction);
        test.assertFalse(door.toggle(level, false), "A door must stay open while a vehicle obstructs the opening");
        test.assertTrue(door.powerPort().getAmountAsInt() == 150, "An obstructed close should leave energy unchanged");
        obstruction.discard();
        test.assertTrue(door.toggle(level, false), "The door can close after the obstruction is removed");
        test.assertFalse(level.getBlockState(anchor).getValue(BlockStateProperties.OPEN), "Powered closing is immediate");

        BlockPos upper = geometry.cell(0, 2);
        BlockPos bottom = geometry.cell(1, 0);
        BlockPos signal = geometry.cell(2, 0).south();
        var panel = WarehouseMod.BAY.get();
        test.assertTrue(panel.useWithoutItem(level.getBlockState(upper), level, upper, player, hit(upper, Direction.NORTH))
            == InteractionResult.SUCCESS, "Right-clicking the door starts manual movement with less than 100 FE");
        level.setBlockAndUpdate(signal, Blocks.REDSTONE_BLOCK.defaultBlockState());
        test.runAtTickTime(10, () -> test.assertFalse(level.getBlockState(bottom).getValue(BlockStateProperties.OPEN),
            "Manual opening takes time"));
        test.runAtTickTime(25, () -> {
            test.assertTrue(level.getBlockState(bottom).getValue(BlockStateProperties.OPEN), "The bottom row opens first");
            test.assertFalse(level.getBlockState(bottom.above()).getValue(BlockStateProperties.OPEN), "The middle row is still closed");
        });
        test.runAtTickTime(65, () -> {
            test.assertTrue(level.getBlockState(upper).getValue(BlockStateProperties.OPEN), "The manual door opens all the way");
            test.assertTrue(door.powerPort().getAmountAsInt() == 50, "Manual movement uses no energy");
            level.removeBlock(signal, false);
        });

        var lateObstruction = new Equipment(WarehouseMod.VEHICLE.get(), level);
        test.runAtTickTime(100, () -> {
            test.assertFalse(level.getBlockState(upper).getValue(BlockStateProperties.OPEN), "Removing redstone starts manual closing from the top");
            lateObstruction.setPos(Vec3.atBottomCenterOf(bottom));
            level.addFreshEntity(lateObstruction);
        });
        test.runAtTickTime(125, () -> {
            test.assertTrue(level.getBlockState(bottom.above()).getValue(BlockStateProperties.OPEN), "Manual closing pauses for a vehicle entering the doorway");
            lateObstruction.discard();
        });
        test.runAtTickTime(155, () -> {
            test.assertTrue(geometry.cells(BayBlock.Kind.DOOR).stream().noneMatch(pos ->
                level.getBlockState(pos).getValue(BlockStateProperties.OPEN)), "Manual closing finishes once the opening is clear");
            test.assertTrue(door.powerPort().getAmountAsInt() == 50, "Manual opening and closing preserve the stored charge");
            test.succeed();
        });
    }

    private static void equipmentSpawnCollision(GameTestHelper test) {
        ServerLevel level = test.getLevel();
        var equipment = new Equipment(WarehouseMod.VEHICLE.get(), level);
        equipment.setPos(Vec3.atBottomCenterOf(at(test, 6, 1, 6)));
        test.assertTrue(level.addFreshEntity(equipment), "Equipment should spawn in the workshop");
        test.assertFalse(level.getEntityCollisions(null, equipment.getBoundingBox()).isEmpty(),
            "Equipment must obstruct a spawn collision check without a querying entity");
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

    private static void stackedRack(GameTestHelper test) {
        ServerLevel level = test.getLevel();
        Player player = builder(test);
        BlockPos base = at(test, 5, 1, 5);
        BlockPos upper = base.above(3);
        ItemStack kits = new ItemStack(WarehouseMod.catalogItem("rack"), 3);
        test.assertTrue(place(player, kits, base.below(), Direction.UP) == InteractionResult.SUCCESS, "A base rack installs on the floor");
        CargoBlock.storage(level, base.above(2)).setPallet(loadedPallet());
        player.setYRot(90);
        level.setBlockAndUpdate(upper.east().above(2), Blocks.STONE.defaultBlockState());
        test.assertTrue(place(player, kits, base.west(), Direction.NORTH) == InteractionResult.FAIL && kits.getCount() == 2,
            "An obstruction prevents the whole upper bay from placing");
        level.removeBlock(upper.east().above(2), false);
        test.assertTrue(WarehouseMod.RACK.get().useItemOn(kits, level.getBlockState(base.west()), level, base.west(), player,
            InteractionHand.MAIN_HAND, hit(base.west(), Direction.NORTH)) == InteractionResult.PASS,
            "The rack passes the click through to the kit");
        test.assertTrue(place(player, kits, base.west(), Direction.NORTH) == InteractionResult.SUCCESS && kits.getCount() == 1,
            "Using the side of a loaded bay stacks another bay in its orientation");
        for (int side = -1; side <= 1; side++) {
            for (int tier = 0; tier < 3; tier++) {
                var shelf = CargoBlock.storage(level, upper.east(side).above(tier));
                test.assertTrue(shelf != null && shelf.available(), "Each higher shelf has its own pallet position");
            }
        }
        level.destroyBlock(upper, true);
        test.assertTrue(level.getBlockState(base.above(2)).is(WarehouseMod.RACK.get()), "Breaking the upper bay keeps the lower bay");
        test.assertTrue(place(player, kits, base.above(2), Direction.UP) == InteractionResult.SUCCESS, "A new upper bay can be fitted");
        CargoBlock.storage(level, upper).setPallet(loadedPallet());
        level.destroyBlock(base, true);
        test.runAtTickTime(25, () -> {
            test.assertTrue(level.getBlockState(upper).isAir(), "A stacked bay dismantles when its support is removed");
            test.assertTrue(itemCount(level, base, loadedPallet()) == 2, "Both pallets are recovered with their contents");
            test.succeed();
        });
    }

    private static void highBayLight(GameTestHelper test) {
        ServerLevel level = test.getLevel();
        Player player = builder(test);
        BlockPos ceiling = at(test, 5, 5, 5);
        ItemStack lights = new ItemStack(WarehouseMod.HIGH_BAY_LIGHT.asItem(), 5);
        test.assertFalse(place(player, lights, ceiling.below(2), Direction.UP).consumesAction(), "A light requires an overhead support");
        level.setBlockAndUpdate(ceiling, Blocks.STONE.defaultBlockState());
        test.assertTrue(place(player, lights, ceiling, Direction.DOWN).consumesAction(), "A light hangs from a solid ceiling");
        BlockPos light = ceiling.below();
        test.assertTrue(level.getBlockState(light).getLightEmission(level, light) == 15, "The fixture gives off maximum block light");
        level.destroyBlock(ceiling, true);
        test.assertTrue(level.getBlockState(light).isAir(), "Removing the ceiling detaches the fixture");

        var bay = new BayBlock.Geometry(ceiling, Direction.Axis.Y);
        for (BlockPos beam : bay.perimeter()) level.setBlockAndUpdate(beam, WarehouseMod.BEAM.get().defaultBlockState());
        joinFrame(test, player, bay);
        test.assertTrue(place(player, BayBlock.Kind.CEILING.kit(), bay.cell(1, -1), Direction.SOUTH).consumesAction(),
            "The horizontal frame accepts a ceiling panel");
        BlockPos panel = bay.cell(1, 1);
        test.assertTrue(place(player, lights, panel, Direction.DOWN).consumesAction(), "A light hangs from a Warehouse ceiling panel");
        level.destroyBlock(bay.cell(1, -1), true);
        test.assertTrue(level.getBlockState(panel.below()).isAir(), "Removing the ceiling panel also detaches the light");

        for (BlockPos beam : bay.perimeter()) level.setBlockAndUpdate(beam, WarehouseMod.BEAM.get().defaultBlockState());
        joinFrame(test, player, bay);
        test.assertTrue(place(player, BayBlock.Kind.ROOF.kit(), bay.cell(1, -1), Direction.SOUTH).consumesAction(),
            "The horizontal frame accepts a roof panel");
        test.assertTrue(place(player, lights, panel, Direction.DOWN).consumesAction(), "A light attaches directly to the underside of the recessed roof");
        test.assertTrue(level.getBlockState(panel.below()).getShape(level, panel.below()).max(Direction.Axis.Y) == 1 + 13 / 16.0,
            "The chain reaches the roof surface");

        BlockPos slab = ceiling.west(3);
        level.setBlockAndUpdate(slab, Blocks.SMOOTH_STONE_SLAB.defaultBlockState().setValue(BlockStateProperties.SLAB_TYPE, SlabType.TOP));
        test.assertTrue(place(player, lights, slab, Direction.DOWN).consumesAction()
            && level.getBlockState(slab.below()).getShape(level, slab.below()).max(Direction.Axis.Y) == 1.5,
            "A light hangs flush with an upper slab");

        BlockPos beam = ceiling.east(4);
        level.setBlockAndUpdate(beam, WarehouseMod.BEAM.get().defaultBlockState().setValue(BlockStateProperties.AXIS, Direction.Axis.X));
        test.assertTrue(place(player, lights, beam, Direction.DOWN).consumesAction()
            && level.getBlockState(beam.below()).getShape(level, beam.below()).max(Direction.Axis.Y) == 1 + 3 / 16.0,
            "A light can hang below a horizontal steel beam");
        test.succeed();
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
        lift.charge(60);
        test.assertTrue(operator.startRiding(lift), "A player can board a scissor lift");
        lift.positionRider(operator);
        lift.receive(Equipment.Controls.UP);
        test.runAtTickTime(15, () -> lift.receive(Equipment.Controls.UP));
        test.runAtTickTime(35, () -> {
            test.assertTrue(Math.abs(lift.extension() - 6) < 0.01, "The tall lift reaches six blocks in about 30 ticks");
            test.assertTrue(operator.getY() > lift.getY() + 6, "The operator rides up on the platform");
            test.assertTrue(lift.energy() == 0, "A six-block ascent costs 60 FE");
            lift.receive(Equipment.Controls.DOWN);
        });
        test.runAtTickTime(50, () -> lift.receive(Equipment.Controls.DOWN));
        test.runAtTickTime(70, () -> {
            try {
                test.assertTrue(lift.stowed(), "The depleted lift lowers and stows in about 30 ticks");
                test.succeed();
            } finally {
                operator.stopRiding();
                level.getServer().getPlayerList().remove(operator);
            }
        });
    }

    private static void raisedScissorTravel(GameTestHelper test) {
        ServerLevel level = test.getLevel();
        ServerPlayer operator = test.makeMockServerPlayerInLevel();
        BlockPos pos = at(test, 6, 1, 6);
        operator.setPos(Vec3.atBottomCenterOf(pos.west(2)));
        operator.setYRot(0);
        place(operator, new ItemStack(WarehouseMod.catalogItem("compact_scissor_lift")), pos.below(), Direction.UP);
        Equipment lift = level.getEntitiesOfClass(Equipment.class, new AABB(pos)).getFirst();
        try {
            test.assertTrue(operator.startRiding(lift), "A player can operate the compact lift");
            operator.setLastClientInput(new Input(true, false, false, false, false, false, false));
            CompoundTag state = new CompoundTag();
            state.putInt("Kind", Equipment.Kind.COMPACT_LIFT.ordinal());
            state.putInt("Energy", 1000);
            state.putFloat("Extension", 1.5f);
            lift.readAdditionalSaveData(TagValueInput.create(ProblemReporter.DISCARDING, level.registryAccess(), state));
            lift.setYRot(0);
            lift.setOnGround(true);
            lift.positionRider(operator);
            double start = lift.getZ();
            lift.tick();
            double normalSpeed = lift.getZ() - start;
            test.assertTrue(Math.abs(normalSpeed - 0.135) < 0.001, "The raised lift drives at full speed exactly halfway up");
            test.assertTrue(lift.energy() == 999, "Scissor lift travel costs 1 FE per moving tick");

            state.putFloat("Extension", 2.75f);
            lift.readAdditionalSaveData(TagValueInput.create(ProblemReporter.DISCARDING, level.registryAccess(), state));
            lift.positionRider(operator);
            start = lift.getZ();
            lift.tick();
            test.assertTrue(Math.abs(lift.getZ() - start - normalSpeed / 2) < 0.001, "Above halfway the lift drives at half speed");
            test.assertTrue(lift.energy() == 999, "Half-speed travel costs 1 FE per moving tick");

            lift.setPos(pos.getX() + 0.5, pos.getY(), pos.getZ() + 0.47);
            lift.setOnGround(true);
            lift.positionRider(operator);
            level.setBlockAndUpdate(pos.south().above(2), Blocks.STONE.defaultBlockState());
            start = lift.getZ();
            lift.tick();
            test.assertTrue(Math.abs(lift.getZ() - start) < 0.001, "The raised lift stops for an obstacle in the scissor assembly's path");
            test.assertTrue(lift.energy() == 999, "Blocked travel uses no energy");

            level.removeBlock(pos.south().above(2), false);
            level.setBlockAndUpdate(pos.south(), Blocks.STONE.defaultBlockState());
            lift.setPos(pos.getX() + 0.5, pos.getY(), pos.getZ() + 0.35);
            lift.setOnGround(true);
            lift.positionRider(operator);
            lift.tick();
            test.assertTrue(lift.energy() == 998, "Moving up to a chassis obstruction costs one tick of energy");
            lift.tick();
            test.assertTrue(lift.energy() == 998, "Holding forward against a chassis obstruction uses no energy");
            test.succeed();
        } finally {
            operator.stopRiding();
            level.getServer().getPlayerList().remove(operator);
        }
    }

    private static void raisedForkliftTravel(GameTestHelper test) {
        ServerLevel level = test.getLevel();
        Player player = builder(test);
        BlockPos pos = at(test, 6, 1, 6);
        test.assertTrue(place(player, new ItemStack(WarehouseMod.catalogItem("forklift")), pos.below(), Direction.UP)
            .consumesAction(), "A forklift deploys on the workshop floor");
        Equipment truck = level.getEntitiesOfClass(Equipment.class, new AABB(pos)).getFirst();
        ServerPlayer operator = test.makeMockServerPlayerInLevel();
        try {
            operator.setPos(Vec3.atBottomCenterOf(pos.west(2)));
            test.assertTrue(operator.startRiding(truck), "A player can drive the forklift");
            operator.setLastClientInput(new Input(true, false, false, false, false, false, false));
            var saved = TagValueOutput.createWithContext(ProblemReporter.DISCARDING, level.registryAccess());
            saved.putInt("Kind", Equipment.Kind.FORKLIFT.ordinal());
            saved.putInt("Energy", 1000);
            saved.putFloat("Extension", 2.5f);
            CompoundTag state = saved.buildResult();
            truck.readAdditionalSaveData(TagValueInput.create(ProblemReporter.DISCARDING, level.registryAccess(), state));
            truck.setYRot(0);
            truck.setPos(pos.getX() + 0.5, pos.getY(), pos.getZ() + 0.58);
            truck.setOnGround(true);
            truck.positionRider(operator);

            double start = truck.getZ();
            truck.tick();
            test.assertTrue(Math.abs(truck.getZ() - start - 0.145) < 0.001 && truck.extension() == 2.5f,
                "The forklift drives normally with the empty forks raised");

            truck.setPos(pos.getX() + 0.5, pos.getY(), start);
            truck.positionRider(operator);
            BlockPos obstruction = pos.south(2).above(2);
            level.setBlockAndUpdate(obstruction, Blocks.STONE.defaultBlockState());
            truck.tick();
            test.assertTrue(truck.getZ() == start && truck.energy() == 990, "A block in the raised forks' path stops travel without draining charge");
            level.removeBlock(obstruction, false);

            saved.store("Pallet", ItemStack.CODEC, loadedPallet());
            truck.readAdditionalSaveData(TagValueInput.create(ProblemReporter.DISCARDING, level.registryAccess(), state));
            truck.tick();
            test.assertTrue(Math.abs(truck.getZ() - start - 0.145) < 0.001 && truck.load() == CargoBlock.Load.CRATE,
                "The raised forklift drives with a loaded crate");

            truck.setPos(pos.getX() + 0.5, pos.getY(), start);
            truck.positionRider(operator);
            level.setBlockAndUpdate(obstruction.above(), Blocks.STONE.defaultBlockState());
            truck.tick();
            test.assertTrue(truck.getZ() == start && truck.energy() == 990, "An obstacle above the forks still stops the raised crate");
            test.succeed();
        } finally {
            operator.stopRiding();
            level.getServer().getPlayerList().remove(operator);
        }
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
        ServerPlayer operator = test.makeMockServerPlayerInLevel();
        operator.setPos(Vec3.atBottomCenterOf(parking.south(2)));
        test.assertTrue(operator.startRiding(vehicle), "The operator can remain aboard at the dock");
        test.succeedWhen(() -> {
            test.assertTrue(vehicle.energy() >= 120, "The powered dock charges the occupied forklift");
            test.assertTrue(operator.getVehicle() == vehicle, "The operator stays seated while the forklift charges");
            operator.stopRiding();
            level.getServer().getPlayerList().remove(operator);
        });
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

    private static void prefabElevator(GameTestHelper test) {
        ServerLevel level = test.getLevel();
        Player player = builder(test);
        BlockPos center = at(test, 6, 1, 6);
        BlockPos base = center.north().east();
        BlockPos lobby = center.north(2).below();
        ItemStack frames = new ItemStack(WarehouseMod.catalogItem("elevator_frame"), 2);
        for (int side = -2; side <= 2; side++) {
            level.setBlockAndUpdate(lobby.east(side), Blocks.STONE.defaultBlockState());
            level.setBlockAndUpdate(lobby.north().east(side), Blocks.STONE.defaultBlockState());
            level.setBlockAndUpdate(center.south(2).east(side).above(3),
                Blocks.SMOOTH_STONE_SLAB.defaultBlockState().setValue(BlockStateProperties.SLAB_TYPE, SlabType.TOP));
        }
        level.setBlockAndUpdate(center.south(2), Blocks.STONE.defaultBlockState());
        test.assertTrue(place(player, frames, center.below(), Direction.UP).consumesAction(),
            "The first frame places directly on the center of the floor");
        test.assertTrue(level.getBlockState(base).is(WarehouseMod.FRAME_ROOT.get()) && level.getBlockState(center).getValue(ElevatorBlocks.Frame.DECK),
            "The frame itself houses the shaft and includes the platform");
        BlockPos frameSide = center.east().above();
        var edge = level.getBlockState(frameSide).getCollisionShape(level, frameSide);
        test.assertTrue(edge.max(Direction.Axis.X) - edge.min(Direction.Axis.X) == 0.25
            && level.getBlockState(frameSide.east()).isAir(), "The quarter-block frame stays inside the 3-by-3 footprint");

        BlockPos obstruction = center.above(7);
        level.setBlockAndUpdate(obstruction, Blocks.STONE.defaultBlockState());
        test.assertTrue(place(player, frames, frameSide, Direction.EAST) == InteractionResult.FAIL && frames.getCount() == 1,
            "An obstructed extension leaves the first frame and the kit intact");
        level.removeBlock(obstruction, false);
        test.assertTrue(place(player, frames, frameSide, Direction.EAST).consumesAction() && frames.isEmpty(),
            "Clicking a frame from the side adds four blocks of shaft");
        test.assertTrue(level.getBlockState(center.north().above(7)).getValue(ElevatorBlocks.Frame.MOTOR)
            && !level.getBlockState(center.north().above(3)).getValue(ElevatorBlocks.Frame.MOTOR),
            "The built-in motor moves to the top without occupying extra blocks");
        var controller = machine(level, base);
        test.assertTrue(level.getCapability(Capabilities.Energy.BLOCK, frameSide, Direction.EAST) == controller.energy
            && level.getCapability(Capabilities.Energy.BLOCK, frameSide.above(4), Direction.EAST) == controller.energy,
            "Frame blocks on different levels share the shaft's power buffer");
        level.setBlockAndUpdate(frameSide.east(), WarehouseMod.GENERATOR.get().defaultBlockState());
        machine(level, frameSide.east()).energy.restore(1000);

        BlockPos westStation = center.west(2);
        test.assertTrue(place(player, new ItemStack(WarehouseMod.STATION.asItem()), westStation.below(), Direction.UP).consumesAction()
            && base.equals(machine(level, westStation).controller), "A call station automatically links beside the west side wall");
        level.destroyBlock(westStation, false);
        BlockPos bottomStation = center.east(2);
        test.assertTrue(place(player, new ItemStack(WarehouseMod.STATION.asItem()), bottomStation.below(), Direction.UP).consumesAction()
            && base.equals(machine(level, bottomStation).controller), "A call station automatically links beside the east side wall");
        BlockPos bottomGate = center.north();
        BlockPos topGate = center.south().above(4);
        test.assertTrue(level.getBlockState(bottomGate).getValue(BlockStateProperties.OPEN), "The parked elevator opens to the lower lobby");
        test.assertTrue(level.getBlockState(topGate).getValue(ElevatorBlocks.Frame.LANDING)
            && !level.getBlockState(topGate).getValue(BlockStateProperties.OPEN), "The shaft detects the upper slab landing without a station");
        test.assertFalse(level.getBlockState(center.south()).getValue(ElevatorBlocks.Frame.LANDING),
            "A block obstructing the lower rear landing keeps that end caged");
        BlockPos parking = lobby.north().above();
        test.assertTrue(place(player, new ItemStack(WarehouseMod.catalogItem("forklift")), parking.below(), Direction.UP).consumesAction(),
            "A forklift deploys on the landing");
        Equipment truck = level.getEntitiesOfClass(Equipment.class, new AABB(parking)).getFirst();
        truck.setYRot(0);
        truck.charge(1000);
        ServerPlayer driver = test.makeMockServerPlayerInLevel();
        driver.setPos(Vec3.atBottomCenterOf(parking.west(2)));
        test.assertTrue(driver.startRiding(truck), "The operator mounts the forklift from the landing");
        driver.setLastClientInput(new Input(true, false, false, false, false, false, false));
        test.runAtTickTime(26, () -> {
            test.assertTrue(controller.energy.getAmountAsInt() >= 800, "A generator beside an ordinary frame powers the car");
            driver.setLastClientInput(Input.EMPTY);
            test.assertTrue(ElevatorBlocks.onPlatform(level, truck), "A forklift can drive straight onto the thin platform from the floor");
            test.assertTrue(ElevatorBlocks.requestFromPlatform(level, truck, true), "The car can travel to a floor without its own station");
            test.assertFalse(level.getBlockState(bottomGate).getValue(BlockStateProperties.OPEN), "The lower gate closes before departure");
        });
        test.runAtTickTime(38, () -> {
            var saved = controller.saveWithoutMetadata(level.registryAccess());
            level.removeBlockEntity(base);
            var restored = new MachineBlock.Machine(base, level.getBlockState(base));
            restored.loadWithComponents(TagValueInput.create(ProblemReporter.DISCARDING, level.registryAccess(), saved));
            level.setBlockEntity(restored);
        });
        test.runAtTickTime(65, () -> {
            test.assertTrue(level.getBlockState(center.above(4)).getValue(ElevatorBlocks.Frame.DECK), "The car arrives at the upper floor after reload");
            test.assertTrue(Math.abs(truck.getY() - center.above(4).getY() - 1 / 16.0) < 0.001 && driver.getVehicle() == truck,
                "The same forklift and driver arrive at the upper landing");
            test.assertTrue(level.getBlockState(topGate).getValue(BlockStateProperties.OPEN), "The gate opens at the upper landing");
            test.assertFalse(level.getBlockState(topGate.north(2)).getValue(ElevatorBlocks.Frame.LANDING), "The opposite end stays caged without a landing floor");
            test.assertTrue(ElevatorBlocks.useStation(level, machine(level, bottomStation), player), "The lower station can call the restored shaft");
        });
        test.runAtTickTime(100, () -> {
            try {
                test.assertTrue(level.getBlockState(center).getValue(ElevatorBlocks.Frame.DECK), "The elevator returns to the bottom landing");
                level.destroyBlock(base, true);
                test.assertTrue(level.getBlockState(topGate).isAir() && level.getBlockState(center).isAir()
                    && level.getBlockState(center.below()).isFaceSturdy(level, center.below(), Direction.UP),
                    "Dismantling removes the prefab and keeps the original floor");
                test.assertTrue(itemCount(level, base, new ItemStack(WarehouseMod.catalogItem("elevator_frame"))) == 2,
                    "Dismantling recovers the frame kits");
                test.succeed();
            } finally {
                driver.stopRiding();
                level.getServer().getPlayerList().remove(driver);
            }
        });
    }

    private static void recipes(GameTestHelper test) {
        var recipes = test.getLevel().getServer().getRecipeManager();
        for (String name : new String[]{"steel_sheet", "bolt", "wall_panel", "rack", "forklift", "elevator_controller",
                "warehouse_guide", "markings_blue", "elevator_frame", "high_bay_light", "personnel_door"}) {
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
