package org.ja4.warehousemod;

import net.minecraft.server.level.ServerPlayer;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.EntityMountEvent;

@EventBusSubscriber(modid = WarehouseMod.ID)
final class EquipmentRiders {
    @SubscribeEvent
    static void dismount(EntityMountEvent event) {
        if (event.isDismounting() && event.getEntityMounting() instanceof ServerPlayer rider
            && event.getEntityBeingMounted() instanceof Equipment equipment
            && equipment.isAlive() && rider.isAlive() && rider.isShiftKeyDown()
            && rider.containerMenu != rider.inventoryMenu) event.setCanceled(true);
    }
}
