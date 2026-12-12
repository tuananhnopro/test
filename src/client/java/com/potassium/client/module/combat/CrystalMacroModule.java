package com.potassium.client.module.combat;

import com.potassium.client.feature.combat.CombatInput;
import com.potassium.client.feature.combat.CombatMacroLock;
import com.potassium.client.feature.combat.AnchorGuard;
import com.potassium.client.feature.combat.LootLatch;
import com.potassium.client.feature.combat.Rotation;
import com.potassium.client.feature.combat.RotationUtils;
import com.potassium.client.feature.combat.ServerRotation;
import com.potassium.client.gui.ModuleCategory;
import com.potassium.client.module.Module;
import com.potassium.client.setting.BoolSetting;
import com.potassium.client.setting.NumberSetting;

import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.multiplayer.PlayerInfo;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.boss.enderdragon.EndCrystal;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

import java.util.HashMap;
import java.util.Map;

/**
 * Crystal Macro: nhìn vào obsidian/bedrock rồi GIỮ chuột phải. Module tự đặt crystal lên block đó và
 * tự đập crystal vừa đặt, lặp lại liên tục tới khi hết crystal. Dùng xoay cam ngầm (ServerRotation): server nhận
 * hướng nhìn vào mặt trên block còn camera của bạn không đổi, nên không cần nhìn vào hitbox crystal. Hết crystal trong hotbar sẽ tự lấy từ túi đồ.
 */
public class CrystalMacroModule extends Module {
    public final BoolSetting silentRotation = add(new BoolSetting(
            "Silent rotation", "Bật: xoay cam ngầm (server nhận hướng nhìn vào block, camera bạn không đổi). Tắt: click theo hình học, không xoay", true));
    public final BoolSetting instantBreak = add(new BoolSetting(
            "Instant break", "Đập crystal ngay khi nhận gói spawn từ server rồi đặt tiếp luôn, không đợi tick sau (nhanh hơn rõ khi ping cao)", true));
    public final BoolSetting throughBlocks = add(new BoolSetting(
            "Break through blocks", "Đập crystal dù có block chắn giữa (vd. đứng dưới obsidian). Dễ bị anti-cheat kiểm tra tầm nhìn phát hiện", true));
    public final NumberSetting breakDelay = add(new NumberSetting(
            "Break delay", "Nghỉ giữa các lần đập crystal (tick)", 0, 0, 10, 1));
    public final NumberSetting placeDelay = add(new NumberSetting(
            "Place delay", "Nghỉ thêm giữa các lần đặt crystal (tick)", 0, 0, 10, 1));
    public final BoolSetting autoSwitch = add(new BoolSetting(
            "Auto switch", "Tự chuyển sang crystal trong hotbar (tắt = phải đang cầm crystal)", true));
    public final BoolSetting autoRefill = add(new BoolSetting(
            "Auto refill", "Hết crystal trong hotbar thì tự lấy từ túi đồ", true));
    public final NumberSetting refillDelay = add(new NumberSetting(
            "Refill delay", "Nghỉ giữa các lần lấy crystal từ túi đồ (tick)", 2, 1, 10, 1));
    public final BoolSetting switchBack = add(new BoolSetting(
            "Switch back", "Quay lại ô hotbar ban đầu khi nhả chuột", true));

    private static CrystalMacroModule instance;
    private boolean engaged;
    private BlockPos base;
    private int tick;
    private int lastBreak = -1000;
    private int lastPlace = -1000;
    private int lastRefill = -1000;
    private int savedSlot = -1;
    private int ownSlot = -1;
    private int crystalSlot = -1;
    private final Map<Integer, Integer> ghosts = new HashMap<>(); // id crystal vừa đập -> tick hết hạn bỏ qua

    public CrystalMacroModule() {
        super("Crystal Macro", "Nhìn vào obsidian + giữ chuột phải: tự đặt và đập crystal liên tục", ModuleCategory.COMBAT);
        instance = this;
    }

    /** Gọi từ mixin khi client vừa thêm một entity do server báo (xem MixinCrystalSpawn). */
    public static void onEntityAdded(Entity entity) {
        CrystalMacroModule macro = instance;
        if (macro != null && macro.isEnabled() && entity instanceof EndCrystal crystal) {
            macro.breakOnSpawn(crystal);
        }
    }

