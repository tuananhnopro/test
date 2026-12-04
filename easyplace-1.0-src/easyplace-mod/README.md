# EasyPlace (tách từ Anubis 1.0)

Mod Fabric 1.21.11 (client). Tự đặt các block còn thiếu của schematic Litematica đang hoạt động, chờ máy chủ xác nhận (ACK) rồi mới đặt tiếp.

**Đã bỏ:** Baritone (tự đi tới), mọi thông báo chat, SchematicBuilder và các module khác của Anubis, GUI ImGui.

## Cách dùng
- Cần cài **Litematica** và **MaLiLib** (bản 0.26.14 / 0.27.19 cho 1.21.11) cùng Fabric API.
- Nhấn **R** (đổi trong Controls → EasyPlace) để bật/tắt. Mod không in gì ra chat.
- Cấu hình ở `config/easyplace.json`, được nạp lại mỗi lần bật bằng phím:
  `allBlocks`, `rotationSpoof`, `maxYawChange`, `inventorySource` ("Hotbar Only" | "Server Range"), `schematicOnly`, `tickDelay`, `fovFilter`, `fovDegrees`, `schematicAura`, `auraRange`, `hopperForceFacing`, `debug`.

## Build
```
./gradlew build
```
File jar nằm ở `build/libs/`. Cần Java 21 và có mạng để tải Minecraft/Fabric/Litematica.

Giấy phép: GPL-3.0 (kế thừa từ Anubis, xem LICENSE).
