# WIMM LIFE 2D — thú cưng vẽ bằng code (thay cho asset 3D)

## Vì sao đổi
Gói 3D cần **12 nhân vật × 6 giai đoạn = 72 mô hình** (.glb, có khung xương, blendshape biểu cảm, 12 clip chuyển động) + 15 vật phẩm khớp đúng vị trí trên từng mô hình. Tạo bằng AI hay thuê ngoài đều khó giữ đồng bộ phong cách, tỉ lệ và điểm gắn đồ.

Bản 2D (`app/src/main/java/com/chitieu/app/life/Pet2D.kt`) vẽ mọi thứ bằng vector trong Compose:

| | 3D (cũ) | 2D vẽ bằng code (mới) |
|---|---|---|
| File cần tạo | 72 mô hình + 15 vật phẩm + 39 ảnh | **0** |
| Dung lượng | ~5,4 MB | ~40 KB mã |
| Thêm 1 loài | 6 mô hình + rig + kiểm tra đồ đeo | ~20 dòng (tai, đuôi, hoa văn) |
| Đồ đeo vừa mọi loài | phải chỉnh từng mô hình | tự động (gắn theo đầu/cổ/lưng) |
| Biểu cảm / chuyển động | blendshape + clip | toán học (10 biểu cảm, 12 clip) |
| Hiệu năng | dựng hình 3D mỗi khung | vài chục hình vector |

## Cách hoạt động
- **Bộ khung chung**: thân, đầu, tay, chân, đuôi. Gốc toạ độ ở mặt đất, đơn vị ~ 1/100 khung.
- **Theo loài** (`species` trong `characters.json`): tai (nhọn/dài/cụp/tròn/chỏm), đuôi (xù/mảnh/bông/sọc…), mặt (mặt nạ cáo, quầng mắt gấu trúc, mỏ, gạc, sừng, gai).
- **Màu**: lấy `palette.primary / secondary / accent` của từng nhân vật trong catalog.
- **6 giai đoạn**: đổi tỉ lệ đầu/thân + `scale` của catalog (Baby nhỏ → Legend lớn); Master có huy hiệu, Legend có hào quang và sao.
- **10 biểu cảm**: happy, excited, proud, curious, surprised, thinking, encouraging, relaxed, sleepy, affectionate.
- **12 clip** (giữ ID của `animations.json`): idle, walk, run, jump, cheer, wave, play, rest, sleep, level_up, sad_soft, celebrate.
- **Vật phẩm**: mũ, kính, vương miện, nơ (đầu); khăn (cổ); ba lô (lưng); cánh (đặc biệt); nội thất (giường, sofa, đèn, ao, cây) và rương. Biểu tượng túi đồ vẽ cùng hàm.

ID nhân vật, vật phẩm, giai đoạn, biểu cảm, clip và toàn bộ dữ liệu game (`data/*.json`) **giữ nguyên**; chỉ phần hiển thị thay đổi.

## Thêm nội dung
- **Loài mới**: thêm nhân vật vào `characters.json` (species mới), rồi thêm nhánh `when (species)` trong `drawEarsBack`, `drawTail`, `drawFaceMarks` (và `drawHeadExtras` nếu có sừng/mào).
- **Vật phẩm mới**: thêm vào `items.json`, viết một hàm `drawXxx(g: Geo)` và gọi trong `drawPet` (đồ đeo) hoặc `drawItemShape` (nội thất / biểu tượng).

## Nâng cấp sau (không bắt buộc)
Nếu muốn nét vẽ "hoạ sĩ" hơn: mỗi loài chỉ cần **1 ảnh PNG/SVG 2D cho mỗi giai đoạn** (72 ảnh tĩnh, không cần rig), các lớp biểu cảm và đồ đeo vẫn dùng vector như hiện tại. Đơn giản hơn rất nhiều so với 72 mô hình 3D.

## File 3D cũ
`app/src/life/assets/wimm_life/assets/**` (.glb, .png) không còn được dùng để hiển thị. Có thể xoá khi chắc chắn không quay lại 3D; dữ liệu `data/*.json` phải giữ.
