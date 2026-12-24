package org.ja4.warehousemod;

import java.util.LinkedHashMap;
import java.util.Map;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.item.CreativeModeTab;
import net.minecraft.world.item.Item;
import net.minecraft.world.inventory.MenuType;
import net.minecraft.world.flag.FeatureFlags;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.capabilities.RegisterCapabilitiesEvent;
import net.neoforged.neoforge.registries.DeferredBlock;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredItem;
import net.neoforged.neoforge.registries.DeferredRegister;

@Mod(WarehouseMod.ID)
public final class WarehouseMod {
    public static final String ID = "warehousemod";
    private static final DeferredRegister.Blocks BLOCKS = DeferredRegister.createBlocks(ID);
    private static final DeferredRegister.Items ITEMS = DeferredRegister.createItems(ID);
    private static final DeferredRegister.Entities ENTITIES = DeferredRegister.createEntities(ID);
    private static final DeferredRegister<BlockEntityType<?>> BLOCK_ENTITIES =
        DeferredRegister.create(Registries.BLOCK_ENTITY_TYPE, ID);
    private static final DeferredRegister<MenuType<?>> MENUS = DeferredRegister.create(Registries.MENU, ID);
    private static final DeferredRegister<CreativeModeTab> TABS = DeferredRegister.create(Registries.CREATIVE_MODE_TAB, ID);
    private static final Map<String, DeferredItem<? extends Item>> CATALOG = new LinkedHashMap<>();

    static final DeferredBlock<BeamBlock> BEAM = BLOCKS.registerBlock("i_beam", BeamBlock::new, WarehouseMod::steel);
    static final DeferredBlock<BayBlock> BAY = BLOCKS.registerBlock("bay_part", BayBlock::new, WarehouseMod::steel);
    static final DeferredBlock<CargoBlock> PALLET_BLOCK = BLOCKS.registerBlock("pallet", p -> new CargoBlock(p, false),
        p -> p.sound(SoundType.WOOD).strength(1).noOcclusion());
    static final DeferredBlock<CargoBlock> RACK = BLOCKS.registerBlock("rack", p -> new CargoBlock(p, true), WarehouseMod::steel);
    static final DeferredBlock<MarkingBlock> MARKING = BLOCKS.registerBlock("floor_marking", MarkingBlock::new,
        p -> p.strength(0.1f).noCollision().noOcclusion());
    static final DeferredBlock<MachineBlock> GENERATOR = machine("fuel_generator", MachineBlock.Kind.GENERATOR);
    static final DeferredBlock<MachineBlock> DOCK = machine("charging_dock", MachineBlock.Kind.DOCK);
    static final DeferredBlock<MachineBlock> ELEVATOR = machine("elevator_controller", MachineBlock.Kind.ELEVATOR);
    static final DeferredBlock<MachineBlock> STATION = machine("call_station", MachineBlock.Kind.STATION);
    static final DeferredBlock<Block> WINCH = BLOCKS.registerBlock("elevator_winch", Block::new, WarehouseMod::steel);
    static final DeferredBlock<HighBayLight> HIGH_BAY_LIGHT = BLOCKS.registerBlock("high_bay_light", HighBayLight::new,
        p -> steel(p).strength(1).lightLevel(state -> 15));
    static final DeferredBlock<PersonnelDoorBlock> PERSONNEL_DOOR = BLOCKS.registerBlock("personnel_door",
        PersonnelDoorBlock::new, WarehouseMod::steel);
    static final DeferredBlock<MachineBlock> PREFAB_BASE = BLOCKS.registerBlock("elevator_frame_base",
        p -> new MachineBlock(p, MachineBlock.Kind.ELEVATOR), p -> steel(p).noLootTable());
    static final DeferredBlock<ElevatorBlocks.Frame> FRAME_ROOT = BLOCKS.registerBlock("freight_frame_root",
        p -> new ElevatorBlocks.Frame(p, true), p -> steel(p).noLootTable());
    static final DeferredBlock<ElevatorBlocks.Frame> FRAME = BLOCKS.registerBlock("freight_frame",
        p -> new ElevatorBlocks.Frame(p, false), p -> steel(p).strength(-1, 1200).noLootTable());
    static final DeferredBlock<ElevatorBlocks.Part> HOIST = BLOCKS.registerBlock("elevator_hoist",
        p -> new ElevatorBlocks.Part(p, false), p -> steel(p).strength(-1, 1200).noLootTable());
    static final DeferredBlock<ElevatorBlocks.Part> SHAFT_WALL = BLOCKS.registerBlock("shaft_enclosure",
        p -> new ElevatorBlocks.Part(p, false), p -> steel(p).strength(-1, 1200).noLootTable());
    static final DeferredBlock<ElevatorBlocks.Part> PLATFORM = BLOCKS.registerBlock("freight_platform",
        p -> new ElevatorBlocks.Part(p, false), p -> steel(p).strength(-1, 1200).noLootTable());
    static final DeferredBlock<ElevatorBlocks.Part> GATE = BLOCKS.registerBlock("landing_gate",
        p -> new ElevatorBlocks.Part(p, true), p -> steel(p).strength(-1, 1200).noLootTable());

