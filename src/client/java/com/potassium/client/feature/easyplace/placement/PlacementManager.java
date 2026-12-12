package com.potassium.client.feature.easyplace.placement;

import fi.dy.masa.litematica.world.WorldSchematic;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import com.potassium.client.feature.easyplace.inventory.InventoryManager;
import com.potassium.client.feature.easyplace.inventory.InventoryPickResult;
import com.potassium.client.feature.easyplace.schematic.SchematicManager;
import com.potassium.client.feature.easyplace.util.BlockStateUtil;
import com.potassium.client.feature.easyplace.util.PlacementUtil;
import com.potassium.client.feature.easyplace.util.StateRules;
import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.network.protocol.game.ServerboundMovePlayerPacket;
import net.minecraft.network.protocol.game.ServerboundPlayerInputPacket;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Input;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

/**
 * Logic tìm mục tiêu / chọn item / tính góc lấy từ PlacementManager của Anubis.
 * Khác bản gốc: không Baritone, không chờ server ACK, không thông báo,
 * xoay bằng packet (camera của bạn đứng yên) và đặt nhiều block mỗi tick.
 */
@Environment(EnvType.CLIENT)
public final class PlacementManager {
    private static final double MAX_YAW_CHANGE = 180.0;

    private enum Step { NONE, SKIPPED, PLACED }

    private final Minecraft mc;
    private final SchematicManager schematicManager;
    private final InventoryManager inventoryManager;
    private final DependencyManager dependencyManager;
    private final WaterPlacer waterPlacer;
    private final RedstoneTuner redstoneTuner;
    private final Map<Long, Long> blockedUntil = new HashMap<>();
    private final Map<Long, Long> lastPlaced = new HashMap<>();
    private final Map<Long, Integer> repeats = new HashMap<>();
    private long tick;
    private long lastPlacementTick = -1000L;
    private long placedCount;
    private boolean spoofSent;
    private Pending pending;

    /** Một lệnh đặt đã chọn xong, chờ gói xoay đi trước rồi mới click. */
    private record Plan(PlacementTarget found, BlockHitResult hit, float yaw, float pitch, boolean tempSneak, Step step) {
    }

    /** Các lệnh đặt cùng một góc xoay + cùng trạng thái ngồi, đặt chung trong 1 tick. */
    private record Pending(List<Plan> plans, float yaw, float pitch, boolean sneak) {
    }

    public PlacementManager(Minecraft mc) {
        this.mc = mc;
        this.schematicManager = new SchematicManager(mc);
        this.inventoryManager = new InventoryManager(mc);
        this.dependencyManager = new DependencyManager(mc);
        this.waterPlacer = new WaterPlacer(mc);
        this.redstoneTuner = new RedstoneTuner(mc);
    }

    public long placedCount() {
        return this.placedCount;
    }

    public void reset() {
        this.blockedUntil.clear();
        this.lastPlaced.clear();
        this.repeats.clear();
        this.inventoryManager.reset();
        this.waterPlacer.reset();
        this.redstoneTuner.reset();
        this.schematicManager.clear();
        this.lastPlacementTick = -1000L;
        this.pending = null;
        SpoofedRotation.clear();
    }

    /** Gọi 1 lần mỗi client tick (đầu tick). */
    public void tick(PlacementConfig config) {
        this.tick++;
        LocalPlayer player = this.mc.player;
        if (player == null || this.mc.level == null || this.mc.gameMode == null) {
            this.schematicManager.clear();
            return;
        }

        this.blockedUntil.entrySet().removeIf(entry -> entry.getValue() <= this.tick);
        if (this.tick % 100L == 0L) {
            this.lastPlaced.values().removeIf(t -> this.tick - t > 100L);
            this.repeats.keySet().retainAll(this.lastPlaced.keySet());
        }

        if (config.serverSafe()) {
            this.tickSafe(config, player);
            return;
        }

        this.pending = null;
        SpoofedRotation.clear();
        if (this.tick - this.lastPlacementTick <= config.tickDelay()) {
            return;
        }

        if (!this.schematicManager.hasActiveSchematic()) {
            return;
        }

        WorldSchematic world = this.schematicManager.getSchematicWorld();
        if (world == null) {
            return;
        }

        float ownYaw = player.getYRot();
        float ownPitch = player.getXRot();
        this.spoofSent = false;
        int budget = Math.max(1, config.placesPerTick());
        for (int i = 0; i < budget; i++) {
            Step step = this.placeOne(config, world, player);
            if (step == Step.NONE) {
                break;
            }

            if (step == Step.PLACED) {
                this.lastPlacementTick = this.tick;
            }
        }

        // Nước/dung nham theo schematic (xô): đặt nguồn và làm ngập lá/rễ cây, tối đa 1 lần mỗi tick.
        if ((config.placeWater() || config.placeLava() || config.waterlogBlocks())
            && this.waterPlacer.tryPlace(
                world, player, this.inventoryManager, config.inventoryPickSource(), this.tick,
                config.placeWater(), config.placeLava(), config.waterlogBlocks())) {
            this.spoofSent = true;
            this.lastPlacementTick = this.tick;
        }

        // Chỉnh tick repeater / chế độ comparator theo schematic (click chuột phải), tối đa 1 lần mỗi tick.
        if ((config.tuneRepeaters() || config.tuneComparators())
            && this.redstoneTuner.tryTune(world, player, this.tick, config.tuneRepeaters(), config.tuneComparators())) {
            this.spoofSent = true;
            this.lastPlacementTick = this.tick;
        }

        if (this.spoofSent) {
            // trả góc nhìn thật lên server để server không bị "kẹt" ở góc giả
            this.sendRotation(player, ownYaw, ownPitch);
        }
    }

