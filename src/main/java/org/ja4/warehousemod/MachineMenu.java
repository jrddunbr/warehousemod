package org.ja4.warehousemod;

import net.minecraft.core.component.DataComponents;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Container;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.SimpleMenuProvider;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ContainerData;
import net.minecraft.world.inventory.SimpleContainerData;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;

final class MachineMenu extends AbstractContainerMenu {
    private static final int KIND = 0, ENERGY = 1, CAPACITY = 2, FUEL = 3, LANDINGS = 4;
    static final int DOWN = 0, UP = 1;
    private static final int DATA_COUNT = 5;
    private final ContainerData data;
    private final MachineBlock.Machine machine;

    MachineMenu(int id, Inventory inventory) {
        this(id, inventory, null, new SimpleContainer(1), new SimpleContainerData(DATA_COUNT));
    }

    private MachineMenu(int id, Inventory inventory, MachineBlock.Machine machine, Container fuel, ContainerData data) {
        super(WarehouseMod.MACHINE_MENU.get(), id);
        this.data = data;
        this.machine = machine;
        addDataSlots(data);
        addSlot(new Slot(fuel, 0, 21, 49) {
            @Override public boolean isActive() { return kind() == MachineBlock.Kind.GENERATOR; }
            @Override public boolean mayPlace(ItemStack stack) { return isActive() && stack.has(DataComponents.COOKING_FUEL); }
            @Override public boolean mayPickup(Player player) { return isActive(); }
        });
        addStandardInventorySlots(inventory, 8, 84);
    }

    static void open(ServerPlayer player, MachineBlock.Machine machine) {
        player.openMenu(new SimpleMenuProvider((id, inventory, user) -> new MachineMenu(id, inventory, machine, machine.fuel,
            new ContainerData() {
                @Override
                public int get(int index) {
                    return switch (index) {
                        case KIND -> machine.kind().ordinal();
                        case ENERGY -> machine.energy.getAmountAsInt();
                        case CAPACITY -> machine.energy.getCapacityAsInt();
                        case FUEL -> machine.burnPercent();
                        case LANDINGS -> machine.shaft == null ? 0 : machine.shaft.availableDirections(player);
                        default -> 0;
                    };
                }
                @Override public void set(int index, int value) { }
                @Override public int getCount() { return DATA_COUNT; }
            }), machine.getBlockState().getBlock().getName()));
    }

    MachineBlock.Kind kind() { return MachineBlock.Kind.values()[data.get(KIND)]; }
    int energy() { return data.get(ENERGY); }
    int capacity() { return data.get(CAPACITY); }
    int fuelPercent() { return data.get(FUEL); }
    boolean canSelect(int direction) { return (data.get(LANDINGS) & (1 << direction)) != 0; }

    @Override
    public boolean stillValid(Player player) {
        return machine == null || !machine.isRemoved() && (player.isWithinBlockInteractionRange(machine.getBlockPos(), 0)
            || machine.shaft != null && machine.shaft.onPlatform(player));
    }

    @Override
    public boolean clickMenuButton(Player player, int button) {
        return (button == DOWN || button == UP) && machine != null && !machine.isRemoved() && machine.shaft != null
            && player.level() instanceof ServerLevel level && machine.shaft.select(level, player, button);
    }

    @Override
    public ItemStack quickMoveStack(Player player, int index) {
        Slot slot = slots.get(index);
        if (!slot.isActive() || !slot.hasItem()) return ItemStack.EMPTY;
        ItemStack stack = slot.getItem();
        ItemStack previous = stack.copy();
        if (index == 0 ? !moveItemStackTo(stack, 1, slots.size(), true)
            : kind() != MachineBlock.Kind.GENERATOR || !stack.has(DataComponents.COOKING_FUEL) || !moveItemStackTo(stack, 0, 1, false)) {
            return ItemStack.EMPTY;
        }
        if (stack.isEmpty()) slot.setByPlayer(ItemStack.EMPTY);
        else slot.setChanged();
        return previous;
    }
}
