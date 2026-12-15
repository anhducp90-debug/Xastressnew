# Dùng AI tạo bộ 3D cho WIMM LIFE

Mục tiêu: thay các file trong `app/src/main/assets/wimm_life/assets/` bằng mô hình đẹp hơn **mà không phải sửa code**
(giữ nguyên tên file, đường dẫn, ID trong `data/*.json`). Xem thêm `WIMM_LIFE_ASSET_REPORT.md`.

## Quy trình gợi ý (4 bước)

### 1. Vẽ concept 2D đồng bộ phong cách
Công cụ: ChatGPT (tạo ảnh), Midjourney, Ideogram, Leonardo… Tạo **một** nhân vật mẫu trước (Wimmi), chốt phong cách,
rồi dùng chính ảnh đó làm tham chiếu (image reference / style reference) cho 11 nhân vật còn lại để giữ đồng bộ.

Prompt mẫu (tiếng Anh cho kết quả ổn định hơn):
```
Cute chibi baby fox mascot named Wimmi, cozy premium 3D style, soft clay-like materials,
deep emerald green fur (#16845D) with soft ivory belly (#F4EBDD), champagne gold scarf (#D9A84E),
big friendly eyes, rounded shapes, standing on four legs, full body,
character turnaround sheet: front view, side view, back view, plain light background,
no text, no shadows on background, consistent proportions
```
Cho từng giai đoạn tiến hoá, giữ nhân vật và đổi mô tả: `baby` (nhỏ, đầu to), `young`, `explorer` (thêm khăn/ba lô nhỏ),
`adventurer`, `master` (dáng tự tin), `legend` (ánh vàng nhẹ, vương miện nhỏ). Nên làm khác nhau rõ về hình dáng,
vì gói hiện tại chỉ khác kích thước.

Phong cách theo tài liệu sản phẩm: Cozy Premium 3D, emerald / ivory / champagne gold, tránh neon, tránh trông như game trẻ em.

### 2. Chuyển ảnh thành mô hình 3D (image-to-3D)
- Dịch vụ có giao diện web: Meshy, Tripo, Rodin (Hyper3D), CSM… — tải ảnh mặt trước (hoặc cả bộ front/side/back) lên, xuất **GLB**.
- Mã nguồn mở, chạy trên máy có GPU: Hunyuan3D‑2 (Tencent), TRELLIS (Microsoft), Stable Fast 3D (Stability AI).
- Vật phẩm (mũ, kính, khăn, cánh, sofa…) tạo **riêng từng món**, mỗi món một file GLB.

> Kiểm tra giấy phép thương mại của từng dịch vụ và gói đăng ký trước khi đưa vào app (một số gói miễn phí giới hạn quyền dùng thương mại).

### 3. Làm sạch trong Blender (miễn phí) — bắt buộc
Mô hình AI thường quá nặng và dùng texture ảnh, trong khi bộ dựng 3D hiện tại của WIMM chỉ đọc **màu theo đỉnh** hoặc **màu material**.
1. `File › Import › glTF 2.0`.
2. Đặt nhân vật đứng trên mặt đất: gốc toạ độ ở giữa hai chân (y = 0), mặt hướng **+Z** (trong Blender là −Y vì Blender dùng Z‑up; exporter glTF tự chuyển sang Y‑up).
3. Chiều cao theo giai đoạn (giống gói hiện tại): baby 1,64 · young 1,85 · explorer 2,02 · adventurer 2,10 · master 2,20 · legend 2,31 (đơn vị m). `Ctrl+A › All Transforms` để áp dụng.
4. Giảm lưới: modifier **Decimate** xuống khoảng **3.000–5.000 tam giác** mỗi nhân vật (gói hiện tại ~1.200), vật phẩm 300–1.500.
5. Chuyển texture thành màu theo đỉnh: tạo `Color Attribute`, dùng **Cycles › Bake › Diffuse (chỉ Color)**, Target = *Active Color Attribute*. Hoặc tô các mảng màu phẳng bằng material với *Base Color*.
6. Đặt tên mesh: `body`, `head`, `eye`, `scarf_collar` (để app biết chỗ đội mũ, đeo kính, quàng khăn, đeo ba lô).
7. Vật phẩm: mũ/nơ/vương miện có **đáy ở y = 0**; khăn, ba lô, cánh có **tâm ở gốc toạ độ**; nội thất có đáy ở y = 0.
8. `File › Export › glTF 2.0 (.glb)`: bật *Apply Modifiers*, *Vertex Colors / Color Attributes*; tắt Cameras/Lights.

### 4. Đưa vào app và kiểm tra
1. Ghi đè đúng file, ví dụ `assets/characters/wimmi/models/wimmi_baby.glb`, `assets/shared/items/hat_scholar.glb`.
2. Ảnh chân dung: PNG nền trong suốt 1024×1024 (`portraits/`), icon 512×512 (`icons/`).
3. Với vật phẩm đã có mô hình thật: trong `data/items.json` đổi `"asset_status": "export_required"` thành `"ready"` → app dùng file thật thay cho hình tạm.
4. Kiểm tra file: Khronos glTF Validator (https://github.khronos.org/glTF-Validator/) — không lỗi.
5. Chạy `./gradlew testDebugUnitTest`: `AssetPackTest` kiểm tra đường dẫn, đọc được mọi GLB, đủ 4 chân / 2 mắt, mô hình lớn dần theo giai đoạn.

## Giới hạn hiện tại của app
- Bộ dựng 3D là bộ dựng phần mềm nhẹ (không cần OpenGL), **chưa hỗ trợ texture ảnh, khung xương và animation clip**.
  Chuyển động hiện là chuyển động toàn thân theo `data/animations.json`.
- Nếu muốn dùng mô hình có texture PBR, khung xương và animation (ví dụ từ Meshy auto‑rig), bước tiếp theo là chuyển
  bộ dựng sang **Filament / SceneView** (thư viện 3D của Google cho Android). Khi đó giữ nguyên tên clip
  (`idle`, `jump`, `cheer`, `wave`, `sleep`, `level_up`…) như trong `animations.json`.
