package com.potassium.client.mixin.crystal;

import com.potassium.client.module.combat.CrystalMacroModule;
import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.network.protocol.game.ClientboundAddEntityPacket;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Báo cho Crystal Macro ngay khi crystal vừa spawn trên client để đập tức thì, không đợi tick sau. */
@Environment(EnvType.CLIENT)
@Mixin(ClientPacketListener.class)
public abstract class MixinCrystalSpawn {
    @Inject(method = "handleAddEntity", at = @At("RETURN"))
    private void potassium$crystalSpawned(ClientboundAddEntityPacket packet, CallbackInfo ci) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || !mc.isSameThread()) {
            return;
        }

        Entity entity = mc.level.getEntity(packet.getId());
        if (entity != null) {
            CrystalMacroModule.onEntityAdded(entity);
        }
    }
}
