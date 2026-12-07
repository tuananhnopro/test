package com.potassium.client.module.impl;

import com.potassium.client.gui.ModuleCategory;
import com.potassium.client.module.Module;
import com.potassium.client.setting.BoolSetting;
import com.potassium.client.setting.EnumSetting;
import com.potassium.client.setting.NumberSetting;

import net.easyplace.inventory.InventoryPickSourceMode;
import net.easyplace.placement.PlacementConfig;
import net.easyplace.placement.PlacementManager;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;

/**
 * Easy Place (tách từ Anubis): tự đặt block còn thiếu của schematic Litematica.
 * Xoay bằng packet nên camera của bạn đứng yên; đặt nhiều block mỗi tick; không Baritone.
 * Thông báo duy nhất: dòng trên màn hình khi bật/tắt.
 */
public class EasyPlaceModule extends Module {
    public final NumberSetting speed = add(new NumberSetting(
            "Speed", "Số block đặt mỗi tick (cao quá dễ bị anticheat bắt)", 6, 1, 64, 1));
    public final NumberSetting delay = add(new NumberSetting(
            "Delay", "Nghỉ giữa các lượt đặt (tick)", 0, 0, 20, 1));
    public final EnumSetting<InventoryPickSourceMode> source = add(new EnumSetting<>(
            "Source", "Lấy block từ đâu (click trái = tiếp, click phải = lùi)", InventoryPickSourceMode.HOTBAR_ONLY));
    public final BoolSetting hopperFacing = add(new BoolSetting(
            "Hopper force facing", "Ép hướng phễu đúng theo schematic", true));
    public final BoolSetting fovFilter = add(new BoolSetting(
            "FOV filter", "Chỉ đặt block nằm trong tầm nhìn", false));
    public final NumberSetting fovDegrees = add(new NumberSetting(
            "FOV degrees", "Góc tầm nhìn cho FOV filter", 60, 10, 180, 1));

    private PlacementManager manager;

    public EasyPlaceModule() {
        super("Easy Place", "Tự đặt block theo schematic Litematica, nhanh, không xoay camera", ModuleCategory.MISC);
        setExclusiveGroup("player-actions");
        fovDegrees.showIf(() -> fovFilter.get());
    }

    @Override
    protected void onEnable() {
        FabricLoader loader = FabricLoader.getInstance();
        if (!loader.isModLoaded("litematica") || !loader.isModLoaded("malilib")) {
            notify("Easy Place: cần cài Litematica + malilib");
            setEnabled(false);
            return;
        }

        if (manager == null) {
            manager = new PlacementManager(Minecraft.getInstance());
        }
        manager.reset();
        notify("Easy Place: ĐANG CHẠY");
    }

    @Override
    protected void onDisable() {
        if (manager != null) {
            manager.reset();
        }
        notify("Easy Place: TẮT");
    }

    @Override
    protected void onTick(Minecraft client) {
        if (manager == null) return;
        manager.tick(new PlacementConfig(
                hopperFacing.get(),
                fovFilter.get(),
                fovDegrees.get(),
                source.get(),
                delay.getInt(),
                speed.getInt()));
    }

    private static void notify(String text) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player != null) {
            mc.player.displayClientMessage(Component.literal(text), true);
        }
    }
}
