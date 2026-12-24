package org.ja4.warehousemod;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.component.DataComponents;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.SimpleContainer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.CookingFuel;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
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
import net.minecraft.world.level.storage.loot.LootContext;
import net.minecraft.world.level.storage.loot.LootParams;
import net.minecraft.world.level.storage.loot.parameters.LootContextParamSets;
import net.minecraft.world.level.storage.loot.parameters.LootContextParams;
import net.minecraft.world.level.storage.loot.providers.number.ints.ResolvableInt;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.transfer.energy.EnergyHandlerUtil;

final class MachineBlock extends Block implements EntityBlock {
    enum Kind { GENERATOR, DOCK, ELEVATOR, STATION }
    final Kind kind;

    MachineBlock(Properties properties, Kind kind) {
        super(properties.pushReaction(PushReaction.IMMOVEABLE));
        this.kind = kind;
        registerDefaultState(defaultBlockState().setValue(BlockStateProperties.HORIZONTAL_FACING, Direction.NORTH)
            .setValue(BlockStateProperties.LIT, false));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(BlockStateProperties.HORIZONTAL_FACING, BlockStateProperties.LIT);
    }

    @Override
    public BlockState getStateForPlacement(BlockPlaceContext context) {
        return defaultBlockState().setValue(BlockStateProperties.HORIZONTAL_FACING, (kind == Kind.ELEVATOR || kind == Kind.STATION)
            ? context.getHorizontalDirection() : context.getHorizontalDirection().getOpposite());
    }

    @Override
    public void setPlacedBy(Level level, BlockPos pos, BlockState state, LivingEntity placer, ItemStack stack) {
        if (kind == Kind.STATION && level instanceof ServerLevel server && placer instanceof Player player
            && server.getBlockEntity(pos) instanceof Machine station) ElevatorBlocks.autoLink(server, station, player);
    }

    @Override
    public BlockEntity newBlockEntity(BlockPos pos, BlockState state) { return new Machine(pos, state); }

    @Override
    public <T extends BlockEntity> BlockEntityTicker<T> getTicker(Level level, BlockState state, BlockEntityType<T> type) {
        return kind != Kind.STATION && level instanceof ServerLevel && type == WarehouseMod.MACHINE_ENTITY.get()
            ? (world, pos, block, entity) -> ((Machine) entity).tick((ServerLevel) world) : null;
    }

    @Override
    protected InteractionResult useItemOn(ItemStack stack, BlockState state, Level level, BlockPos pos, Player player,
            InteractionHand hand, BlockHitResult hit) {
        if (kind == Kind.ELEVATOR && stack.getItem() instanceof ElevatorBlocks.FrameItem) return InteractionResult.PASS;
        if (kind == Kind.GENERATOR && stack.has(DataComponents.COOKING_FUEL)) {
            if (level instanceof ServerLevel && level.getBlockEntity(pos) instanceof Machine machine) {
                ItemStack fuel = machine.fuel.getItem(0);
                if (!fuel.isEmpty() && !ItemStack.isSameItemSameComponents(fuel, stack)) return InteractionResult.FAIL;
                if (fuel.getCount() >= stack.getMaxStackSize()) return InteractionResult.FAIL;
                machine.fuel.setItem(0, stack.copyWithCount(fuel.getCount() + 1));
                stack.consume(1, player);
            }
            return InteractionResult.SUCCESS;
        }
        if (stack.is(WarehouseMod.WRENCH.get()) && (kind == Kind.ELEVATOR || kind == Kind.STATION)) {
            if (level instanceof ServerLevel server && level.getBlockEntity(pos) instanceof Machine machine) {
                if (kind == Kind.ELEVATOR) {
                    CompoundTag data = new CompoundTag();
                    data.putLong("Controller", pos.asLong());
                    data.putString("Dimension", server.dimension().identifier().toString());
                    stack.set(DataComponents.CUSTOM_DATA, CustomData.of(data));
                    machine.shaft.upgrade(server, player);
                    tell(player, "controller_selected");
                } else {
                    CompoundTag data = stack.getOrDefault(DataComponents.CUSTOM_DATA, CustomData.EMPTY).copyTag();
                    if (!data.getStringOr("Dimension", "").equals(server.dimension().identifier().toString())
                        || data.getLong("Controller").isEmpty()
                        || !ElevatorBlocks.link(server, BlockPos.of(data.getLongOr("Controller", 0)), machine, player)) {
                        tell(player, "invalid_station");
                        return InteractionResult.FAIL;
                    }
                    tell(player, "station_linked");
                }
            }
            return InteractionResult.SUCCESS;
        }
        return InteractionResult.TRY_WITH_EMPTY_HAND;
    }

