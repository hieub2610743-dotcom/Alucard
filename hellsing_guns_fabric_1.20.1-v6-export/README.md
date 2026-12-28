# Hellsing Guns Mod v1.0.6 (Fabric 1.20.1 + GeckoLib 4)

Mod bổ sung 2 khẩu súng biểu tượng của Alucard vào Minecraft Fabric 1.20.1:
- **Hellsing ARMS .454 Casull Auto** (`hellsing_guns:hellsing_454_casull`) — Khẩu trắng bạc, 6 viên, +50% sát thương lên Undead.
- **Hellsing ARMS 13mm Auto Anti-Freak Combat Pistol "Jackal"** (`hellsing_guns:hellsing_13mm_jackal`) — Khẩu đen, 6 viên, xuyên 1 mục tiêu, +50% sát thương lên Undead.

## Điều khiển
- **Giữ chuột trái**: Bắn liên tục (khi cầm song súng ở tay chính + tay phụ sẽ tự động bắn luân phiên 2 tay).
- **Nhấn `R`**: Nạp đạn bằng nghi thức **xếp 2 khẩu thành hình thánh giá ngược** + hiện **ngôi sao 5 cánh ngược màu đỏ phát sáng** (không dùng animation thay băng đạn).
- **Tay nhân vật**: Model súng không chứa tay giả; game tự render tay thật & ống tay áo Minecraft bám chặt vào báng súng.

## Thay đổi mới trong bản v6 (`v1.0.6`)
1. **Dựng thẳng đứng 0° khẩu Jackal khi nạp Chữ Thập Ngược (FP & TP)**:
   - Trong `HellsingGunRenderer.renderRecursively`, khi `crossBlend > 0`, tự động khử toàn bộ góc xoay/dịch chuyển dư thừa của mọi `GeoBone` (kể cả góc giật `root` còn lưu từ `shoot`/`dual_shoot`) về `0` và khôi phục lại trong `finally`.
   - Thêm đường gán ma trận trực tiếp chính xác trong `blendPoseStackTo` khi `blend >= 0.999f`.
   - Ghi rõ keyframe `[0, 0, 0]` (`scale [1, 1, 1]`) cho toàn bộ 9 bone (`root`, `gun_spin`, `frame`, `slide`, `barrel`, `hammer`, `trigger`, `magazine`, `shell_casing`) ở `reload`, `reload_left`, `reload_right` trong cả 2 file `.animation.json`.
2. **Căn chuẩn tâm ngôi sao đỏ góc nhìn thứ ba (F5 & Multiplayer)**:
   - Sửa `cx` trong `renderThirdPersonPentagram` từ `0.134f` → **`0.151f`** khớp đúng trục nòng Jackal (`+0.1513`) và giao điểm Casull (`y = -0.0212`).
3. **Loại bỏ hiệu ứng hạt che tầm mắt & hạt đỏ thừa**:
   - Bỏ `ParticleTypes.FLAME` (1 hạt) và `ParticleTypes.CRIT` (2 hạt) tại đầu nòng; chỉ giữ 1 làn khói mảnh `ParticleTypes.SMOKE` đẩy xa phía trước (`muzzle + look * 0.55`).
   - Tắt hoàn toàn `RED_RITUAL_DUST` bay rời rạc xung quanh ngôi sao PNG khi reload.
4. **Nâng cấp trọn bộ 9 hiệu ứng âm thanh `sound_src/*.wav` (v6)**:
   - Tất cả 9 file mono 44.1 kHz 16-bit PCM đã thay mới từ bộ `sfx_v6/`; huỷ `NBT_SHELL_TICKS` khi bắt đầu reload để tiếng vỏ đạn không đè lên tiếng khoá Chữ Thập.
   - GitHub Actions CI (`.github/workflows/build.yml`) tự động nén bằng `ffmpeg` sang Ogg Vorbis mono 44.1 kHz.
5. **Cập nhật phiên bản**: `mod_version=1.0.6` (`gradle.properties`) và tooltip `Build v1.0.6`.
