package org.ja4.warehousemod;

import net.minecraft.world.level.block.entity.BlockEntity;
import net.neoforged.neoforge.transfer.energy.SimpleEnergyHandler;
import net.neoforged.neoforge.transfer.transaction.SnapshotJournal;
import net.neoforged.neoforge.transfer.transaction.TransactionContext;

final class PowerBuffer extends SimpleEnergyHandler {
    private final BlockEntity owner;
    private final boolean generator;
    private long outputTick = Long.MIN_VALUE;
    private int sent;
    private final SnapshotJournal<Integer> outputBudget = new SnapshotJournal<>() {
        @Override
        protected Integer createSnapshot() { return sent; }

        @Override
        protected void revertToSnapshot(Integer previous) { sent = previous; }
    };

    PowerBuffer(BlockEntity owner, int capacity, boolean generator) {
        super(capacity, generator ? 0 : 100, generator ? 40 : 0);
        this.owner = owner;
        this.generator = generator;
    }

    @Override
    public int extract(int amount, TransactionContext transaction) {
        if (!generator || owner.isRemoved() || owner.getLevel() == null) return 0;
        long tick = owner.getLevel().getGameTime();
        if (tick != outputTick) {
            sent = 0;
            outputTick = tick;
        }
        int moved = super.extract(Math.min(amount, 40 - sent), transaction);
        if (moved > 0) {
            outputBudget.updateSnapshots(transaction);
            sent += moved;
        }
        return moved;
    }

    boolean spend(int amount) {
        if (amount > getAmountAsInt()) return false;
        set(getAmountAsInt() - amount);
        return true;
    }

    void restore(int amount) { set(Math.clamp(amount, 0, getCapacityAsInt())); }

    @Override
    protected void onEnergyChanged(int oldAmount) { owner.setChanged(); }
}
