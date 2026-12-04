package net.easyplace.placement;

import net.easyplace.inventory.InventoryPickSourceMode;
import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;

@Environment(EnvType.CLIENT)
public record PlacementConfig(
    boolean allBlocks,
    boolean rotationSpoof,
    double maxYawChange,
    InventoryPickSourceMode inventoryPickSource,
    boolean schematicOnly,
    int tickDelay,
    boolean schematicAura,
    double auraRange,
    boolean hopperForceFacing,
    boolean debug,
    boolean fovFilter,
    double fovDegrees
) {
}
