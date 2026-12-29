## v1.0.17 — Đồng Bộ Reverse Cross 0.0°, Mượt F5/MP, Dừng Thoại 3D & Blockbench 9.0s
- **Khớp tuyệt đối tư thế Reverse Cross Pha 5 (`0.000°` lệch trên cả 12 cấu hình tay)** (`HellsingAnimationUtil` + `HellsingGunRenderer`):
  - Chỉnh `CASULL_INSPECT_KFS` Pha 5 sang `yaw = +90.0°` và tâm cân bằng thực `(+0.0002, -0.2439, -0.9800)`, khớp `0.000° / 0.0000m` với `buildFirstPersonCrossMatrix`.
  - Chỉnh tâm cân bằng `JACKAL_INSPECT_KFS` Pha 5 về `(-0.1110, +0.1208, -1.1000)` (`0.000° / 0.0000m`).
  - Giới hạn phép lật dấu `pitchDeg` khi `mirrorX = true` đến hết Pha 4 (`t <= 0.6111f`), sau đó ánh xạ `720.0f + rawPitch` (liên tục C2 tại `-360°`) để **Jackal đảo tay phải** vẫn dựng nòng **lên trên (`+90°`)** thay vì chúc xuống đất.
  - Bổ sung `useJackalCrossPose` cho cả góc nhìn thứ 1, góc nhìn thứ 3 và tay thật để cầm **2× Jackal** hoặc **2× Casull** vẫn xếp đúng chữ thập ngược trong Pha 5.
  - Căn lại keyframe dừng/bắt/click trùng khớp chính xác tick Foley server: `2.20s` (`0.2444f`), `3.70s` (`0.4111f`), `5.25s` (`0.5833f`), `8.70s` (`0.9667f`).
- **Xóa sạch pop & giật ngược góc nhìn thứ 3 (F5 / MP)** (`HellsingGunRenderer`):
  - Giữ `applyThirdPersonInspectTransform` pha dần theo `inspectBlend * (1.0f - inspectCrossBlend)` khi chuyển vào/ra Reverse Cross, dùng `tpCtx.arm == Arm.RIGHT` chính xác, và bọc `yawTilt` Pha 4 bằng envelope `smootherstep`.
- **Dừng thoại Alucard 3D cho người chơi gần & reset animation an toàn** (`HellsingNetworking` + `HellsingGunsClient` + `HellsingGunItem`):
  - Thêm gói `S2C_INSPECT_SOUND_WORLD` phát âm thanh 3D có kiểm soát theo `sourceId` (không nhân đôi hệ số âm lượng `PLAYERS`) để khi chủ súng hủy sớm/bắn/nạp/đổi súng, người chơi xung quanh cũng ngừng nghe ngay.
  - Bổ sung `triggerAnim(..., "reset")` và kiểm tra phantom dual inspect (`phantomOff` / `phantomMain`) trong `inventoryTick`.
- **Đồng bộ smoothing 60/144/240 FPS cho toàn bộ VFX Inspect** (`HellsingVfxRenderer` + `HellsingEyeGlowFeatureRenderer` + `BipedEntityModelMixin`):
  - Ground pentagram, HUD vignette/nháy mắt đỏ, mắt đỏ 3rd-person và nhịp cúi/ngẩng đầu đều đọc `getSmooth*InspectProgress` thay vì tiến trình tick 20 Hz.
- **Đồng bộ Blockbench & nhãn build**:
  - Cập nhật `animation.*.inspect` trong cả `blockbench/hellsing_454_casull.bbmodel` và `blockbench/hellsing_13mm_jackal.bbmodel` từ `10.0s` (Mirage cũ) xuống **`9.0s`** khớp hoàn toàn với `.animation.json`.
  - Cập nhật `mod_version=1.0.17` (`gradle.properties`), tooltip `Build v1.0.17` và đồng bộ lại các nhãn phiên bản cũ trong `README.md`.

---

