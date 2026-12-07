package net.easyplace.placement;

import net.easyplace.inventory.InventoryPickSourceMode;
import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;

@Environment(EnvType.CLIENT)
public record PlacementConfig(
    boolean hopperForceFacing,
    boolean fovFilter,
    double fovDegrees,
    InventoryPickSourceMode inventoryPickSource,
    int tickDelay,
    int placesPerTick
) {
}