    /** Chọn mục tiêu + tính góc/tia nhìn; chưa gửi gì lên server. step = NONE/SKIPPED nghĩa là không có lệnh đặt. */
    private Plan prepare(PlacementConfig config, WorldSchematic world, LocalPlayer player) {
        this.dependencyManager.setSmartFacing(config.smartFacing());
        PlacementTarget found = this.dependencyManager
            .searchForPlaceables(
                world,
                config.hopperForceFacing(),
                config.fovFilter(),
                (float)config.fovDegrees(),
                MAX_YAW_CHANGE,
                0.0F,
                null,
                this.blockedUntil::containsKey
            );
        if (found == null) {
            return new Plan(null, null, 0, 0, false, Step.NONE);
        }

        BlockPos targetPos = found.targetPos();
        BlockState expected = world.getBlockState(targetPos);
        Item required = BlockStateUtil.requiredItem(expected);
        if (required == null) {
            this.block(targetPos, 40L);
            return new Plan(null, null, 0, 0, false, Step.SKIPPED);
        }

        InventoryPickResult pick = this.inventoryManager.prepare(config.inventoryPickSource(), required, this.tick, false);
        if (pick.status() == InventoryPickResult.Status.WAITING) {
            return new Plan(null, null, 0, 0, false, Step.NONE);
        }

        if (pick.status() == InventoryPickResult.Status.MISSING) {
            this.block(targetPos, 20L);
            return new Plan(null, null, 0, 0, false, Step.SKIPPED);
        }

        boolean needsSneak = Clicks.usesClick(this.mc.level, found.neighborPos(), false) || found.sneak();
        // Không bắt người chơi giữ Shift: tự ngồi đúng 1 nhịp quanh lệnh đặt rồi đứng lại.
        boolean tempSneak = needsSneak && !player.isShiftKeyDown();

        if (player.getBoundingBox().intersects(new AABB(targetPos))) {
            this.block(targetPos, 2L);
            return new Plan(null, null, 0, 0, false, Step.SKIPPED);
        }

        float yaw = found.yaw();
        float pitch = found.pitch();
        double reach = player.blockInteractionRange();
        BlockHitResult hit;
        if (found.lookOverride() && found.hitCursor() != null) {
            // Xoay giả để block ra đúng hướng; tia nhìn thật vẫn phải nhắm trúng điểm đặt.
            Vec3 eyeNow = PlacementUtil.getEyePos(player);
            float[] aimRot = PlacementUtil.calcRotation(eyeNow, found.hitCursor());
            hit = PlacementUtil.rayTraceTowards(player, aimRot[0], aimRot[1], reach);
            if (!this.hitsTarget(hit, found)) {
                this.block(targetPos, 5L);
                return new Plan(null, null, 0, 0, false, Step.SKIPPED);
            }
        } else {
            hit = PlacementUtil.rayTraceTowards(player, yaw, pitch, reach);
        }

        if (!found.lookOverride() && !this.hitsTarget(hit, found)) {
            Vec3 eye = PlacementUtil.getEyePos(player);
            if (!PlacementUtil.isFaceVisibleToEye(found.neighborPos(), found.clickedFace(), eye)) {
                this.block(targetPos, 5L);
                return new Plan(null, null, 0, 0, false, Step.SKIPPED);
            }

            Vec3 cursor = found.hitCursor() != null
                ? found.hitCursor()
                : PlacementUtil.faceCenterCursor(found.neighborPos(), found.clickedFace());
            float[] rot = PlacementUtil.calcRotation(eye, cursor);
            yaw = rot[0];
            pitch = rot[1];
            hit = PlacementUtil.rayTraceTowards(player, yaw, pitch, reach);
            if (!this.hitsTarget(hit, found)) {
                this.block(targetPos, 5L);
                return new Plan(null, null, 0, 0, false, Step.SKIPPED);
            }
        }

        return new Plan(found, hit, yaw, pitch, tempSneak, Step.PLACED);
    }