    private void breakOnSpawn(EndCrystal crystal) {
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer player = mc.player;
        ClientLevel level = mc.level;
        if (!instantBreak.get() || !engaged || !silentRotation.get() || base == null
                || player == null || level == null || mc.gameMode == null || mc.screen != null) {
            return;
        }

        BlockPos above = base.above();
        if (!crystal.blockPosition().equals(above) || ghosts.containsKey(crystal.getId())) return;
        if (tick - lastBreak <= breakDelay.getInt()) return;
        if (player.getOffhandItem().is(Items.GLOWSTONE) || player.isUsingItem()) return;
        if (!player.getMainHandItem().is(Items.END_CRYSTAL)) return;

        // Dùng đúng hướng nhìn server đã nhận (đang nhìn vào mặt trên block) -> không cần chờ gói xoay mới.
        Rotation sent = ServerRotation.sent();
        if (sent == null) return;
        Vec3 direction = Vec3.directionFromRotation(sent.pitch(), sent.yaw());
        Vec3 eye = player.getEyePosition();
        if (!canBreak(player, crystal, eye, direction)) return;

        mc.gameMode.attack(player, crystal);
        player.swing(InteractionHand.MAIN_HAND);
        CombatInput.noteAction(player);
        lastBreak = tick;
        ghosts.put(crystal.getId(), tick + Math.max(3, rttTicks(mc, player) + 2));
        tryPlace(mc, player, level, direction);
    }

    @Override
    protected void onEnable() {
        reset();
    }

