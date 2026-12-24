package org.ja4.warehousemod;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.component.DataComponents;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EntityDimensions;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.MoverType;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import org.jspecify.annotations.Nullable;

final class Equipment extends Entity {
    static final int CAPACITY = 20_000;
    private static final EntityDataAccessor<Integer> KIND = SynchedEntityData.defineId(Equipment.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Integer> ENERGY = SynchedEntityData.defineId(Equipment.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Integer> LOAD = SynchedEntityData.defineId(Equipment.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Float> EXTENSION = SynchedEntityData.defineId(Equipment.class, EntityDataSerializers.FLOAT);
    private ItemStack pallet = ItemStack.EMPTY;
    private double target;
    private double fallingSpeed;
    private byte controls;
    private boolean transfer;
    private int landingDirection;
    private int controlTick;
    private int lastAction = -10;
    private float damage;

    enum Kind {
        JACK("pallet_jack", 0, 0.07, false, 0, 0),
        FORKLIFT("forklift", 4, 0.145, false, 10, 10),
        COMPACT_LIFT("compact_scissor_lift", 3, 0.135, true, 1, 2),
        TALL_LIFT("tall_scissor_lift", 6, 0.1125, true, 1, 2);

        final String id;
        final int rise;
        final double speed;
        final boolean basket;
        final int driveCost;
        final int raiseCost;

        Kind(String id, int rise, double speed, boolean basket, int driveCost, int raiseCost) {
            this.id = id;
            this.rise = rise;
            this.speed = speed;
            this.basket = basket;
            this.driveCost = driveCost;
            this.raiseCost = raiseCost;
        }
    }

    Equipment(EntityType<? extends Equipment> type, Level level) {
        super(type, level);
        blocksBuilding = true;
    }

    @Override
    protected void defineSynchedData(SynchedEntityData.Builder builder) {
        builder.define(KIND, 0).define(ENERGY, 0).define(LOAD, 0).define(EXTENSION, 0f);
    }

    @Override
    public EntityDimensions getDimensions(Pose pose) {
        return kind() == Kind.FORKLIFT ? EntityDimensions.fixed(1.28f, 2.35f) : super.getDimensions(pose);
    }

    @Override
    public float maxUpStep() { return 1 / 16.0f; }

    @Override
    public void onSyncedDataUpdated(EntityDataAccessor<?> entry) {
        super.onSyncedDataUpdated(entry);
        if (KIND.equals(entry)) refreshDimensions();
    }

    Kind kind() { return Kind.values()[entityData.get(KIND)]; }
    CargoBlock.Load load() { return CargoBlock.Load.values()[entityData.get(LOAD)]; }
    int energy() { return entityData.get(ENERGY); }
    float extension() { return entityData.get(EXTENSION); }
    boolean stowed() { return extension() < 0.01 && target == 0; }

    private void setPallet(ItemStack stack) {
        pallet = stack;
        entityData.set(LOAD, CargoBlock.Load.of(stack).ordinal());
    }

    boolean parkedForCharging() {
        if (!onGround() || (kind().basket ? Math.abs(target - extension()) >= 0.001 : !stowed())) return false;
        if (getControllingPassenger() instanceof ServerPlayer operator && operator.containerMenu == operator.inventoryMenu) {
            var input = operator.getLastClientInput();
            return !input.forward() && !input.backward() && !input.left() && !input.right()
                && (controls & (Controls.UP | Controls.DOWN)) == 0;
        }
        return true;
    }

    int charge(int available) {
        if (kind() == Kind.JACK || available <= 0) return 0;
        int moved = Math.min(CAPACITY - energy(), available);
        entityData.set(ENERGY, energy() + moved);
        return moved;
    }

    private void consume(int amount) { entityData.set(ENERGY, Math.max(0, energy() - amount)); }

    @Override
    public boolean isPickable() { return isAlive(); }

    @Override
    public boolean canBeCollidedWith(@Nullable Entity other) {
        return isAlive() && (other == null || !isPassengerOfSameVehicle(other));
    }

    @Override
    public boolean canCollideWith(Entity other) {
        return !isPassengerOfSameVehicle(other) && other.canBeCollidedWith(this);
    }

    @Override
    public LivingEntity getControllingPassenger() {
        return getFirstPassenger() instanceof LivingEntity living ? living : null;
    }

    @Override
    protected boolean canAddPassenger(Entity entity) { return entity instanceof Player && getPassengers().isEmpty(); }

    @Override
    public boolean shouldRiderSit() { return kind() == Kind.FORKLIFT; }

    @Override
    protected void positionRider(Entity passenger, MoveFunction move) {
        if (!hasPassenger(passenger)) return;
        Vec3 seat = position().add(0, seatHeight(), 0);
        if (kind() == Kind.FORKLIFT) seat = seat.add(Vec3.directionFromRotation(0, getYRot()).scale(-0.22));
        move.accept(passenger, seat.x, seat.y, seat.z);
        if (kind() == Kind.FORKLIFT && passenger instanceof LivingEntity rider) rider.setYBodyRot(getYRot());
    }

    private double seatHeight() { return kind().basket ? 0.68 + extension() : kind() == Kind.FORKLIFT ? 0.42 : 0.29; }

    @Override
    public Vec3 getDismountLocationForPassenger(LivingEntity passenger) {
        double height = kind().basket ? extension() : 0;
        for (Direction direction : Direction.Plane.HORIZONTAL) {
            Vec3 pos = position().relative(direction, 1).add(0, height, 0);
            AABB moved = passenger.getBoundingBox().move(pos.subtract(passenger.position()));
            if (level().noCollision(passenger, moved)) return pos;
        }
        return position().add(0, seatHeight() + 1, 0);
    }

    @Override
    public InteractionResult interact(Player player, InteractionHand hand, Vec3 location) {
        if (isRemoved()) return InteractionResult.PASS;
        ItemStack held = player.getItemInHand(hand);
        if (level() instanceof ServerLevel level) {
            if (player.isShiftKeyDown() && held.is(WarehouseMod.WRENCH.get())) {
                if (!isVehicle() && stowed() && pallet.isEmpty() && !ElevatorBlocks.inTransit(level, this)) {
                    player.getInventory().placeItemBackInInventory(vehicleItem(), net.minecraft.util.Prediction.SERVER_ONLY);
                    discard();
                } else WarehouseMod.overlay(player, Component.translatable("message.warehousemod.pack_unavailable"));
            } else if (player.isShiftKeyDown()) {
                WarehouseMod.overlay(player, Component.translatable("message.warehousemod.charge", energy(), CAPACITY));
            } else if (!ElevatorBlocks.inTransit(level, this)) {
                player.startRiding(this);
            }
        }
        return InteractionResult.SUCCESS;
    }

    @Override
    public boolean isClientAuthoritative() { return false; }

    @Override
    protected boolean isLocalClientAuthoritative() { return false; }

    @Override
    protected net.minecraft.world.entity.InterpolationHandler createInterpolationHandler() {
        return net.minecraft.world.entity.LinearInterpolationHandler.create(this, 2);
    }

    @Override
    public void tick() {
        super.tick();
        if (!(level() instanceof ServerLevel level)) {
            getInterpolation().interpolate();
            return;
        }
        Kind kind = kind();
        boolean inTransit = ElevatorBlocks.inTransit(level, this);
        ServerPlayer operator = getControllingPassenger() instanceof ServerPlayer player ? player : null;
        double speed = 0;
        if (operator == null || tickCount - controlTick > 32) controls = 0;
        if (!inTransit && operator != null && operator.containerMenu == operator.inventoryMenu) {
            if (stowed() && landingDirection != 0) {
                inTransit = ElevatorBlocks.requestFromPlatform(level, this, landingDirection > 0);
                if (!inTransit) MachineBlock.tell(operator, "elevator_unavailable");
            }
            if (!inTransit) speed = handleOperator(level, operator);
        }
        transfer = false;
        landingDirection = 0;
        if (!inTransit) {
            if (kind.basket && (operator == null || (controls & (Controls.UP | Controls.DOWN)) == 0)) target = extension();
            extend(level);
            if (kind.basket && extension() > kind.rise * 0.5) speed *= 0.5;
            Vec3 horizontal = Vec3.directionFromRotation(0, getYRot()).scale(speed);
            if (horizontal.lengthSqr() > 0 && (energy() < kind.driveCost
                || !flatAhead(level, horizontal) || !driveClear(level, horizontal)
                || operator != null && !level.noCollision(operator, operator.getBoundingBox().move(horizontal)))) horizontal = Vec3.ZERO;
            fallingSpeed = onGround() ? -0.08 : Math.max(-0.75, fallingSpeed - 0.08);
            Vec3 start = position();
            move(MoverType.SELF, new Vec3(horizontal.x, fallingSpeed, horizontal.z));
            if (onGround()) fallingSpeed = 0;
            setDeltaMovement(Vec3.ZERO);
            if (kind.driveCost > 0 && horizontal.lengthSqr() > 0 && (getX() != start.x || getZ() != start.z)) {
                consume(kind.driveCost);
            }
        }
        if (damage > 0) damage = Math.max(0, damage - 0.1f);
    }

    private double handleOperator(ServerLevel level, ServerPlayer operator) {
        if ((controls & Controls.DOWN) != 0 && kind().basket) target = 0;
        if ((controls & Controls.UP) != 0 && kind().basket && onGround()) target = kind().rise;
        if (transfer && tickCount - lastAction >= 5 && !kind().basket) {
            transferPallet(level, operator);
            lastAction = tickCount;
        }
        if (!onGround() || energy() < kind().driveCost) return 0;
        var input = operator.getLastClientInput();
        int turn = (input.left() ? 1 : 0) - (input.right() ? 1 : 0);
        if (turn != 0) {
            float yaw = getYRot() - turn * 4;
            if (kind() != Kind.FORKLIFT || extension() <= 0 || forkliftClear(level, Vec3.ZERO, yaw, extension())) setYRot(yaw);
        }
        int throttle = (input.forward() ? 1 : 0) - (input.backward() ? 1 : 0);
        return kind().speed * throttle * (throttle < 0 ? 0.65 : 1);
    }

    private boolean flatAhead(ServerLevel level, Vec3 movement) {
        if (movement.lengthSqr() < 0.00001) return true;
        Vec3 center = position().add(movement);
        AABB edge = new AABB(center.x - 0.58, center.y - 0.10, center.z - 0.58, center.x + 0.58, center.y + 0.015, center.z + 0.58);
        int contacts = 0;
        for (double x : new double[]{edge.minX, edge.maxX}) {
            for (double z : new double[]{edge.minZ, edge.maxZ}) {
                BlockPos support = BlockPos.containing(x, center.y - 0.0625, z);
                if (!level.isLoaded(support) || !level.getWorldBorder().isWithinBounds(support)) return false;
                AABB probe = new AABB(x - 0.045, center.y - 0.10, z - 0.045, x + 0.045, center.y - 0.001, z + 0.045);
                if (level.getBlockCollisions(this, probe).iterator().hasNext()) contacts++;
            }
        }
        return contacts >= 2;
    }

    private boolean driveClear(ServerLevel level, Vec3 movement) {
        if (kind() == Kind.FORKLIFT && extension() > 0) return forkliftClear(level, movement, getYRot(), extension());
        return (pallet.isEmpty() || level.noCollision(this, cargoBounds().move(movement))) && scissorClear(level, movement);
    }

    private boolean forkliftClear(ServerLevel level, Vec3 movement, float yaw, double height) {
        Vec3 forward = Vec3.directionFromRotation(0, yaw);
        AABB forks = frontBounds(forward, 0.875, 0.875, 1.0, height + 0.125, height + 0.25);
        AABB carriage = frontBounds(forward, 0.50, 0.875, 0.125, height + 0.25, height + 0.9375);
        double mastTop = height + 1.45;
        if (mastTop > getBbHeight()) {
            AABB extendedMast = frontBounds(forward, 0.38, 0.625, 0.10, getBbHeight(), mastTop);
            if (!level.noCollision(this, extendedMast.move(movement))) return false;
        }
        return level.noCollision(this, forks.move(movement)) && level.noCollision(this, carriage.move(movement))
            && (pallet.isEmpty() || level.noCollision(this, cargoBounds(forward, height).move(movement)));
    }

    private AABB frontBounds(Vec3 forward, double reach, double width, double depth, double bottom, double top) {
        Vec3 center = position().add(forward.scale(reach)).add(0, (bottom + top) / 2, 0);
        double xSize = Math.abs(forward.z) * width + Math.abs(forward.x) * depth;
        double zSize = Math.abs(forward.x) * width + Math.abs(forward.z) * depth;
        return AABB.ofSize(center, xSize, top - bottom, zSize);
    }

    private boolean scissorClear(ServerLevel level, Vec3 movement) {
        if (!kind().basket || extension() <= 0) return true;
        Vec3 forward = Vec3.directionFromRotation(0, getYRot());
        double halfWidth = 0.5 * (Math.abs(forward.x) + Math.abs(forward.z));
        AABB raisedAssembly = new AABB(getX() - halfWidth, getY() + 1.0, getZ() - halfWidth,
            getX() + halfWidth, getY() + extension() + 1.375, getZ() + halfWidth);
        return level.noCollision(this, raisedAssembly.move(movement));
    }

    AABB travelBounds() {
        return pallet.isEmpty() ? getBoundingBox() : getBoundingBox().minmax(cargoBounds());
    }

    private AABB cargoBounds() {
        return cargoBounds(Vec3.directionFromRotation(0, getYRot()), extension());
    }

    private AABB cargoBounds(Vec3 forward, double extension) {
        double height = switch (load()) {
            case CRATE -> 0.69;
            case BUNDLE -> 0.52;
            default -> 0.18;
        };
        double bottom = extension + 0.035;
        return frontBounds(forward, 0.93, 0.90, 0.90, bottom, bottom + height);
    }

    private void extend(ServerLevel level) {
        float height = extension();
        if (Math.abs(target - height) < 0.001) return;
        double step = kind().basket ? 0.20 : 0.10;
        float next = (float) (height + Math.clamp(target - height, -step, step));
        int raiseCost = kind().raiseCost;
        if (next > height && (energy() < raiseCost || !onGround())) return;
        if (kind() == Kind.FORKLIFT) {
            if (!forkliftClear(level, Vec3.ZERO, getYRot(), next)) return;
        } else {
            Vec3 center = position().add(0, next + 0.72, 0);
            if (!level.noCollision(this, AABB.ofSize(center, 1.13, 0.63, 1.12))) return;
            if (getFirstPassenger() instanceof Player player
                && !level.noCollision(player, player.getBoundingBox().move(0, next - height, 0))) return;
        }
        if (next > height) consume(raiseCost);
        entityData.set(EXTENSION, next);
    }

    void transferPallet(ServerLevel level, Player player) {
        if (Math.abs(extension() - Math.round(extension())) > 0.07 || !onGround()) return;
        int forkHeight = Math.round(extension());
        Vec3 forward = Vec3.directionFromRotation(0, getYRot());
        for (double reach : new double[]{1.15, 1.65, 2.05}) {
            BlockPos pos = BlockPos.containing(position().add(forward.scale(reach)).add(0, forkHeight + 0.14, 0));
            if (!player.mayUseItemAt(pos, Direction.UP, ItemStack.EMPTY) || !player.mayInteract(level, pos)) return;
            CargoBlock.Storage storage = CargoBlock.storage(level, pos);
            if (storage == null || !storage.shelf() || storage.getBlockPos().getY() != pos.getY()) continue;
            if (pallet.isEmpty()) {
                ItemStack taken = storage.take(level);
                if (!taken.isEmpty()) setPallet(taken);
            } else if (storage.rack() && storage.available()) {
                storage.setPallet(pallet);
                setPallet(ItemStack.EMPTY);
            }
            return;
        }
        if (forkHeight == 0 && !pallet.isEmpty()) {
            BlockPos pos = BlockPos.containing(position().add(forward.scale(1.55)).add(0, 0.15, 0));
            if (player.mayUseItemAt(pos, Direction.UP, pallet) && player.mayInteract(level, pos) && CargoBlock.putOnFloor(level, pos, pallet)) {
                setPallet(ItemStack.EMPTY);
                return;
            }
        }
        WarehouseMod.overlay(player, Component.translatable("message.warehousemod.no_transfer"));
    }

    @Override
    protected void readAdditionalSaveData(ValueInput input) {
        entityData.set(KIND, Math.clamp(input.getIntOr("Kind", 0), 0, Kind.values().length - 1));
        entityData.set(ENERGY, Math.clamp(input.getIntOr("Energy", 0), 0, CAPACITY));
        float height = Math.clamp(input.getFloatOr("Extension", 0), 0, kind().rise);
        entityData.set(EXTENSION, height);
        target = height;
        setPallet(input.read("Pallet", ItemStack.CODEC).filter(stack -> stack.is(WarehouseMod.PALLET.get()))
            .map(stack -> stack.copyWithCount(1)).orElse(ItemStack.EMPTY));
    }

    @Override
    protected void addAdditionalSaveData(ValueOutput output) {
        output.putInt("Kind", kind().ordinal());
        output.putInt("Energy", energy());
        output.putFloat("Extension", extension());
        if (!pallet.isEmpty()) output.store("Pallet", ItemStack.CODEC, pallet);
    }

    @Override
    public boolean hurtServer(ServerLevel level, DamageSource source, float amount) {
        if (isInvulnerableToBase(source) || isRemoved()) return false;
        damage += amount;
        if (damage >= 12 || source.getEntity() instanceof Player player && player.isCreative()) {
            ejectPassengers();
            if (level.getGameRules().get(net.minecraft.world.level.gamerules.GameRules.ENTITY_DROPS)) {
                Block.popResource(level, blockPosition(), vehicleItem());
                if (!pallet.isEmpty()) Block.popResource(level, blockPosition(), pallet);
            }
            setPallet(ItemStack.EMPTY);
            discard();
        }
        return true;
    }

    private ItemStack vehicleItem() {
        ItemStack stack = new ItemStack(WarehouseMod.catalogItem(kind().id));
        CompoundTag data = new CompoundTag();
        data.putInt("Energy", energy());
        stack.set(DataComponents.CUSTOM_DATA, CustomData.of(data));
        return stack;
    }

    static final class VehicleItem extends Item {
        private final Kind kind;
        VehicleItem(Properties properties, Kind kind) { super(properties); this.kind = kind; }

        @Override
        public InteractionResult useOn(UseOnContext context) {
            if (!(context.getLevel() instanceof ServerLevel level)) return InteractionResult.SUCCESS;
            Player player = context.getPlayer();
            if (player == null || context.getClickedFace() != Direction.UP) return InteractionResult.FAIL;
            BlockPos pos = context.getClickedPos().above();
            Equipment vehicle = new Equipment(WarehouseMod.VEHICLE.get(), level);
            vehicle.entityData.set(KIND, kind.ordinal());
            vehicle.entityData.set(ENERGY, Math.clamp(context.getItemInHand()
                .getOrDefault(DataComponents.CUSTOM_DATA, CustomData.EMPTY).copyTag().getIntOr("Energy", 0), 0, CAPACITY));
            vehicle.snapTo(pos.getX() + 0.5, pos.getY(), pos.getZ() + 0.5, player.getYRot(), 0);
            if (!level.getWorldBorder().isWithinBounds(vehicle.getBoundingBox()) || !level.noCollision(vehicle, vehicle.getBoundingBox())
                || !level.addFreshEntity(vehicle)) return InteractionResult.FAIL;
            context.getItemInHand().consume(1, player);
            return InteractionResult.SUCCESS;
        }
    }

    record Controls(int vehicleId, byte keys) implements CustomPacketPayload {
        static final byte UP = 1, DOWN = 2, TRANSFER = 4;
        static final Type<Controls> TYPE = new Type<>(WarehouseMod.id("equipment_controls"));
        private static final StreamCodec<io.netty.buffer.ByteBuf, Controls> CODEC = StreamCodec.composite(
            ByteBufCodecs.VAR_INT, Controls::vehicleId, ByteBufCodecs.BYTE, Controls::keys, Controls::new);

        static void register(RegisterPayloadHandlersEvent event) {
            event.registrar("1").playToServer(TYPE, CODEC, (packet, context) -> {
                if (context.player() instanceof ServerPlayer player && player.getVehicle() instanceof Equipment vehicle
                    && vehicle.getControllingPassenger() == player && vehicle.getId() == packet.vehicleId()) {
                    vehicle.receive(packet.keys());
                }
            });
        }

        @Override
        public Type<Controls> type() { return TYPE; }
    }

    void receive(byte next) {
        int pressed = next & ~controls;
        if ((pressed & (Controls.UP | Controls.DOWN)) != 0) {
            int direction = (pressed & Controls.UP) != 0 ? 1 : -1;
            if (!kind().basket && stowed() && ElevatorBlocks.onPlatform((ServerLevel) level(), this)) {
                landingDirection = direction;
            } else if (kind() == Kind.FORKLIFT) {
                double shelf = direction > 0 ? Math.floor(target) : Math.ceil(target);
                target = Math.clamp(shelf + direction, 0, kind().rise);
            }
        }
        if ((pressed & Controls.TRANSFER) != 0) transfer = true;
        controls = next;
        controlTick = tickCount;
    }
}
