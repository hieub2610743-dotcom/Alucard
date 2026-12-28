# Hellsing Guns Mod v1.0.5 (Fabric 1.20.1 + GeckoLib 4)

Mod bổ sung 2 khẩu súng biểu tượng của Alucard vào Minecraft Fabric 1.20.1:
- **Hellsing ARMS .454 Casull Auto** (`hellsing_guns:hellsing_454_casull`) — Khẩu trắng bạc, 6 viên, +50% sát thương lên Undead.
- **Hellsing ARMS 13mm Auto Anti-Freak Combat Pistol "Jackal"** (`hellsing_guns:hellsing_13mm_jackal`) — Khẩu đen, 6 viên, xuyên 1 mục tiêu, +50% sát thương lên Undead.

## Điều khiển
- **Giữ chuột trái**: Bắn liên tục (khi cầm song súng ở tay chính + tay phụ sẽ tự động bắn luân phiên 2 tay).
- **Nhấn `R`**: Nạp đạn bằng nghi thức **xếp 2 khẩu thành hình thánh giá ngược** + hiện **ngôi sao 5 cánh ngược màu đỏ phát sáng** (không dùng animation thay băng đạn).
- **Tay nhân vật**: Model súng không chứa tay giả; game tự render tay thật theo skin người chơi (hỗ trợ cả Steve 4px & Alex Slim 3px).

## Hướng dẫn build file `.jar` trên GitHub
1. Tạo 1 repository mới trên GitHub và đẩy toàn bộ thư mục/tệp giải nén từ file ZIP này lên nhánh chính (`main`).
2. Vào tab **Actions** trên GitHub -> chọn workflow **Build Hellsing Guns Mod (Fabric 1.20.1)** -> chờ chạy xong (~2 phút).
3. Tải artifact **`hellsing-guns-fabric-1.20.1`** chứa file `hellsing_guns-1.0.5.jar`.
4. Chép file `.jar` vào thư mục `.minecraft/mods/` cùng với **Fabric API (1.20.1)** và **GeckoLib 4 (4.4.x cho Fabric 1.20.1)**.

## Thay đổi chính trong v5 (`1.0.5`)
- **Góc nhìn thứ 1**: Khóa bằng `Matrix4f` trực tiếp trong không gian camera — Jackal thẳng đứng chính giữa (77.4% thân nòng phía trên giao điểm), Casull nằm ngang cắt 50/50 phía trước (`z=-0.98` vs `-1.10`), khớp tia phối cảnh ở FOV 70°–90°. Ngôi sao ngũ giác đỏ đặt ở `z=-1.24`, cỡ `0.94`.
- **Góc nhìn thứ 3 (F5 & Multiplayer)**: Bắt ma trận thân qua `HeldItemFeatureRendererMixin` để khóa khít hai bàn tay thật vào báng súng (sai số <= 0.022 block), đồng bộ mượt bằng `HellsingGunItem.computeCrossBlend()`, vẽ ngôi sao đỏ hai mặt nằm giữa ngực và mặt sau Jackal, sửa lỗi lật `cx` khi cầm đơn Casull.
- **VFX & Build**: Xóa xoay kép của bone `root` trong `reload*` animation, thu gọn tia lửa/khói đầu nòng & bụi đỏ, dùng `getNormalizedRotation()` + normal matrix đơn vị, thêm dòng `Build v1.0.5` trong tooltip súng.
