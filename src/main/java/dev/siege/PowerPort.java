package dev.siege;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraftforge.energy.EnergyStorage;

// Receive-only Forge Energy input for Mekanism universal cables.
final class PowerPort extends EnergyStorage {
    private final BlockEntity owner;

    PowerPort(BlockEntity owner, int capacity) {
        super(capacity, capacity, 0);
        this.owner = owner;
    }

    @Override public int receiveEnergy(int offered, boolean simulate) {
        if (offered <= 0 || owner.isRemoved()) return 0;
        int accepted = super.receiveEnergy(offered, simulate);
        if (!simulate && accepted > 0) owner.setChanged();
        return accepted;
    }

    void consume(int amount) {
        if (amount < 0 || amount > energy) throw new IllegalArgumentException("Invalid FE cost");
        energy -= amount;
        owner.setChanged();
    }

    void load(CompoundTag tag) {
        energy = Math.max(0, Math.min(capacity, tag.getInt(tag.contains("FE") ? "FE" : "EU")));
    }
}
