# Hellsing Guns Mod v1.0.9 — Bản hoàn thiện (Fabric 1.20.1 + GeckoLib 4)

Mod bổ sung 2 khẩu súng biểu tượng của Alucard vào Minecraft **Fabric 1.20.1**:
- **Hellsing ARMS .454 Casull Auto** (`hellsing_guns:hellsing_454_casull`) — Khẩu trắng bạc, 6 viên, sát thương cơ bản `12.0`, **+50% sát thương lên Undead**.
- **Hellsing ARMS 13mm Auto Anti-Freak Combat Pistol "Jackal"** (`hellsing_guns:hellsing_13mm_jackal`) — Khẩu đen, 6 viên, sát thương cơ bản `16.0`, **xuyên 1 mục tiêu**, **+50% sát thương lên Undead**.

## Điều khiển & Cơ chế
- **Giữ chuột trái**: Bắn liên tục (khi cầm **song súng** tự động bắn luân phiên 2 tay).
- **Nhấn `R`**: Nạp đạn **Thánh giá ngược (Inverted Cross)** kèm **ngôi sao 5 cánh ngược màu đỏ phát sáng** (góc nhìn thứ nhất & thứ ba F5 / Multiplayer), sử dụng trực tiếp tay nhân vật Minecraft thật (cả skin slim và classic).
- **Chặn đào block / dùng vật phẩm mặc định** khi cầm súng trên tay.

## Công thức chế tạo (Crafting)
- **.454 Casull**: Hàng 1 `3× Iron Ingot` | Hàng 2 `Gold Ingot + Redstone + Quartz` | Hàng 3 `Dark Oak Planks` (ô phải).
- **13mm Jackal**: Hàng 1 `3× Iron Block` | Hàng 2 `Diamond + Redstone Block + Netherite Scrap` | Hàng 3 `Blackstone` (ô phải).

## Tối ưu & Hoàn thiện trong bản `v9` (`v1.0.9`)
1. **Khắc phục triệt để cache cùng frame khi đổi súng (`HellsingAnimationUtil.java`)**: theo dõi thêm `lastItem` và kiểm tra độ lệch `|raw - state.progress| <= 0.15f` trong cả nhánh cache lẫn nhánh tạm dừng (`isPaused()`), tránh trả nhầm tiến trình của khẩu súng trước khi đổi nhanh giữa 2 khẩu cùng nạp đạn trong 1 frame.
2. **Hủy nạp song súng ma (`HellsingGunItem.java`)**: nếu đang nạp đạn song súng (80 ticks) mà người chơi cất/vứt 1 khẩu, trạng thái nạp của khẩu còn lại tự động hủy sạch ngay lập tức.
3. **Dọn mã thừa (`HellsingGunItem.java`)**: loại bỏ hàm cũ không dùng `computeCrossBlend(float)` và field/đăng ký controller chưa gọi `animReset` (giữ nguyên clip `reset` trong `.animation.json`/`.bbmodel` cho Blockbench).
4. **Chuẩn hóa xử lý va chạm đạn phía server (`HellsingBulletEntity.java`)**: giới hạn `onEntityHit` chạy hoàn toàn phía server để tránh biến đổi `timeUntilRegen`/`hitEntityIds` sai lệch trên client khi bắn tốc độ cao.
5. **Bổ sung đầy đủ 9 phụ đề âm thanh (`en_us.json` & `vi_vn.json`)**: toàn bộ khóa `subtitles.hellsing_guns.*` khớp với `sounds.json` khi bật Subtitles trong Minecraft.
6. **Cập nhật phiên bản**: `mod_version=1.0.9`, tooltip `Build v1.0.9`.

## Tối ưu mượt 60 FPS kế thừa từ `v8`
- **Đồng bộ camera & render trong cùng 1 frame (`GameRendererMixin`)**: đóng dấu `beginFrame(now)` và cập nhật độ giật camera `updateSmoothRecoil(now)` ngay tại `GameRenderer.renderWorld` HEAD (trước `camera.update()`).
- **Soft deadband bám pha 20 Hz liên tục**: loại bỏ giật vi mô do nhảy hệ số bám pha.
- **4 hoạt ảnh bắn (`shoot` / `dual_shoot`) resample chuẩn lưới 60 Hz (`1/60s`) bằng `PchipInterpolator`** và đồng bộ 2 file `blockbench/*.bbmodel` (`snapping: 60`):
  - `casull.shoot`: `0.45s` (`28` kfs) | `casull.dual_shoot`: `0.40s` (`25` kfs)
  - `jackal.shoot`: `0.50s` (`31` kfs) | `jackal.dual_shoot`: `0.45s` (`28` kfs)
- **GeckoLib `transitionLength = 1` tick** (cross-fade 50 ms mượt nhưng cú giật vẫn sắc nét).
- **0 cấp phát bộ nhớ `new` trong hot path** của `HellsingGunRenderer` (dùng `ThreadLocal<Scratch>` và `ThirdPersonCtx` tái sử dụng).
- **9 hiệu ứng âm thanh Hellsing** (`sound_src/*.wav`, mono 44.1 kHz, 16-bit).

## Cách build thành file `.jar`
### Cách 1: Tự động bằng GitHub Actions (khuyên dùng)
1. Giải nén nội dung file zip này và đẩy (push) lên repository GitHub (chứa sẵn `.github/workflows/build.yml`).
2. Vào tab **Actions** → workflow **Build Hellsing Guns Mod (Fabric 1.20.1)** tự động:
   - Cài `ffmpeg` và chuyển đổi `sound_src/*.wav` → `src/main/resources/assets/hellsing_guns/sounds/*.ogg` (Ogg Vorbis mono 44.1 kHz).
   - Cài **JDK 17 (Temurin)** & **Gradle 8.6** rồi chạy `gradle build --no-daemon`.
   - Xuất artifact **`hellsing-guns-fabric-1.20.1`** chứa file `hellsing_guns-1.0.9.jar`.

### Cách 2: Build trên máy cá nhân (JDK 17 + Gradle 8.6 + ffmpeg)
1. Chuyển 9 file `sound_src/*.wav` sang `src/main/resources/assets/hellsing_guns/sounds/*.ogg`:
   ```bash
   mkdir -p src/main/resources/assets/hellsing_guns/sounds
   for f in sound_src/*.wav; do
     ffmpeg -y -i "$f" -ac 1 -ar 44100 -c:a libvorbis -q:a 5 "src/main/resources/assets/hellsing_guns/sounds/$(basename "${f%.wav}").ogg"
   done
   ```
2. Chạy `gradle build --no-daemon` → lấy file `build/libs/hellsing_guns-1.0.9.jar`.
3. Cài vào thư mục `mods/` cùng với **Fabric Loader ≥ 0.15.0**, **Fabric API (`0.92.2+1.20.1`)**, và **GeckoLib 4 (`4.4.9`)** cho Minecraft **1.20.1**.
