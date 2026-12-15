# Quản lý chi tiêu (Android)

App quản lý thu chi cá nhân, chạy hoàn toàn offline. Dữ liệu (SQLite) và ảnh hóa đơn được lưu trong bộ nhớ riêng của app trên máy.

## Tính năng
- **Dashboard**: tổng thu, tổng chi, số tiền còn lại của kỳ hiện tại (kèm dư/nợ kỳ trước), 3 nút **Thu / Chi / Quyết toán**, danh sách giao dịch lọc được theo Thu/Chi.
- **Thu**: nhập số tiền + lý do nhận tiền + ngày.
- **Chi**: nhập số tiền + nội dung + ngày + ảnh hóa đơn (chọn từ thư viện hoặc chụp bằng camera). Ảnh tự xoay đúng chiều và được nén còn tối đa 1600px.
- Chạm một giao dịch để sửa hoặc xoá; chạm ảnh để xem toàn màn hình (chụm 2 ngón để phóng to).
- **Quyết toán**: tổng hợp thu/chi của kỳ, rồi hỏi có chuyển số dư (hoặc nợ nếu âm) sang kỳ sau không:
  - **Có**: kỳ mới bắt đầu với "Dư kỳ trước" / "Nợ kỳ trước".
  - **Không**: kỳ mới bắt đầu từ 0 đ.
- **Lịch sử quyết toán** (biểu tượng đồng hồ ở góc trên): xem lại từng kỳ đã chốt và giao dịch của kỳ đó.

## Cài đặt
- Tải APK: tab **Actions** trên GitHub → workflow `android-apk` → artifact `QuanLyChiTieu-apk`.
- Hoặc tự build (cần JDK 17+ và Android SDK): `./gradlew assembleRelease`
  → `app/build/outputs/apk/release/app-release.apk`
- Yêu cầu Android 9 trở lên. Lần đầu cài cần cho phép "Cài ứng dụng không rõ nguồn gốc".

APK được ký bằng debug key để dùng cá nhân. Nếu cài lại bằng một APK được ký bằng key khác, phải gỡ bản cũ trước, và **gỡ app sẽ xoá dữ liệu**.

## Kiểm thử
`./gradlew testDebugUnitTest` (Robolectric): kiểm tra tổng thu/chi, quyết toán có/không chuyển kỳ, định dạng số tiền.
