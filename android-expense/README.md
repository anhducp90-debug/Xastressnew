# WIMM — Where Is My Money (Android)

App quản lý thu chi cá nhân, chạy offline. Dữ liệu (SQLite) và ảnh hóa đơn nằm trong bộ nhớ riêng của app trên máy. App **không có quyền Internet**.

## Giao diện
Phong cách "Quiet Luxury × Premium Fintech": xanh ngọc đậm, nền ngà, điểm nhấn vàng champagne, đỏ san hô trầm cho khoản chi; font Inter (OFL, xem `FONT-LICENSE-Inter.txt`) với chữ số đều độ rộng; minh hoạ ví và đồng xu vẽ bằng code. Thanh điều hướng: **Trang chủ · Tổng kết · Wimmi · Nhiệm vụ · Cài đặt** (2 tab game ẩn khi tắt WIMM LIFE). Ngân sách, Mục tiêu, Sổ nợ là lối tắt ở Trang chủ.

## WIMM LIFE 3D (bản 4.0)
Tích hợp gói `WIMM_LIFE_Production_Ready_v3`: 12 nhân vật 3D × 6 giai đoạn tiến hoá, nhiệm vụ/kinh tế theo JSON của gói,
bộ sưu tập & mở khoá, tiến hoá, túi đồ & trang bị, nội thất. Báo cáo asset: `docs/WIMM_LIFE_ASSET_REPORT.md`;
hướng dẫn dùng AI tạo mô hình mới: `docs/WIMM_LIFE_3D_AI_GUIDE.md`.

## WIMM LIFE (Version 1.0 Basic)
Lớp game tuỳ chọn theo *WIMM LIFE Product Specification*, thiết kế chi tiết: `docs/WIMM_LIFE_V1_DESIGN.md`.
Wimmi (thú đồng hành) · cấp & XP · nhiệm vụ ngày/tuần dựa trên dữ liệu thật · chuỗi ngày (mỗi tuần được nghỉ 1 ngày) · Gem & WIMM Store (nền phòng) · lịch sử phần thưởng · lời khen theo ngữ cảnh. Không phạt, không bắt buộc đăng nhập mỗi ngày, không trả tiền. Tắt được độc lập; xoá dữ liệu game không ảnh hưởng tài chính.

## Tính năng
- **Ngân sách** tháng (ngân sách ngày tự tính) và **Mục tiêu tiết kiệm** (góp = để dành một phần số dư, không tạo giao dịch).
- **Tổng kết "Tiền đi đâu mất rồi?"** (theo tuần/tháng): đã kiếm được bao nhiêu, tiền đã đi đâu (theo danh mục tự nhận biết), khoản chi lớn nhất, nhóm chi tăng mạnh, tài sản ròng, biểu đồ thu chi 6 kỳ. Tự gửi thông báo tổng kết lúc 20:00 Chủ nhật và ngày cuối tháng (tắt được trong Cài đặt).
- **Sổ nợ**: ai nợ mình / mình nợ ai, hạn trả, số đã trả và còn lại, lịch sử trả; nhắc khi sắp/đã quá hạn; tóm tắt sổ nợ khi Quyết toán.
- **Ghi bằng giọng nói**: bấm nút micro ở Trang chủ (hoặc trong ô nội dung) và nói, VD "Thu 5000 rub từ quỹ cá nhân", "Chi 3 nghìn rúp cho việc mua quần áo", "Chi 50 đô cho Lan mượn hôm qua". WIMM hiểu Thu/Chi, số tiền (cả số đọc bằng chữ: "năm trăm nghìn", "hai triệu rưỡi", "пять тысяч", "five thousand", "50k"), loại tiền, nội dung, "hôm qua", và tự ghi vào Sổ nợ khi là cho mượn / đi vay / trả nợ. Hiện hộp xác nhận để bấm Lưu, Sửa hoặc Nói lại. Dùng bộ nhận dạng giọng nói của điện thoại (Google…), WIMM không cần quyền micro hay Internet.
- **Thu/chi ↔ Sổ nợ tự đồng bộ**: cho mượn = một khoản CHI, đi vay = một khoản THU, được trả / trả nợ = THU / CHI. Ghi thu/chi có nội dung như "Cho Minh mượn", "Vay chị Lan", "Lent to John", "Занял у Ивана", "Олег вернул долг" thì app tự chọn sẵn và đưa vào Sổ nợ (màn hình Thu/Chi có mục **Sổ nợ** để chỉnh). Thông báo ngân hàng được thêm tự động hoặc bấm ✓ cũng được nhận diện (trả nợ chỉ khi tên người khớp và không vượt số còn nợ). Sửa số tiền/ngày ở một bên thì bên kia đổi theo; xoá khoản thu/chi thì khoản nợ hoặc lần trả gắn với nó bị xoá theo.
- **Sức khỏe tài chính 0–100**: Tiết kiệm (35) + Kiểm soát chi (20) + Nợ (25) + Quỹ dự phòng (20), tính trên 30 ngày gần nhất, kèm gợi ý.
- **Dashboard**: tổng thu, tổng chi, số tiền còn lại của kỳ hiện tại (kèm dư/nợ kỳ trước), 3 nút **Thu / Chi / Quyết toán**, danh sách giao dịch lọc theo Thu/Chi.
- **Thu / Chi**: số tiền, lý do/nội dung, ngày và giờ (mặc định là giờ hiện tại của máy), chuyển qua lại Thu ↔ Chi. Khoản chi có thể đính kèm ảnh hóa đơn từ thư viện hoặc chụp bằng camera.
- **Quyết toán**: tổng hợp kỳ, hỏi có chuyển số dư/nợ sang kỳ sau không (có → ghi "Dư/Nợ kỳ trước"; không → kỳ mới bắt đầu từ 0).
- **Lịch sử quyết toán**: xem lại từng kỳ đã chốt.
- **Ngày giờ theo hệ thống**: múi giờ, định dạng ngày và kiểu 12h/24h theo cài đặt của điện thoại.
- **Ngôn ngữ** (Cài đặt → Ngôn ngữ): Tiếng Việt, English, Русский; mặc định theo điện thoại (ngôn ngữ chưa hỗ trợ → English). Ngày tháng hiển thị theo ngôn ngữ đã chọn.
- **Đơn vị tiền tệ** (Cài đặt): hơn 50 loại (VND, RUB, USD, EUR, GBP, INR, IDR, THB, BRL, MXN, TRY, PLN, UAH, KZT, CHF…). Máy mới cài tự chọn theo quốc gia của điện thoại. Chỉ đổi cách hiển thị, không quy đổi theo tỷ giá.
- **Khoá bằng mã PIN** (4–6 số): hỏi PIN khi mở app hoặc khi quay lại sau hơn 30 giây. PIN chỉ được lưu dưới dạng hash. Nhập sai 5 lần phải chờ 30 giây. Quên PIN thì phải xoá dữ liệu app.
- **Nhận diện thu/chi từ thông báo**: đọc thông báo của các app bạn chọn (ngân hàng, ví điện tử, tin nhắn SMS), tự nhận ra số tiền, loại tiền, thu hay chi, và nội dung chuyển khoản. Hiểu thông báo ngân hàng nhiều quốc gia: định dạng số `1,234.56` / `1.234,56` / `1 234,56` / `1'234.50` / `1,23,456` (Ấn Độ), ký hiệu/mã tiền đứng trước hoặc sau, từ khoá thu/chi bằng ~15 ngôn ngữ (Việt, Anh, Nga, Ukraina, Đức, Pháp, Tây Ban Nha, Bồ Đào Nha, Ý, Ba Lan, Thổ Nhĩ Kỳ, Indonesia/Malaysia, Thái, Trung, Nhật, Hàn). Giao dịch khác loại tiền của app được ghi kèm mã tiền (VD "Starbucks (USD)"). Giao dịch hiện ở thẻ "Phát hiện từ thông báo" để bạn bấm ✓ thêm, ✕ bỏ qua hoặc sửa trước khi thêm. Có thể bật chế độ tự động thêm. Bỏ qua OTP, khuyến mãi và thông báo chỉ báo số dư.

