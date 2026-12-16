package com.potassium.client.module.misc;

import com.potassium.client.gui.ItemInputScreen;
import com.potassium.client.gui.ModuleCategory;
import com.potassium.client.module.Module;
import com.potassium.client.setting.BoolSetting;
import com.potassium.client.setting.ButtonSetting;
import com.potassium.client.setting.ItemListSetting;
import com.potassium.client.setting.NumberSetting;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.ItemLore;

import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * AH Sniper: mở /ah, tìm món có giá <= Max price, bấm mua rồi bấm kính xanh để xác nhận
 * (kính đỏ = hủy, không bao giờ bấm).
 * Viết lại từ đầu bằng Mojang mappings. Định dạng lore giá khác nhau tuỳ server,
 * nếu không đọc được giá thì sửa PRICE_PATTERN.
 */
public class AhSniperModule extends Module {
    private enum State { IDLE, WAIT_AH_OPEN, SCANNING, WAIT_CONFIRM, CONFIRMING }

    private static final Pattern PRICE_PATTERN =
            Pattern.compile("(?i)(?:price|gi[aá])[^\\d]*(\\d[\\d.]*)\\s*([kmb])?");

    public final NumberSetting maxPriceK = add(new NumberSetting(
            "Max price (K)", "Giá tối đa, đơn vị nghìn ($). Ví dụ 1500 = $1.5M", 100, 0, 1_000_000, 10));
    public final BoolSetting shulkerOnly = add(new BoolSetting(
            "Shulker only", "Mua thêm mọi loại shulker box (cộng với danh sách item)", false));

    /** Danh sách item cần mua. Để trống và tắt Shulker only = mua mọi món đủ rẻ. */
    private final ItemListSetting wanted = add(new ItemListSetting(
            "Wanted items", "Danh sách item cần mua"));
    public final ButtonSetting addItem = add(new ButtonSetting(
            "Add item", "Nhập tên item cần mua (ví dụ elytra, totem_of_undying)",
            () -> "Add (" + wanted.size() + ")", () -> openInput(true), null));
    public final ButtonSetting removeItem = add(new ButtonSetting(
            "Remove item", "Nhập tên item muốn xoá khỏi danh sách",
            () -> "Remove", () -> openInput(false), null));
    public final ButtonSetting showList = add(new ButtonSetting(
            "Show list", "In danh sách item cần mua ra chat",
            () -> "Show", this::printList, null));
    public final ButtonSetting clearList = add(new ButtonSetting(
            "Clear list", "Xoá toàn bộ danh sách (rỗng = mua mọi món đủ rẻ)",
            () -> "Clear", wanted::clear, null));
    public final NumberSetting delay = add(new NumberSetting(
            "Delay", "Delay giữa các hành động (tick)", 4, 1, 40, 1));
    public final NumberSetting timeout = add(new NumberSetting(
            "Timeout", "Chờ GUI tối đa bao nhiêu tick rồi thử lại", 60, 10, 200, 5));

    private State state = State.IDLE;
    private int ticks;

    public AhSniperModule() {
        super("AH Sniper", "Tự mua đồ rẻ trong /ah", ModuleCategory.MISC);
        setExclusiveGroup("player-actions");
    }

    @Override
    protected void onEnable() { reset(); }

    @Override
    protected void onDisable() { reset(); }

    private void reset() {
        state = State.IDLE;
        ticks = 0;
    }

    private void next(State s) {
        state = s;
        ticks = 0;
    }

    @Override
    protected void onTick(Minecraft mc) {
        if (mc.player == null || mc.gameMode == null || mc.getConnection() == null) {
            reset();
            return;
        }
        if (++ticks < delay.getInt()) return;

        AbstractContainerMenu menu = mc.screen instanceof AbstractContainerScreen<?> screen ? screen.getMenu() : null;

        switch (state) {
            case IDLE -> {
                mc.getConnection().sendCommand("ah");
                next(State.WAIT_AH_OPEN);
            }
            case WAIT_AH_OPEN -> {
                if (menu != null && !isConfirmScreen(menu)) next(State.SCANNING);
                else if (ticks > timeout.getInt()) reset();
            }
            case SCANNING -> {
                if (menu == null) { reset(); return; }
                int slot = findListing(menu);
                if (slot >= 0) {
                    click(mc, menu, slot);
                    next(State.WAIT_CONFIRM);
                } else {
                    mc.player.closeContainer();
                    reset();
                }
            }
            case WAIT_CONFIRM -> {
                if (menu != null && isConfirmScreen(menu)) {
                    int slot = findConfirm(menu);
                    if (slot >= 0) {
                        click(mc, menu, slot);
                        next(State.CONFIRMING);
                    }
                } else if (ticks > timeout.getInt()) reset();
            }
            case CONFIRMING -> {
                if (mc.screen == null || ticks > timeout.getInt()) reset();
            }
        }
    }

    private static void click(Minecraft mc, AbstractContainerMenu menu, int slot) {
        mc.gameMode.handleInventoryMouseClick(menu.containerId, slot, 0, ClickType.PICKUP, mc.player);
    }