    static final DeferredHolder<BlockEntityType<?>, BlockEntityType<BayBlock.Part>> BAY_ENTITY =
        BLOCK_ENTITIES.register("bay_part", () -> new BlockEntityType<>(BayBlock.Part::new, BAY.get()));
    static final DeferredHolder<BlockEntityType<?>, BlockEntityType<CargoBlock.Storage>> CARGO_ENTITY =
        BLOCK_ENTITIES.register("cargo", () -> new BlockEntityType<>(CargoBlock.Storage::new, PALLET_BLOCK.get(), RACK.get()));
    static final DeferredHolder<BlockEntityType<?>, BlockEntityType<MachineBlock.Machine>> MACHINE_ENTITY =
        BLOCK_ENTITIES.register("machine", () -> new BlockEntityType<>(MachineBlock.Machine::new,
            GENERATOR.get(), DOCK.get(), ELEVATOR.get(), STATION.get(), PREFAB_BASE.get(), FRAME_ROOT.get()));
    static final DeferredHolder<BlockEntityType<?>, BlockEntityType<ElevatorBlocks.Link>> ELEVATOR_PART =
        BLOCK_ENTITIES.register("elevator_part", () -> new BlockEntityType<>(ElevatorBlocks.Link::new,
            PLATFORM.get(), GATE.get(), SHAFT_WALL.get(), HOIST.get(), FRAME.get()));

    static final DeferredHolder<MenuType<?>, MenuType<MachineMenu>> MACHINE_MENU = MENUS.register("machine",
        () -> new MenuType<>(MachineMenu::new, FeatureFlags.DEFAULT_FLAGS));

    static final DeferredItem<Item> SHEET = item("steel_sheet");
    static final DeferredItem<Item> BOLT = item("bolt");
    static final DeferredItem<Item> MOTOR = item("motor");
    static final DeferredItem<Item> CRATE = item("crate");
    static final DeferredItem<Item> STRAPS = item("bundle_straps");
    static final DeferredItem<CargoBlock.PalletItem> PALLET = catalog("pallet", ITEMS.registerItem("pallet",
        CargoBlock.PalletItem::new, p -> p.stacksTo(1)));
    static final DeferredItem<FramePlanner> FRAME_PLANNER = catalog("frame_planner", ITEMS.registerItem("frame_planner",
        FramePlanner::new, p -> p.stacksTo(1)));
    static final DeferredItem<BeamBlock.Wrench> WRENCH = catalog("wrench", ITEMS.registerItem("wrench",
        BeamBlock.Wrench::new, p -> p.stacksTo(1)));