### Bật đọc thông báo
1. Cài đặt (biểu tượng bánh răng) → tick các app ngân hàng/ví cần theo dõi (app có chữ "Gợi ý" được xếp lên đầu).
2. Bấm **Cấp quyền đọc thông báo** → bật WIMM.
3. Android 13 trở lên, với app cài từ file APK: nếu báo "Chế độ cài đặt bị hạn chế", vào **Thông tin ứng dụng → ⋮ → Cho phép chế độ cài đặt bị hạn chế**, rồi làm lại bước 2.
4. Có thể dán thử nội dung một thông báo vào ô **Thử nhận diện** để xem WIMM đọc đúng không.

## Cài đặt
Có 2 bản, cùng mã app và khoá ký nên cài đè lên nhau, giữ nguyên dữ liệu:
- **full** (`./gradlew assembleFullRelease`): đầy đủ, gồm đọc thông báo ngân hàng.
- **lite** (`./gradlew assembleLiteRelease`): không có dịch vụ đọc thông báo. Dùng khi Google Play Protect chặn cài đặt
  (Google chặn app cài ngoài Play Store có quyền đọc thông báo ở một số quốc gia).

- Tải APK: tab **Actions** trên GitHub → workflow `android-apk` → artifact `WIMM-apk`.
- Hoặc tự build (cần JDK 17+ và Android SDK): `./gradlew assembleRelease` → `app/build/outputs/apk/release/app-release.apk`
- Yêu cầu Android 9 trở lên. Bản mới cài đè lên bản cũ và giữ nguyên dữ liệu.

APK được ký bằng debug key để dùng cá nhân. **Gỡ app sẽ xoá toàn bộ dữ liệu.**

## Đa ngôn ngữ (dành cho lập trình)
- Chuỗi gốc tiếng Việt chính là khoá: `t("Cài đặt")`, có tham số `t("Còn {0} ngày", n)`. Giá trị khởi tạo một lần (enum, danh mục) dùng `tk("…")` và dịch khi hiển thị.
- Bản dịch: `app/src/main/assets/i18n/en.json`, `ru.json`. Số nhiều theo CLDR: `{"one": "…", "other": "…"}` (tiếng Nga thêm `few`, `many`).
- Thêm ngôn ngữ: tạo `assets/i18n/<mã>.json` và thêm một dòng vào `I18n.LANGUAGES`. Test `I18nTest` báo chuỗi nào còn thiếu bản dịch hoặc sai `{0}`.
- Game WIMM LIFE (đang tạm dừng) chưa được dịch.

## Kiểm thử
`./gradlew testFullDebugUnitTest`: tổng thu chi, quyết toán, nâng cấp dữ liệu từ bản 1.0, nhận diện thông báo của nhiều ngân hàng/ví, định dạng tiền tệ.