    @Override
    protected void onDisable() {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player != null) restoreSlot(mc.player);
        reset();
    }

    /** Chạy ở đầu tick để chặn click chuột phải của game trước khi nó tự đặt crystal. */
    @Override
    protected void onPreTick(Minecraft mc) {
        tick++;
        LocalPlayer player = mc.player;
        if (player == null || mc.level == null || mc.gameMode == null || player.isDeadOrDying()
                || mc.gameMode.getPlayerMode() == GameType.SPECTATOR) {
            reset();
            return;
        }

        LootLatch.update(mc, player);
        ClientLevel level = mc.level;
        boolean holding = CombatInput.isPhysicallyDown(mc, mc.options.keyUse);

        if (mc.screen != null || !holding || LootLatch.latched() || LootLatch.killedNow()) {
            if (engaged) {
                restoreSlot(player);
                reset();
            }
            base = null;
            // Vừa hạ người và còn đang giữ chuột: không để game tự đặt crystal lên đống đồ.
            if (LootLatch.latched() && mc.screen == null && player.getMainHandItem().is(Items.END_CRYSTAL)) {
                CombatInput.suppressUse(mc);
            }
            return;
        }

        Inventory inventory = player.getInventory();

        // Chọn block đang nhìn (obsidian/bedrock). Khi đã bắt đầu thì giữ mục tiêu dù không còn nhìn đúng.
        BlockPos looked = lookedBase(player, level);
        if (looked != null) {
            base = looked;
        }
        if (base == null || !AnchorGuard.isBase(level.getBlockState(base))) {
            if (engaged) { restoreSlot(player); reset(); }
            return;
        }

        if (!engaged) {
            if (looked == null) return; // chỉ bắt đầu khi đang nhìn vào obsidian/bedrock
            if (CombatInput.actedThisTick(player) || player.isUsingItem() || CombatMacroLock.heldByOther(this)) return;
            if (!player.getMainHandItem().is(Items.END_CRYSTAL)
                    && !(autoSwitch.get() && (hotbarCrystal(inventory) != -1 || inventoryCrystal(inventory) != -1))) {
                return;
            }
            if (!CombatMacroLock.tryAcquire(this)) return;
            engaged = true;
            savedSlot = inventory.getSelectedSlot();
        }

        // Từ đây module điều khiển chuột: nuốt click của game.
        CombatInput.takeAttackClicks(mc);
        CombatInput.suppressUse(mc);

        ghosts.values().removeIf(until -> tick > until);
        if (player.getOffhandItem().is(Items.GLOWSTONE) || player.isUsingItem()) return;

        // 1) Đảm bảo có crystal trong tay.
        if (!ensureCrystalInHand(mc, player, inventory)) return;

        Vec3 eye = player.getEyePosition();
        Vec3 top = new Vec3(base.getX() + 0.5, base.getY() + 1.0, base.getZ() + 0.5);
        BlockPos above = base.above();

        // 2) Hướng nhìn dùng để đập/đặt. Silent rotation: server nhận hướng nhìn vào mặt trên block
        //    (một hướng đủ cho cả đập lẫn đặt), camera của bạn không đổi.
        Vec3 direction = null;
        if (silentRotation.get()) {
            if (!ServerRotation.canRotate(player)) return;
            ServerRotation.request(RotationUtils.fromTo(eye, top));
            Rotation sent = ServerRotation.sent();
            if (sent == null) return; // chờ gói di chuyển đầu tiên mang hướng nhìn mới
            direction = Vec3.directionFromRotation(sent.pitch(), sent.yaw());
        }

        // 3) Đập crystal đang đứng trên block.
        EndCrystal crystal = crystalAt(level, above);
        if (crystal != null && !ghosts.containsKey(crystal.getId())) {
            if (tick - lastBreak <= breakDelay.getInt()) return;
            if (!canBreak(player, crystal, eye, direction)) return;

            mc.gameMode.attack(player, crystal);
            player.swing(InteractionHand.MAIN_HAND);
            CombatInput.noteAction(player);
            lastBreak = tick;
            ghosts.put(crystal.getId(), tick + Math.max(3, rttTicks(mc, player) + 2));
            crystal = null; // vừa đập -> coi như chỗ trống, đặt luôn trong cùng tick
        }

        // 4) Đặt crystal mới (chỉ khi không còn crystal "sống" trên block).
        if (crystal != null && !ghosts.containsKey(crystal.getId())) return;
        tryPlace(mc, player, level, direction);
    }

    /** Đặt crystal lên block đang nhắm. Trả về true nếu đã click. */
    private boolean tryPlace(Minecraft mc, LocalPlayer player, ClientLevel level, Vec3 direction) {
        BlockPos above = base.above();
        if (!canHost(level, above)) return false;
        if (!player.getMainHandItem().is(Items.END_CRYSTAL)) return false;
        // Vừa đập xong một crystal tức là crystal trước đã được server xác nhận -> không cần đợi thêm theo ping.
        int wait = lastBreak >= lastPlace ? 0 : Math.max(1, rttTicks(mc, player) - 1);
        if (tick - lastPlace < wait + placeDelay.getInt()) return false;

        BlockHitResult hit;
        if (direction != null) {
            Rotation sent = ServerRotation.sent();
            if (sent == null) return false;
            hit = AnchorGuard.trace(level, player, new AnchorGuard.Look(sent.yaw(), sent.pitch()));
            if (hit == null || !hit.getBlockPos().equals(base)) return false;
        } else {
            Vec3 eye = player.getEyePosition();
            Vec3 top = new Vec3(base.getX() + 0.5, base.getY() + 1.0, base.getZ() + 0.5);
            double reach = player.blockInteractionRange();
            if (eye.distanceToSqr(top) > reach * reach) return false;
            hit = new BlockHitResult(top, Direction.UP, base, false);
        }

        AnchorGuard.click(mc, player, hit);
        lastPlace = tick;
        return true;
    }

    /** Có thể đập crystal này không: trong tầm, trúng hướng nhìn (nếu xoay ngầm) và tầm nhìn (nếu không cho xuyên block). */
    private boolean canBreak(LocalPlayer player, EndCrystal crystal, Vec3 eye, Vec3 direction) {
        AABB box = crystal.getBoundingBox();
        Vec3 point;
        if (direction != null) {
            var hit = box.clip(eye, eye.add(direction.scale(player.entityInteractionRange())));
            if (hit.isEmpty()) return false;
            point = hit.get();
        } else {
            if (!player.isWithinEntityInteractionRange(box, 0.0)) return false;
            point = box.getCenter();
        }
        return throughBlocks.get() || CombatInput.lineIsClear(player, eye, point);
    }

    // ------------------------------------------------------------------ tay cầm / kho đồ

    /** Trả về true nếu tay chính đang cầm crystal và sẵn sàng. */
    private boolean ensureCrystalInHand(Minecraft mc, LocalPlayer player, Inventory inventory) {
        if (player.getMainHandItem().is(Items.END_CRYSTAL)) {
            crystalSlot = inventory.getSelectedSlot();
            return true;
        }

        int slot = hotbarCrystal(inventory);
        if (slot != -1) {
            if (!autoSwitch.get()) return false;
            inventory.setSelectedSlot(slot);
            ownSlot = slot;
            crystalSlot = slot;
            return true;
        }

        // Hết crystal trong hotbar -> lấy từ túi đồ.
        if (autoRefill.get() && tick - lastRefill >= refillDelay.getInt()
                && player.containerMenu == player.inventoryMenu && player.inventoryMenu.getCarried().isEmpty()) {
            int from = inventoryCrystal(inventory);
            if (from != -1) {
                int to = refillTarget(inventory);
                mc.gameMode.handleInventoryMouseClick(
                        player.inventoryMenu.containerId, from, to, ClickType.SWAP, player);
                lastRefill = tick;
                crystalSlot = to;
            }
        }
        return false;
    }

    /** Ô hotbar nhận crystal: ô crystal lần trước nếu trống, ô trống đầu tiên, nếu không thì ô đang chọn. */
    private int refillTarget(Inventory inventory) {
        if (crystalSlot >= 0 && crystalSlot < 9 && inventory.getItem(crystalSlot).isEmpty()) return crystalSlot;
        for (int i = 0; i < 9; i++) {
            if (inventory.getItem(i).isEmpty()) return i;
        }
        return inventory.getSelectedSlot();
    }

    private static int hotbarCrystal(Inventory inventory) {
        for (int i = 0; i < 9; i++) {
            if (inventory.getItem(i).is(Items.END_CRYSTAL)) return i;
        }
        return -1;
    }

    /** Chỉ số ô trong inventoryMenu (9-35) chứa crystal, hoặc -1. */
    private static int inventoryCrystal(Inventory inventory) {
        for (int i = 9; i < 36; i++) {
            if (inventory.getItem(i).is(Items.END_CRYSTAL)) return i;
        }
        return -1;
    }

    private void restoreSlot(LocalPlayer player) {
        Inventory inventory = player.getInventory();
        if (switchBack.get() && Inventory.isHotbarSlot(savedSlot) && ownSlot != -1
                && inventory.getSelectedSlot() == ownSlot) {
            inventory.setSelectedSlot(savedSlot);
        }
    }

    private void reset() {
        engaged = false;
        base = null;
        savedSlot = -1;
        ownSlot = -1;
        ghosts.clear();
        CombatMacroLock.release(this);
    }

    // ------------------------------------------------------------------ hình học / an toàn

    private static BlockPos lookedBase(LocalPlayer player, ClientLevel level) {
        if (player.pick(player.blockInteractionRange(), 1.0F, false) instanceof BlockHitResult hit
                && hit.getType() == HitResult.Type.BLOCK
                && AnchorGuard.isBase(level.getBlockState(hit.getBlockPos()))) {
            return hit.getBlockPos().immutable();
        }
        return null;
    }

    private static EndCrystal crystalAt(ClientLevel level, BlockPos above) {
        for (EndCrystal crystal : level.getEntitiesOfClass(EndCrystal.class, new AABB(above))) {
            if (crystal.isAlive() && crystal.blockPosition().equals(above)) return crystal;
        }
        return null;
    }

    /** Ô phía trên block trống (không block, không thực thể sống ngoại trừ crystal đã bị đập). */
    private boolean canHost(ClientLevel level, BlockPos above) {
        if (!level.isEmptyBlock(above)) return false;
        AABB space = new AABB(above.getX(), above.getY(), above.getZ(), above.getX() + 1.0, above.getY() + 2.0, above.getZ() + 1.0);
        for (net.minecraft.world.entity.Entity entity : level.getEntities((net.minecraft.world.entity.Entity) null, space)) {
            if (entity.isAlive() && !ghosts.containsKey(entity.getId())) return false;
        }
        return true;
    }

    private static int rttTicks(Minecraft mc, LocalPlayer player) {
        if (mc.getConnection() == null) return 1;
        PlayerInfo info = mc.getConnection().getPlayerInfo(player.getUUID());
        int ms = info == null ? 0 : Math.max(info.getLatency(), 0);
        return Math.max(1, ms / 50);
    }
}