    private Step placeOne(PlacementConfig config, WorldSchematic world, LocalPlayer player) {
        Plan plan = this.prepare(config, world, player);
        if (plan.found() == null) {
            return plan.step();
        }

        PlacementTarget found = plan.found();
        BlockPos targetPos = found.targetPos();
        BlockHitResult hit = plan.hit();
        float yaw = plan.yaw();
        float pitch = plan.pitch();
        boolean tempSneak = plan.tempSneak();
        if (player.getInventory().getSelectedSlot() != found.hotbarSlot()) {
            player.getInventory().setSelectedSlot(found.hotbarSlot());
        }

        // Xoay âm thầm: đổi góc tạm thời, gửi packet góc cho server, đặt block, rồi trả lại góc cũ.
        // Camera của bạn không bao giờ bị kéo vì mọi thứ xảy ra trong cùng một tick, trước khi vẽ khung hình.
        float ownYaw = player.getYRot();
        float ownPitch = player.getXRot();
        InteractionResult result;
        Input realKeys = player.input.keyPresses;
        boolean wasShift = player.isShiftKeyDown();
        try {
            if (tempSneak) {
                Input sneakKeys = new Input(realKeys.forward(), realKeys.backward(), realKeys.left(),
                    realKeys.right(), realKeys.jump(), true, realKeys.sprint());
                player.input.keyPresses = sneakKeys;
                player.setShiftKeyDown(true);
                player.connection.send(new ServerboundPlayerInputPacket(sneakKeys));
            }

            player.setYRot(yaw);
            player.setXRot(pitch);
            this.sendRotation(player, yaw, pitch);
            this.spoofSent = true;
            result = this.mc.gameMode.useItemOn(player, InteractionHand.MAIN_HAND, hit);
        } finally {
            player.setYRot(ownYaw);
            player.setXRot(ownPitch);
            if (tempSneak) {
                player.input.keyPresses = realKeys;
                player.setShiftKeyDown(wasShift);
                player.connection.send(new ServerboundPlayerInputPacket(realKeys));
            }
        }

        if (result.consumesAction()) {
            player.swing(InteractionHand.MAIN_HAND);
            this.placedCount++;
            this.markPlaced(targetPos);
            this.schematicManager.invalidate();
            this.inventoryManager.reset();
        } else {
            this.block(targetPos, 5L);
        }

        return Step.PLACED;
    }

    // ---------------------------------------------------------------------------------------
    // Chế độ server-safe
    // Tick N (cuối tick): chọn mục tiêu, đặt góc giả -> tick N+1 game tự gửi góc đó trong gói di chuyển chuẩn
    // -> cuối tick N+1: click đặt block (server đã có đúng góc) rồi chọn mục tiêu tiếp theo.
    // ---------------------------------------------------------------------------------------

    private void tickSafe(PlacementConfig config, LocalPlayer player) {
        if (this.pending != null) {
            this.executePending(player);
        }

        if (!this.schematicManager.hasActiveSchematic()) {
            return;
        }

        WorldSchematic world = this.schematicManager.getSchematicWorld();
        if (world == null) {
            return;
        }

        if (this.tick - this.lastPlacementTick <= config.tickDelay()) {
            return;
        }

        List<Plan> plans = new ArrayList<>();
        int budget = Math.max(1, config.placesPerTick());
        for (int i = 0; i < budget; i++) {
            Plan plan = this.prepare(config, world, player);
            if (plan.found() == null) {
                if (plan.step() == Step.SKIPPED) {
                    continue;
                }
                break;
            }

            if (!plans.isEmpty()) {
                Plan first = plans.get(0);
                // Khác góc xoay hoặc khác trạng thái ngồi thì để tick sau (mỗi tick server chỉ có 1 góc).
                if (Float.compare(first.yaw(), plan.yaw()) != 0
                    || Float.compare(first.pitch(), plan.pitch()) != 0
                    || first.tempSneak() != plan.tempSneak()) {
                    break;
                }
            }

            plans.add(plan);
            // Tạm giữ ô này để vòng tìm kế tiếp không chọn lại (block chưa thật sự đặt xuống).
            this.block(plan.found().targetPos(), 3L);
        }

        if (plans.isEmpty()) {
            return;
        }

        Plan first = plans.get(0);
        this.pending = new Pending(plans, first.yaw(), first.pitch(), first.tempSneak());
        SpoofedRotation.set(first.yaw(), first.pitch());
    }

