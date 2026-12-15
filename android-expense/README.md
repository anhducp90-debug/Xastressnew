# WIMM — Where Is My Money (Android)

App quản lý thu chi cá nhân, chạy offline. Dữ liệu (SQLite) và ảnh hóa đơn nằm trong bộ nhớ riêng của app trên máy. App **không có quyền Internet**.

## Tính năng
- **Dashboard**: tổng thu, tổng chi, số tiền còn lại của kỳ hiện tại (kèm dư/nợ kỳ trước), 3 nút **Thu / Chi / Quyết toán**, danh sách giao dịch lọc theo Thu/Chi.
- **Thu / Chi**: số tiền, lý do/nội dung, ngày và giờ (mặc định là giờ hiện tại của máy), chuyển qua lại Thu ↔ Chi. Khoản chi có thể đính kèm ảnh hóa đơn từ thư viện hoặc chụp bằng camera.
- **Quyết toán**: tổng hợp kỳ, hỏi có chuyển số dư/nợ sang kỳ sau không (có → ghi "Dư/Nợ kỳ trước"; không → kỳ mới bắt đầu từ 0).
- **Lịch sử quyết toán**: xem lại từng kỳ đã chốt.
- **Ngày giờ theo hệ thống**: múi giờ, định dạng ngày và kiểu 12h/24h theo cài đặt của điện thoại.
- **Đơn vị tiền tệ** (Cài đặt): VND, USD, EUR, GBP, JPY, KRW, CNY, THB, SGD, AUD. Chỉ đổi cách hiển thị, không quy đổi theo tỷ giá.
- **Khoá bằng mã PIN** (4–6 số): hỏi PIN khi mở app hoặc khi quay lại sau hơn 30 giây. PIN chỉ được lưu dưới dạng hash. Nhập sai 5 lần phải chờ 30 giây. Quên PIN thì phải xoá dữ liệu app.
- **Nhận diện thu/chi từ thông báo**: đọc thông báo của các app bạn chọn (ngân hàng, ví điện tử, tin nhắn SMS), tự nhận ra số tiền, thu hay chi, và nội dung chuyển khoản. Giao dịch hiện ở thẻ "Phát hiện từ thông báo" để bạn bấm ✓ thêm, ✕ bỏ qua hoặc sửa trước khi thêm. Có thể bật chế độ tự động thêm. Bỏ qua OTP, khuyến mãi và thông báo chỉ báo số dư.

### Bật đọc thông báo
1. Cài đặt (biểu tượng bánh răng) → tick các app ngân hàng/ví cần theo dõi (app có chữ "Gợi ý" được xếp lên đầu).
2. Bấm **Cấp quyền đọc thông báo** → bật WIMM.
3. Android 13 trở lên, với app cài từ file APK: nếu báo "Chế độ cài đặt bị hạn chế", vào **Thông tin ứng dụng → ⋮ → Cho phép chế độ cài đặt bị hạn chế**, rồi làm lại bước 2.
4. Có thể dán thử nội dung một thông báo vào ô **Thử nhận diện** để xem WIMM đọc đúng không.

## Cài đặt
- Tải APK: tab **Actions** trên GitHub → workflow `android-apk` → artifact `WIMM-apk`.
- Hoặc tự build (cần JDK 17+ và Android SDK): `./gradlew assembleRelease` → `app/build/outputs/apk/release/app-release.apk`
- Yêu cầu Android 9 trở lên. Bản mới cài đè lên bản cũ và giữ nguyên dữ liệu.

APK được ký bằng debug key để dùng cá nhân. **Gỡ app sẽ xoá toàn bộ dữ liệu.**

## Kiểm thử
`./gradlew testDebugUnitTest`: tổng thu chi, quyết toán, nâng cấp dữ liệu từ bản 1.0, nhận diện thông báo của nhiều ngân hàng/ví, định dạng tiền tệ.
