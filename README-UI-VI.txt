POTASSIUM GLASS UI V3 - Minecraft 1.21.11
Package: com.potassium.client

TÍNH NĂNG
- Danh sách module có cuộn chuột, thanh cuộn.
- Click thẻ module để mở panel tuỳ chỉnh (có animation mở rộng).
- Setting: Bool (công tắc), Number (thanh trượt kéo được, số nguyên hoặc số thực),
  Enum (click trái = tiếp, click phải = lùi), Color (bảng màu), Keybind (phím tắt).
- Mỗi module có phím tắt riêng (bấm vào hàng "Keybind" rồi bấm phím; Backspace/Delete = xoá; chuột/Esc = huỷ).
- Setting có thể ẩn/hiện theo điều kiện: delay.showIf(() -> advanced.get()).
- Lưu tự động vào config/potassium.json (setting + phím tắt). KHÔNG lưu trạng thái bật/tắt module.
- Settings > Interface: đổi phím mở menu, màu nhấn, độ đục cửa sổ, bật/tắt animation.
- Nhóm loại trừ (setExclusiveGroup) để các module điều khiển người chơi không chạy cùng lúc.
- Animation theo thời gian thực (không phụ thuộc FPS).

TÍCH HỢP (vào project Fabric có sẵn)
1) Copy thư mục src/ vào project (merge, không ghi đè initializer cũ).
2) Trong ClientModInitializer.onInitializeClient() thêm đúng 1 dòng:
       PotassiumClient.init();
3) Xoá ModKeybinds.java / FullbrightModule.java của bản V2 nếu còn sót.
4) Cần Fabric API (client tick + lifecycle events). Phím mở menu mặc định: Right Shift.

THÊM MODULE (ví dụ chuyển Auto Spruce Farm)
    public class AutoSpruceFarmModule extends Module {
        public final NumberSetting radius = add(new NumberSetting("Radius", "Bán kính tìm khu đất", 4, 1, 7, 1));
        public final NumberSetting delay  = add(new NumberSetting("Delay", "Delay giữa hành động (tick)", 2, 0, 20, 1));
        public final BoolSetting hitbox   = add(new BoolSetting("Show hitbox", "Hiện khung khu trồng", true));
        public AutoSpruceFarmModule() {
            super("Auto Spruce Farm", "Tự trồng và chặt mega spruce 2x2", ModuleCategory.WORLD);
            setExclusiveGroup("player-actions");   // tắt các module điều khiển người chơi khác
        }
        @Override protected void onEnable()  { /* khởi tạo trạng thái */ }
        @Override protected void onDisable() { /* nhả phím, trả hotbar... */ }
        @Override protected void onTick(MinecraftClient mc) { /* logic cũ, dùng radius.getInt(), delay.getInt() */ }
    }
Rồi thêm register(new AutoSpruceFarmModule()); vào ModuleManager.registerDefaults().
Làm tương tự cho TridentUtil (đặt cùng nhóm "player-actions"). Thay các hằng số cứng
(bán kính, delay, thời gian nạp, màu hitbox) bằng setting để chỉnh trong menu.
Hitbox vẽ ở sự kiện render 3D của project bạn, đọc hitbox.get() và màu từ ColorSetting.

MAPPINGS - QUAN TRỌNG
Code dùng tên kiểu YARN (giống V2): MinecraftClient, DrawContext, Screen, Text,
TextRenderer, Window.getHandle(). Nếu project dùng MOJANG mappings, chỉ cần đổi trong
3 file: gui/GlassScreen.java, gui/GlassRenderer.java, PotassiumClient.java, module/Module(Manager).java:
  MinecraftClient   -> Minecraft            DrawContext   -> GuiGraphics
  client.currentScreen -> mc.screen         Screen        -> net.minecraft.client.gui.screens.Screen
  Text.literal      -> Component.literal    TextRenderer  -> Font (getWidth -> width, trimToWidth -> plainSubstrByWidth)
  context.drawText(tr, str, x, y, color, shadow) -> graphics.drawString(font, str, x, y, color, shadow)
  getWindow().getHandle() -> getWindow().handle()  (hoặc getWindow() tuỳ bản)
Tên hàm chính xác có thể khác nhẹ; trình biên dịch sẽ chỉ ra chỗ cần sửa.
Mọi thao tác chuột/phím dùng GLFW trực tiếp nên không phụ thuộc chữ ký mouseClicked/keyPressed
(đã đổi ở 1.21.9+). Chỉ còn mouseScrolled và removed/shouldCloseOnEsc là hàm của Screen.

TRẠNG THÁI KIỂM TRA
- Đã biên dịch được với các lớp giả (stub) và chạy thử logic các setting.
- CHƯA biên dịch với Minecraft/Fabric thật (môi trường tạo file không có mạng). Hãy build bằng
  GitHub Actions và gửi log lỗi nếu có.

HẠN CHẾ
- Chunk Finder đang là Meteor addon nên chưa nằm trong menu này (menu này có hệ module riêng).
  Muốn gộp cần cầu nối Meteor hoặc viết lại không dùng Meteor.
- Màu chọn từ bảng 8 màu, chưa có bộ chọn màu tự do. Chưa có ô tìm kiếm module.


MODULE MỚI (port từ Anubis, mục COMBAT)
- Auto Totem: tay phụ trống -> tự đặt totem từ túi đồ (Refill delay 1 = tức thì, 10 = chậm/giống người;
  "Use hotbar totems" cho phép lấy từ hotbar). Server từ chối thì tự thử lại tối đa 3 lần.
- Anchor Macro: giữ chuột phải với Respawn Anchor/Glowstone -> tự đặt, chắn block bảo vệ, nạp glowstone, nổ.
  Mode Single/Double, Delay, Safe anchor, If unguarded (Detonate/Cancel), Switch back, Protect loot.
  Không nổ ở Nether, không nổ nếu vụ nổ đủ giết bạn (trừ khi có totem), cần glowstone + totem/vũ khí trong hotbar.
- Khác bản Anubis: không có xoay camera ngầm (ServerRotation) và không đọc gói tin; click dùng hit result tính từ
  hình học. Module có thêm hook onPreTick (đầu tick) trong Module/ModuleManager/PotassiumClient,
  và 2 mixin accessor (AccessorKeyMapping, AccessorMinecraft) đã đăng ký trong easyplace.mixins.json.

- Crystal Macro: nhìn vào obsidian/bedrock rồi GIỮ chuột phải -> tự đặt crystal lên block và tự đập crystal vừa đặt,
  lặp liên tục tới khi hết crystal (không cần nhìn vào hitbox crystal). Hết crystal trong hotbar tự lấy từ túi đồ.
  Dùng xoay cam ngầm (ServerRotation): server nhận hướng nhìn vào mặt trên block, camera của bạn không đổi.
  Setting: Silent rotation (tắt = click theo hình học, không xoay), Break through blocks (đập xuyên block, vd. đứng dưới obsidian),
  Break delay, Place delay, Auto switch, Auto refill, Refill delay, Switch back.
  Xoay cam ngầm cần 3 mixin (MixinConnectionRotation, MixinLocalPlayerRotation, MixinKeyboardInputRotation)
  + AccessorClientInput, và PotassiumClient gọi ServerRotation.startTick() đầu mỗi tick.
