package net.easyplace;

import com.mojang.blaze3d.platform.InputConstants;
import net.easyplace.placement.PlacementConfig;
import net.easyplace.placement.PlacementManager;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keybinding.v1.KeyBindingHelper;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.resources.Identifier;

public final class EasyPlaceMod implements ClientModInitializer {
    private static final KeyMapping.Category CATEGORY = KeyMapping.Category.register(Identifier.fromNamespaceAndPath("easyplace", "controls"));

    private KeyMapping toggleKey;
    private PlacementManager manager;
    private PlacementConfig config;
    private boolean enabled;

    @Override
    public void onInitializeClient() {
        this.toggleKey = KeyBindingHelper.registerKeyBinding(new KeyMapping("key.easyplace.toggle", InputConstants.Type.KEYSYM, InputConstants.KEY_R, CATEGORY));
        this.manager = new PlacementManager(Minecraft.getInstance());

        ClientTickEvents.START_CLIENT_TICK.register(mc -> {
            while (this.toggleKey.consumeClick()) {
                this.toggle();
            }

            if (this.enabled) {
                this.manager.tickPre(this.config);
            }
        });
        ClientTickEvents.END_CLIENT_TICK.register(mc -> {
            if (this.enabled) {
                this.manager.tick(this.config);
            }
        });
    }

    private void toggle() {
        this.enabled = !this.enabled;
        if (this.enabled) {
            this.config = EasyPlaceConfig.load().toPlacementConfig();
            this.manager.start();
        } else {
            this.manager.reset();
        }
    }
}
