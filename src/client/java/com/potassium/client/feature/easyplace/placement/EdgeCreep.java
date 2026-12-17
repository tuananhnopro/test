package com.potassium.client.feature.easyplace.placement;

import com.potassium.client.feature.combat.ServerRotation;
import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.player.Input;
import net.minecraft.world.phys.Vec3;

/**
 * Edge creep: khi hết chỗ đặt được từ vị trí đang đứng, tự ngồi (sneak) và nhích về phía block cần đặt.
 * Chỉ dùng phím vanilla (sneak + đi), không sửa vận tốc; sneak của vanilla tự chặn không cho rơi khỏi mép.
 * PlacementManager đặt mục tiêu mỗi tick, MixinKeyboardInputRotation gọi {@link #apply} khi xử lý phím.
 */
@Environment(EnvType.CLIENT)
public final class EdgeCreep {
    /** Gần hơn mức này (block, theo mặt phẳng ngang) thì chỉ ngồi, không đi thêm. */
    private static final double ARRIVED = 0.6;

    private static Vec3 goal;

    private EdgeCreep() {
    }

    static void set(Vec3 target) {
        goal = target;
    }

    static void clear() {
        goal = null;
    }

    /** Trả về phím đã chỉnh; trả đúng đối tượng cũ nếu không can thiệp. */
    public static Input apply(LocalPlayer player, Input keys) {
        Vec3 target = goal;
        if (target == null || !player.onGround()) {
            return keys;
        }

        // Người chơi tự bấm di chuyển: nhường quyền điều khiển.
        if (keys.forward() || keys.backward() || keys.left() || keys.right() || keys.jump()) {
            return keys;
        }

        double dx = target.x - player.getX();
        double dz = target.z - player.getZ();
        if (dx * dx + dz * dz <= ARRIVED * ARRIVED) {
            return new Input(false, false, false, false, false, true, false);
        }

        // Đổi hướng tới mục tiêu sang phím tương đối với camera thật (yaw 0 nhìn +Z, bên phải là yaw dương).
        float wanted = (float) (Mth.atan2(-dx, dz) * (180.0 / Math.PI));
        float diff = Mth.wrapDegrees(wanted - ServerRotation.camera(player)[0]);
        float abs = Math.abs(diff);
        boolean forward = abs < 67.5F;
        boolean backward = abs > 112.5F;
        boolean right = diff > 22.5F && diff < 157.5F;
        boolean left = diff < -22.5F && diff > -157.5F;
        return new Input(forward, backward, left, right, false, true, false);
    }
}