## v1.0.16 — Alucard – The Crimson Ritual (9.0s Inspect)
- Replaced the 10s Mirage Akimbo inspect with the 9.0s **Alucard – The Crimson Ritual** inspect choreography (180 ticks), supporting both dual-wield and single-wield across first-person and third-person.
- **6 Phases:**
  1. `0.0–1.0s` The Entrance (simultaneous lift, subtle 3rd-person head bow, 0 particles, draw cue)
  2. `1.0–2.5s` Casull Inspection (180° turn front-center, subtle barrel wipe, white-silver highlight + glint, click at 2.20s)
  3. `2.5–4.0s` Jackal Inspection (face-height 360° wrist spin, brief crimson flash + sparks, click at 3.70s)
  4. `4.0–5.5s` Dual Gun Spin (Casull spins **clockwise**, Jackal spins **counter-clockwise**, short-lived crimson arc trails, spin rings & catch click)
  5. `5.5–7.5s` Reverse Cross (exact Inverted Cross lock ~0.84s hold, black smoke + crimson aura, **3-block-radius ground Inverted Pentagram**, deep lock & pulse)
  6. `7.5–9.0s` The Immortal (particles stop at 7.70s, smooth idle return, proud head lift, brief red vampire eye flash in both 1st- and 3rd-person, final metallic click at 8.70s)
- Added `HellsingVfxRenderer` (ground pentagram via `WorldRenderEvents.AFTER_TRANSLUCENT`, HUD flash via `HudRenderCallback`, client particles) and `HellsingEyeGlowFeatureRenderer` (3rd-person glowing eyes texture `hellsing_eyes_red.png`).

---

# Hellsing Guns Mod v1.0.17 — Alucard: The Crimson Ritual (Fabric 1.20.1 + GeckoLib 4)

Mod bổ sung 2 khẩu súng biểu tượng của Alucard vào Minecraft **Fabric 1.20.1**:
- **Hellsing ARMS .454 Casull Auto** (`hellsing_guns:hellsing_454_casull`) — Khẩu trắng bạc, 6 viên, sát thương cơ bản `12.0`, **+50% sát thương lên Undead**.
- **Hellsing ARMS 13mm Auto Anti-Freak Combat Pistol "Jackal"** (`hellsing_guns:hellsing_13mm_jackal`) — Khẩu đen, 6 viên, sát thương cơ bản `16.0`, **xuyên 1 mục tiêu**, **+50% sát thương lên Undead**.

## Lịch sử bản `v15` (`v1.0.15` — cũ)
- **Chặn triệt để súng & tay lấp ló ở mọi FOV (`70°–110°`) sau nhịp xòe hai tay trống (`HellsingAnimationUtil` + `HellsingGunRenderer`)**:
  - Hạ keyframe kết thúc cull `0.940` từ `(±0.780, -0.720, -0.940)` xuống `(±0.920, -1.920, -0.780)` hạ keyframe `0.842` xuống `cy = -1.320` và `0.890` xuống `(cy = -1.960, cz = -0.780)` → toàn bộ **8 góc bounding box** của cả **Jackal** lẫn **Casull** khuất hoàn toàn dưới mép màn hình tới cả **FOV `110°`** (`max_pz <= -0.223`, `MAX NDC_Y <= -1.03`; bản `v14` bị bật lộ ở `NDC_Y = -0.67` ngay trên `FOV 70°`).
  - Hạ điểm ẩn tay `hidePos` từ `(±0.58, -0.74, -0.54)` xuống `(±0.58, -0.88, -0.54)` (`NDC_Y = -1.14` tại `FOV 110°`, giữ nguyên độ liên tục `C0` qua `0.578`, `0.842`, `0.890`, `0.940`).
- **Làm mượt Inspect góc nhìn thứ ba (F5 / Multiplayer) (`HellsingGunRenderer`)**:
  - Giới hạn `hideGunForBeat` chỉ bật cho góc nhìn thứ nhất (`fpRight || fpLeft`), tránh làm súng biến mất đột ngột ở F5/Multiplayer trong cửa sổ `0.842–0.940`.
  - Bọc `smootherstep` cho `yawTilt`/`pitchSpin` trong `applyThirdPersonInspectTransform` tại các biên `0.35–0.38`, `0.49–0.52` (tay phụ) và `0.78–0.81` (tay chính) để xóa sạch 3 điểm nhảy góc cứng.
- Đồng bộ nhãn phiên bản lên **`1.0.15`** (`gradle.properties`, tooltip `Build v1.0.15`), cập nhật Javadoc trong `HellsingGunRenderer.java` và `HellsingAnimationUtil.java`, sửa dòng phiên bản lệch cũ trong mục `v11` của `README.md`.