    @Override
    protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit) {
        if (level instanceof ServerLevel server && level.getBlockEntity(pos) instanceof Machine machine) {
            if (kind == Kind.STATION) {
                if (!ElevatorBlocks.hasLinkedShaft(server, machine)) ElevatorBlocks.autoLink(server, machine, player);
                if (!ElevatorBlocks.useStation(server, machine, player)) tell(player, "elevator_unavailable");
            } else if (player instanceof ServerPlayer serverPlayer) {
                MachineMenu.open(serverPlayer, machine);
            }
        }
        return InteractionResult.SUCCESS;
    }

    static void tell(Player player, String key) {
        WarehouseMod.overlay(player, Component.translatable("message.warehousemod." + key));
    }

    static final class Machine extends BlockEntity {
        final PowerBuffer energy;
        final ElevatorBlocks.Shaft shaft;
        final SimpleContainer fuel = new SimpleContainer(1) {
            @Override public void setChanged() { Machine.this.setChanged(); }
        };
        private int burn;
        private int duration;
        BlockPos controller;
        java.util.UUID controllerId;

        Machine(BlockPos pos, BlockState state) {
            super(WarehouseMod.MACHINE_ENTITY.get(), pos, state);
            Kind kind = kind();
            energy = new PowerBuffer(this, kind == Kind.ELEVATOR ? 20_000 : 16_000, kind == Kind.GENERATOR);
            shaft = kind == Kind.ELEVATOR ? new ElevatorBlocks.Shaft(this) : null;
        }

        int burnPercent() { return duration > 0 ? Math.clamp((int) (100L * burn / duration), 0, 100) : 0; }

        Kind kind() { return getBlockState().getBlock() instanceof MachineBlock machine ? machine.kind : Kind.ELEVATOR; }
        Direction facing() { return getBlockState().getValue(BlockStateProperties.HORIZONTAL_FACING); }
        boolean acceptsCapability(Direction side) { return kind() != Kind.STATION; }

        void tick(ServerLevel level) {
            switch (kind()) {
                case GENERATOR -> generate(level);
                case DOCK -> charge(level);
                case ELEVATOR -> shaft.tick(level);
                case STATION -> { }
            }
        }

        private void generate(ServerLevel level) {
            if (energy.getAmountAsInt() < energy.getCapacityAsInt() && (burn > 0 || ignite(level))) {
                energy.restore(energy.getAmountAsInt() + 40);
                burn--;
                setChanged();
            }
            for (Direction direction : Direction.values()) {
                BlockPos neighbor = worldPosition.relative(direction);
                if (!level.isLoaded(neighbor) || energy.getAmountAsInt() == 0) continue;
                var target = level.getCapability(Capabilities.Energy.BLOCK, neighbor, direction.getOpposite());
                EnergyHandlerUtil.move(energy, target, 40, null);
            }
            lit(level, burn > 0);
        }

        private boolean ignite(ServerLevel level) {
            ItemStack fuelStack = fuel.getItem(0);
            if (fuelStack.isEmpty()) return false;
            LootParams params = new LootParams.Builder(level).withParameter(LootContextParams.ORIGIN, Vec3.atCenterOf(worldPosition))
                .create(LootContextParamSets.CHEST);
            int ticks = ResolvableInt.getFromItem(fuelStack, DataComponents.COOKING_FUEL, CookingFuel::burnTime,
                new LootContext.Builder(params).create(java.util.Optional.empty()), 0);
            if (ticks <= 0) return false;
            var remainder = fuelStack.getCraftingRemainder();
            fuel.removeItem(0, 1);
            if (remainder != null) Block.popResource(level, worldPosition, remainder.create());
            burn = duration = ticks;
            return true;
        }

        private void charge(ServerLevel level) {
            int available = Math.min(100, energy.getAmountAsInt());
            int moved = 0;
            if (available > 0) {
                AABB area = new AABB(worldPosition).inflate(1.4, 0.4, 1.4);
                for (Equipment vehicle : level.getEntitiesOfClass(Equipment.class, area)) {
                    if (!vehicle.parkedForCharging() || ElevatorBlocks.inTransit(level, vehicle)) continue;
                    moved += vehicle.charge(available - moved);
                    if (moved >= available) break;
                }
            }
            energy.spend(moved);
            lit(level, moved > 0);
        }

        private void lit(ServerLevel level, boolean lit) {
            if (getBlockState().getValue(BlockStateProperties.LIT) != lit) {
                level.setBlock(worldPosition, getBlockState().setValue(BlockStateProperties.LIT, lit), UPDATE_CLIENTS);
            }
        }

        @Override
        public void preRemoveSideEffects(BlockPos pos, BlockState state) {
            if (!(level instanceof ServerLevel server)) return;
            if (!fuel.isEmpty() && server.getGameRules().get(net.minecraft.world.level.gamerules.GameRules.BLOCK_DROPS)) {
                Block.popResource(server, pos, fuel.getItem(0));
            }
            if (shaft != null) shaft.remove(server);
            if (kind() == Kind.STATION) ElevatorBlocks.unlink(server, this);
        }

        @Override
        protected void loadAdditional(ValueInput input) {
            super.loadAdditional(input);
            energy.restore(input.getIntOr("Energy", 0));
            burn = Math.max(0, input.getIntOr("Burn", 0));
            duration = Math.max(burn, input.getIntOr("Duration", burn));
            fuel.setItem(0, input.read("Fuel", ItemStack.CODEC).orElse(ItemStack.EMPTY));
            controller = input.read("Controller", BlockPos.CODEC).orElse(null);
            controllerId = input.read("ControllerId", net.minecraft.core.UUIDUtil.CODEC).orElse(null);
            if (shaft != null) shaft.load(input);
        }

        @Override
        protected void saveAdditional(ValueOutput output) {
            super.saveAdditional(output);
            output.putInt("Energy", energy.getAmountAsInt());
            output.putInt("Burn", burn);
            output.putInt("Duration", duration);
            if (!fuel.isEmpty()) output.store("Fuel", ItemStack.CODEC, fuel.getItem(0));
            if (controller != null && controllerId != null) {
                output.store("Controller", BlockPos.CODEC, controller);
                output.store("ControllerId", net.minecraft.core.UUIDUtil.CODEC, controllerId);
            }
            if (shaft != null) shaft.save(output);
        }
    }
}
