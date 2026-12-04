package net.easyplace;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import java.io.IOException;
import java.io.Reader;
import java.io.Writer;
import java.nio.file.Files;
import java.nio.file.Path;
import net.easyplace.inventory.InventoryPickSourceMode;
import net.easyplace.placement.PlacementConfig;
import net.fabricmc.loader.api.FabricLoader;

/** Cấu hình lưu ở config/easyplace.json, được nạp lại mỗi lần bật mod bằng phím. */
public final class EasyPlaceConfig {
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();

    public boolean allBlocks = true;
    public boolean rotationSpoof = true;
    public float maxYawChange = 120.0F;
    /** "Hotbar Only" hoặc "Server Range". */
    public String inventorySource = InventoryPickSourceMode.HOTBAR_ONLY.title();
    public boolean schematicOnly = true;
    public int tickDelay = 0;
    public boolean fovFilter = false;
    public float fovDegrees = 60.0F;
    public boolean schematicAura = true;
    public float auraRange = 4.0F;
    public boolean hopperForceFacing = true;
    public boolean debug = false;

    private static Path path() {
        return FabricLoader.getInstance().getConfigDir().resolve("easyplace.json");
    }

    public static EasyPlaceConfig load() {
        Path path = path();
        EasyPlaceConfig config = new EasyPlaceConfig();
        if (Files.isRegularFile(path)) {
            try (Reader reader = Files.newBufferedReader(path)) {
                EasyPlaceConfig loaded = GSON.fromJson(reader, EasyPlaceConfig.class);
                if (loaded != null) {
                    config = loaded;
                }
            } catch (Exception e) {
                EasyPlace.LOG.warn("Could not read {}: {}", path, e.getMessage());
            }
        }

        config.clamp();
        config.save();
        return config;
    }

    public void save() {
        try (Writer writer = Files.newBufferedWriter(path())) {
            GSON.toJson(this, writer);
        } catch (IOException e) {
            EasyPlace.LOG.warn("Could not write easyplace.json: {}", e.getMessage());
        }
    }

    private void clamp() {
        this.maxYawChange = Math.max(30.0F, Math.min(180.0F, this.maxYawChange));
        this.tickDelay = Math.max(0, Math.min(10, this.tickDelay));
        this.fovDegrees = Math.max(10.0F, Math.min(180.0F, this.fovDegrees));
        this.auraRange = Math.max(1.0F, Math.min(8.0F, this.auraRange));
        if (this.inventorySource == null) {
            this.inventorySource = InventoryPickSourceMode.HOTBAR_ONLY.title();
        }
    }

    public PlacementConfig toPlacementConfig() {
        return new PlacementConfig(
            this.allBlocks,
            this.rotationSpoof,
            this.maxYawChange,
            InventoryPickSourceMode.of(this.inventorySource),
            this.schematicOnly,
            this.tickDelay,
            this.schematicAura,
            this.auraRange,
            this.hopperForceFacing,
            this.debug,
            this.fovFilter,
            this.fovDegrees
        );
    }
}
