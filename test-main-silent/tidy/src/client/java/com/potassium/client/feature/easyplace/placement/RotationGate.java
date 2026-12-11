package com.potassium.client.feature.easyplace.placement;

import com.potassium.client.feature.combat.Rotation;
import com.potassium.client.feature.combat.ServerRotation;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.network.protocol.game.ServerboundMovePlayerPacket;
import net.minecraft.util.Mth;

/**
 * Cổng hướng nhìn cho mọi hành động đặt/click của Easy Place.
 *
 * Chế độ silent (mặc định): hướng nhìn được gửi bằng chính gói di chuyển bình thường của tick
 * (qua ServerRotation, giống CrystalMacro và Rotations của Meteor), và chỉ hành động khi server
 * đã biết hướng đó. Không gửi thêm gói di chuyển nào, nên không bị coi là gói thừa.
 *
 * Chế độ manual (cũ): tự gửi gói hướng giả ngay trước lệnh đặt rồi gửi gói trả hướng thật.
 */
public final class RotationGate {
    private static final float TOLERANCE = 1.0F;
    private static boolean silent = true;

    private RotationGate() {
    }

    public static void setSilent(boolean value) {
        silent = value;
    }

    /** Có đang dùng đường xoay qua gói di chuyển bình thường không. */
    public static boolean useSilent(LocalPlayer player) {
        return silent && ServerRotation.canRotate(player);
    }

    /** Chế độ cũ: người gọi phải tự gửi gói hướng giả và gói trả hướng thật. */
    public static boolean manualActive(LocalPlayer player) {
        return !useSilent(player);
    }

    /**
     * Silent: yêu cầu hướng nhìn này và cho biết server đã biết nó chưa (chưa thì tick sau thử lại).
     * Manual: luôn sẵn sàng.
     */
    public static boolean ready(LocalPlayer player, float yaw, float pitch) {
        if (!useSilent(player)) {
            return true;
        }

        ServerRotation.request(new Rotation(yaw, pitch));
        Rotation sent = ServerRotation.sent();
        return sent != null
            && Math.abs(Mth.wrapDegrees(sent.yaw() - yaw)) <= TOLERANCE
            && Math.abs(sent.pitch() - pitch) <= TOLERANCE;
    }

    /** Manual: gửi gói hướng giả ngay. Silent: không gửi gì (hướng đã đi cùng gói di chuyển thường). */
    public static void sendManual(LocalPlayer player, float yaw, float pitch) {
        if (useSilent(player)) {
            return;
        }

        player.connection
            .send(
                new ServerboundMovePlayerPacket.PosRot(
                    player.getX(), player.getY(), player.getZ(), yaw, pitch, player.onGround(), player.horizontalCollision
                )
            );
    }
}