## Có từ bản `v14` (`v1.0.14`)
- **Vá triệt để 6 điểm giật cổ tay 1-frame trong `renderRealPlayerArmInspect` (`HellsingAnimationUtil` + `HellsingGunRenderer`)**:
  - Chuyển toàn bộ nhánh `if/else` cứng ở `0.065`, `0.340`, `0.525`, `0.635`, `0.830` và `0.955` sang nội suy liên tục **C0/C1** theo `armAttach` và `smootherstep` (nội suy đồng bộ cả `wrist`, `elbow` và `zHint`).
  - Đưa `armAttach` của cả **Hero** và **Support** về **`0.00`** trong cửa sổ `0.558–0.598` kèm tọa độ tay mở đối xứng độc lập vai → độ nhảy đổi tay tại `INSPECT_SWAP_POINT` (`0.578`) giảm từ `0.238 m` xuống **`0.000 m`**.
  - Nới khe hở lòng bàn tay ở pha xoay phẳng (`0.075–0.215`) xuống `palmY = min(-0.265, cy - 0.145)` để súng lơ lửng thoáng trên bàn tay, không cấn góc tay cầm.
  - Khóa tham chiếu `tGun` khi rút súng (`0.795–0.842`) để cổ tay thu gọn thẳng xuống góc dưới thay vì văng theo súng tới `X = ±1.18`, rồi nối thẳng vào nhịp xòe tay trống Mirage (`0.842–0.940`, đẩy `hidePos` tới `(±0.58, -0.74, -0.54)` khuất hẳn `NDC_Y < -1.15` ngay cả ở `FOV 100°`).
  - **Cầm đơn (Single-Wield):** tay đối diện trồi êm từ ngoài mép dưới (`0.495–0.558`) để đón súng, còn tay cũ hạ êm về `hidePos` (`0.598–0.640`) thay vì bật/tắt đột ngột hoặc bám súng vô hình.
- Nâng nhãn phiên bản lên `1.0.14` (`gradle.properties`, tooltip `Build v1.0.14`).

## Có từ bản `v13` (`v1.0.13`)
- **Làm lại toàn bộ quỹ đạo Inspect 60/144/240 FPS (`HellsingAnimationUtil` + `HellsingGunRenderer`)** khớp sát video mẫu *Mirage Akimbo P2020s*:
  - Xuất phát & kết thúc ở đúng tọa độ idle thực tế của `HeldItemRenderer` (`Jackal`: `(-0.485, -0.257, -1.161)`, `Casull`: `(+0.485, -0.251, -1.116)`), vào động tác ngay từ khung đầu (không trễ `1s`).
  - **Xoay phẳng 360° trên lòng bàn tay mở (`0.075–0.215`)** nghiêng đều hướng camera (`camTiltX = 14°–15°`) thay vì méo theo góc yaw.
  - **Tung dọc lộn vòng (`0.215–0.345`)** giữ `yaw = 450°`, `roll = 0°` (chỉ lộ cạnh bên sắc nét, bỏ hẳn góc quay mặt sau khóa trượt và pha chúc sát mép trên).
  - **Nhún đôi đối xứng & Press-check (`0.385–0.515`)**: cả **Jackal** lẫn **Casull** cùng trồi lên nghiêng vào nhau, khớp lại lưới `60 Hz` `slide`/`barrel`/`hammer` (`4.05s–4.85s`) trong `.animation.json` và `.bbmodel`.
  - **Ném chéo thị giác sang tay phải đón (`0.515–0.805`)**: Jackal bay parabol từ trái sang phải để tay phải khoe chéo `22°–26°` (thoáng tâm ngắm), Casull lướt thấp phía dưới sang góc dưới trái (giữ nguyên slot/NBT, tự đảo gương nếu cầm ngược tay).
  - **Ẩn sạch súng (`0.842–0.936`) + Xòe hai tay trống Mirage**: đẩy vượt biên `FOV 100°` và ngắt render súng trong nhịp trống; dựng lại **cả hai cánh tay thật bằng trục `lookAlong` từ khuỷu ngoài góc dưới tới cổ tay** thay cho góc Euler dựng đứng của `v12`.
  - **Thu súng nảy lò xo (`0.936–1.000`)** về đúng tư thế nghỉ.
- Giữ nguyên phím **`G`**, thoại `sound_src/inspect_alucard.aac` (`9.985s`), CI `.github/workflows/build.yml` và toàn bộ bản vá song súng tay trái từ `v10`–`v12`.

## Có từ bản `v12` (`v1.0.12`)
- Đổi phím mặc định **Inspect súng + thoại Alucard** từ **`V`** sang **`G`** (`GLFW.GLFW_KEY_G`), cập nhật tooltip, thông báo hủy & phụ đề.