    private void executePending(LocalPlayer player) {
        Pending batch = this.pending;
        this.pending = null;
        SpoofedRotation.clear();
        if (batch == null || this.mc.level == null || this.mc.gameMode == null) {
            return;
        }

        WorldSchematic world = this.schematicManager.getSchematicWorld();
        double reach = player.blockInteractionRange();
        Vec3 eye = PlacementUtil.getEyePos(player);
        float ownYaw = player.getYRot();
        float ownPitch = player.getXRot();
        Input realKeys = player.input.keyPresses;
        boolean wasShift = player.isShiftKeyDown();
        boolean sneakApplied = false;

        try {
            for (Plan plan : batch.plans()) {
                PlacementTarget found = plan.found();
                BlockPos targetPos = found.targetPos();
                BlockState expected = world != null ? world.getBlockState(targetPos) : null;
                BlockState current = this.mc.level.getBlockState(targetPos);
                // Kiểm tra lại: sau 1 tick thế giới có thể đã đổi.
                boolean free = current.isAir() || current.canBeReplaced() || expected != null && StateRules.slabHalf(current, expected);
                if (expected == null || expected.isAir() || !free
                    || this.mc.level.getBlockState(found.neighborPos()).isAir()
                    || player.getBoundingBox().intersects(new AABB(targetPos))
                    || eye.distanceTo(plan.hit().getLocation()) > reach + 0.5
                    || !this.dependencyManager.verify(expected, targetPos, plan.hit(), plan.yaw(), plan.pitch(), found.hotbarSlot(), plan.tempSneak() || player.isShiftKeyDown())) {
                    this.block(targetPos, 5L);
                    continue;
                }

                if (plan.tempSneak() && !sneakApplied) {
                    Input sneakKeys = new Input(realKeys.forward(), realKeys.backward(), realKeys.left(),
                        realKeys.right(), realKeys.jump(), true, realKeys.sprint());
                    player.input.keyPresses = sneakKeys;
                    player.setShiftKeyDown(true);
                    player.connection.send(new ServerboundPlayerInputPacket(sneakKeys));
                    sneakApplied = true;
                }

                if (player.getInventory().getSelectedSlot() != found.hotbarSlot()) {
                    player.getInventory().setSelectedSlot(found.hotbarSlot());
                }

                // Client dự đoán bằng đúng góc đã gửi; server đã nhận góc này từ gói di chuyển tick trước.
                player.setYRot(plan.yaw());
                player.setXRot(plan.pitch());
                InteractionResult result = this.mc.gameMode.useItemOn(player, InteractionHand.MAIN_HAND, plan.hit());
                player.setYRot(ownYaw);
                player.setXRot(ownPitch);

                if (result.consumesAction()) {
                    player.swing(InteractionHand.MAIN_HAND);
                    this.placedCount++;
                    this.lastPlacementTick = this.tick;
                    this.markPlaced(targetPos);
                    this.schematicManager.invalidate();
                    this.inventoryManager.reset();
                } else {
                    this.block(targetPos, 5L);
                }
            }
        } finally {
            player.setYRot(ownYaw);
            player.setXRot(ownPitch);
            if (sneakApplied) {
                player.input.keyPresses = realKeys;
                player.setShiftKeyDown(wasShift);
                player.connection.send(new ServerboundPlayerInputPacket(realKeys));
            }
        }
        // Góc thật quay lại server ở gói di chuyển của tick kế tiếp (yRotLast đang là góc giả nên game tự gửi).
    }

    private boolean hitsTarget(BlockHitResult hit, PlacementTarget found) {
        return hit != null
            && hit.getType() == HitResult.Type.BLOCK
            && hit.getBlockPos().equals(found.neighborPos())
            && hit.getDirection() == found.clickedFace();
    }

    /** Nếu cùng 1 ô bị đặt lại liên tục (server từ chối), tăng dần thời gian nghỉ. */
    private void markPlaced(BlockPos pos) {
        long key = pos.asLong();
        Long previous = this.lastPlaced.put(key, this.tick);
        if (previous != null && this.tick - previous <= 40L) {
            int n = this.repeats.merge(key, 1, Integer::sum);
            this.block(pos, Math.min(200L, 4L << Math.min(5, n)));
        } else {
            this.repeats.remove(key);
            this.block(pos, 2L);
        }
    }

    private void block(BlockPos pos, long ticks) {
        this.blockedUntil.put(pos.asLong(), this.tick + ticks);
    }

    private void sendRotation(LocalPlayer player, float yaw, float pitch) {
        player.connection
            .send(
                new ServerboundMovePlayerPacket.PosRot(
                    player.getX(), player.getY(), player.getZ(), yaw, pitch, player.onGround(), player.horizontalCollision
                )
            );
    }
}