    static {
        for (BayBlock.Kind kind : BayBlock.Kind.values()) {
            catalog(kind.getSerializedName(), ITEMS.registerItem(kind.getSerializedName(), p -> new BayBlock.Kit(p, kind)));
        }
        for (MarkingBlock.Pattern pattern : MarkingBlock.Pattern.values()) {
            String name = "marking_" + pattern.getSerializedName();
            catalog(name, ITEMS.registerItem(name, p -> new MarkingBlock.MarkingItem(p, pattern)));
        }
        for (Equipment.Kind kind : Equipment.Kind.values()) {
            String name = kind.id;
            catalog(name, ITEMS.registerItem(name, p -> new Equipment.VehicleItem(p, kind), p -> p.stacksTo(1)));
        }
        catalog("warehouse_guide", ITEMS.registerItem("warehouse_guide", GuideItem::new, p -> p.stacksTo(1)));
        catalog("rack", ITEMS.registerItem("rack", CargoBlock.RackItem::new));
        catalog("elevator_frame", ITEMS.registerItem("elevator_frame", ElevatorBlocks.FrameItem::new));
        for (var block : java.util.List.of(BEAM, GENERATOR, DOCK, ELEVATOR, STATION, WINCH, HIGH_BAY_LIGHT, PERSONNEL_DOOR)) {
            catalog(block.getId().getPath(), ITEMS.registerSimpleBlockItem(block));
        }
        TABS.register("warehouse", () -> CreativeModeTab.builder()
            .title(Component.translatable("itemGroup.warehousemod.warehouse"))
            .icon(() -> BEAM.asItem().getDefaultInstance())
            .displayItems((parameters, output) -> CATALOG.values().forEach(item -> output.accept(item.get())))
            .build());
    }

    static final DeferredHolder<EntityType<?>, EntityType<Equipment>> VEHICLE =
        ENTITIES.registerEntityType("equipment", Equipment::new, MobCategory.MISC,
            builder -> builder.sized(1.28f, 1.38f).clientTrackingRange(8).updateInterval(1));

    public WarehouseMod(IEventBus bus) {
        BLOCKS.register(bus);
        ITEMS.register(bus);
        ENTITIES.register(bus);
        BLOCK_ENTITIES.register(bus);
        TABS.register(bus);
        MENUS.register(bus);
        bus.addListener(WarehouseMod::capabilities);
        bus.addListener(Equipment.Controls::register);
    }

    private static void capabilities(RegisterCapabilitiesEvent event) {
        event.registerBlockEntity(Capabilities.Energy.BLOCK, MACHINE_ENTITY.get(),
            (machine, side) -> machine.acceptsCapability(side) ? machine.energy : null);
        event.registerBlockEntity(Capabilities.Energy.BLOCK, BAY_ENTITY.get(),
            (part, side) -> part.powerPort());
        event.registerBlockEntity(Capabilities.Energy.BLOCK, ELEVATOR_PART.get(), (part, side) -> part.powerPort());
    }

    static void overlay(net.minecraft.world.entity.player.Player player, Component message) {
        if (player instanceof net.minecraft.server.level.ServerPlayer server) server.sendOverlayMessage(message);
    }

    static Identifier id(String path) { return Identifier.fromNamespaceAndPath(ID, path); }
    static Item catalogItem(String name) { return CATALOG.get(name).get(); }

    private static BlockBehaviour.Properties steel(BlockBehaviour.Properties p) {
        return p.strength(2.5f, 6).sound(SoundType.METAL).noOcclusion();
    }

    private static DeferredBlock<MachineBlock> machine(String name, MachineBlock.Kind kind) {
        return BLOCKS.registerBlock(name, p -> new MachineBlock(p, kind), WarehouseMod::steel);
    }

    private static DeferredItem<Item> item(String name) { return catalog(name, ITEMS.registerSimpleItem(name)); }

    private static <T extends Item> DeferredItem<T> catalog(String name, DeferredItem<T> item) {
        CATALOG.put(name, item);
        return item;
    }
}