## Có từ bản `v11` (`v1.0.11`)
1. **Hoạt ảnh Inspect 60/144/240 FPS (`HellsingAnimationUtil` + `HellsingGunRenderer` + `BipedEntityModelMixin`)** lấy cảm hứng từ *Mirage Akimbo P2020s Inspect*:
   - Nhấn **`G`** (hỗ trợ cả **song súng** lẫn **cầm đơn**; nhấn `G` lần nữa, bắn, bấm `R` nạp đạn hoặc đổi slot đều hủy tức thì).
   - Nhịp `10.0s` (`200` tick, đồng bộ real-time `System.nanoTime()` mượt ở 60/144/240 FPS, `0` cấp phát rác trong hot path):
     - `0.0s–2.5s`: nhấc súng lấy đà, đặt ngang xoay trọn `360°` trên lòng bàn tay thật mở bên dưới.
     - `2.5s–5.5s`: tung dọc lộn vòng `360°`, bắt lại và press-check khóa trượt (`slide`/`barrel`/`hammer` nướng lưới `60 Hz` trong `.animation.json` và `.bbmodel`).
     - `5.5s–8.1s`: ném bay chéo ra giữa màn hình khoe trọn mặt bên thân súng **Jackal** (chỉ dịch chuyển thị giác, giữ nguyên slot/NBT).
     - `8.1s–10.0s`: thu súng khuất xuống mép dưới, xòe hai tay trống kiểu Mirage rồi trả về đúng tư thế idle.
   - Đồng bộ góc nhìn thứ ba (**F5 / Multiplayer**).
2. **Sound effect thoại Alucard (`sound_src/inspect_alucard.aac`)**:
   - Cắt sạch câu thoại *"39 centimeters long, weighing 16 kilograms, with 13 millimeter armor-piercing rounds... The Jackal! This weapon is perfect, Walter!"* (gốc `9.985s`, `430` khung ADTS AAC-LC stereo `44.1 kHz`, CI cắt `-t 8.98` khớp `9.0s`).
   - CI (`.github/workflows/build.yml`) tự giải mã `.aac`, thêm fade-in `0.02s`, fade-out `0.18s`, `loudnorm=I=-16:TP=-1.5:LRA=11` và mã hóa mono Ogg Vorbis `44.1 kHz`.
   - Bật `"stream": true` trong `sounds.json`, phát cục bộ có thể ngắt ngay qua gói `S2C_INSPECT_SOUND` (tôn trọng thanh âm lượng Master & Players), đồng thời phát 3D cho người chơi xung quanh.
3. **Giữ nguyên 100% bản vá mất animation song súng tay trái từ `v10`** (`hellsing_shoot_controller` `transitionLength = 0` + cờ `HellsingShootAlt` + clip A/B).
4. **Phím & phụ đề**: bổ sung phím mặc định `G` & phụ đề song ngữ `en_us.json` / `vi_vn.json` (phiên bản hiện hành: `mod_version=1.0.17`, tooltip `Build v1.0.17`).

## Điều khiển & Cơ chế
- **Giữ chuột trái**: Bắn liên tục (khi cầm **song súng** tự động bắn luân phiên 2 tay).
- **Nhấn `R`**: Nạp đạn **Thánh giá ngược (Inverted Cross)** kèm **ngôi sao 5 cánh ngược màu đỏ phát sáng** (góc nhìn thứ nhất & thứ ba F5 / Multiplayer), sử dụng trực tiếp tay nhân vật Minecraft thật (cả skin slim và classic).
- **Nhấn `G`**: Inspect súng kiểu *Mirage Akimbo* (60 FPS) kèm đoạn thoại *Jackal* của Alucard (nhấn `G` lần nữa, bắn, bấm `R` hoặc đổi slot để hủy).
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
   - Xuất artifact **`hellsing-guns-fabric-1.20.1`** chứa file `hellsing_guns-1.0.17.jar`.

### Cách 2: Build trên máy cá nhân (JDK 17 + Gradle 8.6 + ffmpeg)
1. Chuyển 9 file `sound_src/*.wav` sang `src/main/resources/assets/hellsing_guns/sounds/*.ogg`:
   ```bash
   mkdir -p src/main/resources/assets/hellsing_guns/sounds
   for f in sound_src/*.wav; do
     ffmpeg -y -i "$f" -ac 1 -ar 44100 -c:a libvorbis -q:a 5 "src/main/resources/assets/hellsing_guns/sounds/$(basename "${f%.wav}").ogg"
   done
   ```
2. Chạy `gradle build --no-daemon` → lấy file `build/libs/hellsing_guns-1.0.17.jar`.
3. Cài vào thư mục `mods/` cùng với **Fabric Loader ≥ 0.15.0**, **Fabric API (`0.92.2+1.20.1`)**, và **GeckoLib 4 (`4.4.9`)** cho Minecraft **1.20.1**.
