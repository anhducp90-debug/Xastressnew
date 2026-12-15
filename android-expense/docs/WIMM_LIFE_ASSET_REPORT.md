# Báo cáo kiểm tra gói WIMM_LIFE_Production_Ready_v3

Gói được tích hợp tại `app/src/main/assets/wimm_life/` (giữ nguyên `data/`, `schemas/`, `assets/`, đường dẫn và ID).
Kiểm tra tự động: `AssetPackTest` (đường dẫn tồn tại, mọi GLB đọc được, đủ bộ phận, mô hình lớn dần theo giai đoạn).

## Đạt
- `characters.json` hợp lệ theo `schemas/character-catalog.schema.json`; 12 nhân vật × 6 giai đoạn.
- 126 đường dẫn duy nhất trong catalog (150 kể cả trường trùng) đều tồn tại. 87 file GLB là glTF 2.0 hợp lệ.
- `missions.json`, `economy.json` (đường cong 60 cấp, trần 150 XP / 20 Gem mỗi ngày), `animations.json` (12 công thức chuyển động) được dùng trực tiếp.
- Ảnh chân dung 12 nhân vật (PNG 512×512, nền trong suốt) dùng tốt.

## Thiếu sót / lỗi trong gói (cần đội 3D bổ sung)
| # | Vấn đề | Ảnh hưởng | Cách app xử lý tạm |
|---|---|---|---|
| 1 | Cả 72 GLB nhân vật: nhiều mesh (mắt, tai, 3 chân…) **không được node nào tham chiếu** trong scene graph | Trình xem chuẩn (Three.js…) hiện thiếu bộ phận | App dựng thêm mesh không được tham chiếu (mọi node đều là biến đổi đơn vị) |
| 2 | 6 giai đoạn chỉ khác **kích thước**, cùng hình dáng | Tiến hoá không có thay đổi ngoại hình | Hiển thị theo khung cố định để thấy thú lớn dần |
| 3 | Không có khung xương, animation clip, blendshape biểu cảm | Không có chuyển động tay chân/khuôn mặt | Chuyển động toàn thân theo `animations.json`; biểu cảm hiển thị bằng nhãn |
| 4 | 15 GLB vật phẩm là **khối giữ chỗ** (quả cầu 0,9 m; sofa là khối hộp), `asset_status = export_required` | Không dùng được làm trang phục | App vẽ hình tạm đúng loại, gắn vào đầu/mắt/cổ/lưng. Khi file thật có và `asset_status` khác `export_required`, app tự dùng file thật |
| 5 | 15 icon vật phẩm giống hệt nhau (vòng tròn) | Không phân biệt được vật phẩm | App vẽ ảnh thu nhỏ 3D cho từng vật phẩm |
| 6 | Icon nhân vật trùng chân dung; 512 px (checklist yêu cầu chân dung 1024, icon 512); không có thumbnail WebP | Chất lượng thấp hơn yêu cầu | Dùng chân dung 512 px |
| 7 | Nhân vật mở khoá bằng `unlock_mimi`, `unlock_bunbun`, `unlock_bobi`, `unlock_pipi` nhưng `missions.json` không định nghĩa; điều kiện `achievement_count` nhưng không có danh sách thành tựu | Không mở khoá được 7 nhân vật | Định nghĩa TẠM THỜI trong `data/Life.kt` (giữ nguyên ID) |
| 8 | Trường `vi` của tên vật phẩm và mô tả nhân vật vẫn là tiếng Anh | Giao diện lẫn tiếng Anh | Bản dịch phía app (`life/Vi.kt`) chỉ dùng khi `vi == en` |
| 9 | `asset-index.json` ghi sai kích thước `README_INTEGRATION.md` | Không đáng kể | — |

## Yêu cầu khi thay bằng mô hình mới (để app tự nhận)
- Giữ **đúng tên file và đường dẫn** như trong catalog; GLB (glTF 2.0), trục Y hướng lên, 1 đơn vị = 1 m, mặt nhân vật hướng +Z, gốc toạ độ ở giữa hai chân (y = 0).
- Mọi mesh phải nằm trong scene graph.
- Màu: dùng màu theo đỉnh (`COLOR_0`) hoặc `baseColorFactor` của material. **Bộ dựng hiện tại chưa hỗ trợ texture ảnh** (xem hướng dẫn AI).
- Đặt tên mesh `head`, `body`, `eye`, `scarf_collar` để app tìm điểm gắn đồ.
- Vật phẩm: mũ/nơ/vương miện có đáy ở y = 0 (đặt lên đỉnh đầu); đồ ở cổ/lưng có tâm ở gốc toạ độ; nội thất có đáy ở y = 0. Sau đó đổi `asset_status` của vật phẩm khỏi `export_required`.
- Chạy `./gradlew testDebugUnitTest` để `AssetPackTest` kiểm tra đường dẫn và khả năng đọc file.