    /** Số ô thuộc container (không tính túi đồ người chơi). */
    private static int containerSize(AbstractContainerMenu menu) {
        int n = 0;
        for (Slot s : menu.slots) {
            if (s.container instanceof Inventory) break;
            n++;
        }
        return n;
    }

    private static String idOf(ItemStack stack) {
        return BuiltInRegistries.ITEM.getKey(stack.getItem()).toString();
    }

    private boolean isWanted(ItemStack stack) {
        if (wanted.isEmpty() && !shulkerOnly.get()) return true;
        if (wanted.contains(idOf(stack))) return true;
        return shulkerOnly.get() && stack.is(ItemTags.SHULKER_BOXES);
    }

    private void openInput(boolean add) {
        Minecraft mc = Minecraft.getInstance();
        mc.setScreen(new ItemInputScreen(mc.screen,
                add ? "Thêm item cần mua" : "Xoá item khỏi danh sách",
                add ? this::tryAdd : this::tryRemove));
    }

    /** "elytra" / "Elytra" / "minecraft:elytra" -> "minecraft:elytra". */
    private static String normalize(String raw) {
        String name = raw.trim().toLowerCase(Locale.ROOT).replace(' ', '_');
        return name.contains(":") ? name : "minecraft:" + name;
    }

    private static boolean itemExists(String id) {
        return BuiltInRegistries.ITEM.keySet().stream().anyMatch(key -> key.toString().equals(id));
    }

    /** @return null nếu OK, hoặc thông báo lỗi để hiện trên màn hình nhập. */
    private String tryAdd(String raw) {
        if (raw.isBlank()) return "Chưa nhập tên item";
        String id = normalize(raw);
        if (!itemExists(id)) return "Không có item: " + id;
        say(wanted.add(id) ? "Đã thêm " + id : id + " đã có trong danh sách");
        return null;
    }

    private String tryRemove(String raw) {
        if (raw.isBlank()) return "Chưa nhập tên item";
        String id = normalize(raw);
        if (!wanted.contains(id)) return "Không có trong danh sách: " + id;
        wanted.remove(id);
        say("Đã xoá " + id);
        return null;
    }

    private void printList() {
        if (wanted.isEmpty()) {
            say("Danh sách trống" + (shulkerOnly.get() ? " (đang mua shulker)" : " (mua mọi món đủ rẻ)"));
        } else {
            say("Cần mua: " + String.join(", ", wanted.get()));
        }
    }

    private static void say(String text) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player != null) mc.player.displayClientMessage(Component.literal("[AH Sniper] " + text), false);
    }

    private int findListing(AbstractContainerMenu menu) {
        double limit = maxPriceK.get() * 1000.0;
        int size = containerSize(menu);
        for (int i = 0; i < size; i++) {
            ItemStack stack = menu.slots.get(i).getItem();
            if (stack.isEmpty()) continue;
            if (!isWanted(stack)) continue;
            double price = parsePrice(stack);
            if (price >= 0 && price <= limit) return i;
        }
        return -1;
    }

    /** Trả về giá đọc từ lore, hoặc -1 nếu không có. */
    private static double parsePrice(ItemStack stack) {
        ItemLore lore = stack.get(DataComponents.LORE);
        if (lore == null) return -1;
        for (Component line : lore.lines()) {
            Matcher m = PRICE_PATTERN.matcher(line.getString().replace(",", ""));
            if (!m.find()) continue;
            try {
                double value = Double.parseDouble(m.group(1));
                String suffix = m.group(2) == null ? "" : m.group(2).toLowerCase(Locale.ROOT);
                return switch (suffix) {
                    case "k" -> value * 1_000;
                    case "m" -> value * 1_000_000;
                    case "b" -> value * 1_000_000_000;
                    default -> value;
                };
            } catch (NumberFormatException ignored) {
            }
        }
        return -1;
    }

    private static boolean isGreen(ItemStack s) {
        return s.is(Items.LIME_STAINED_GLASS_PANE) || s.is(Items.GREEN_STAINED_GLASS_PANE)
                || s.is(Items.LIME_STAINED_GLASS) || s.is(Items.GREEN_STAINED_GLASS);
    }

    private static boolean isRed(ItemStack s) {
        return s.is(Items.RED_STAINED_GLASS_PANE) || s.is(Items.RED_STAINED_GLASS);
    }

    /** Màn hình xác nhận của server: có kính xanh (mua) và kính đỏ (hủy). */
    private static boolean isConfirmScreen(AbstractContainerMenu menu) {
        boolean green = false, red = false;
        int size = containerSize(menu);
        for (int i = 0; i < size; i++) {
            ItemStack s = menu.slots.get(i).getItem();
            if (isGreen(s)) green = true;
            else if (isRed(s)) red = true;
        }
        return green && red;
    }

    /** Chỉ bấm kính xanh (xác nhận), không bao giờ bấm kính đỏ (hủy). */
    private static int findConfirm(AbstractContainerMenu menu) {
        int size = containerSize(menu);
        for (int i = 0; i < size; i++) {
            if (isGreen(menu.slots.get(i).getItem())) return i;
        }
        return -1;
    }
}
