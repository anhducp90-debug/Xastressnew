# Phát hành WIMM lên Google Play — hướng dẫn từng bước

Gói phát hành: `WIMM-5.2-play.zip`
- `app-full-release.aab` — **gói nên tải lên** (đầy đủ, có đọc thông báo ngân hàng; cài từ Google Play không bị Play Protect chặn như khi tự cài APK).
- `app-lite-release.aab` — dự phòng nếu Google từ chối quyền đọc thông báo.
- `mapping-full.txt`, `mapping-lite.txt` — tệp giải mã (deobfuscation) của R8, tải kèm để đọc được báo cáo lỗi.
- `graphics/`, `store_listing.md`, `privacy_policy.md`, file này.

Thông số đã kiểm tra: mã app `com.chitieu.app`, phiên bản 5.2 (versionCode 9), minSdk 28, **targetSdk 36** (Android 16 — yêu cầu của Google Play từ 31/8/2026),
ký bằng khoá phát hành WIMM (`CN=WIMM`), thư viện native căn trang 16 KB, đã kiểm tra bằng bundletool. Không có quyền Internet, không có foreground service.

## 0. Lưu ý trước khi bắt đầu
- **Tài khoản nhà phát triển** Google Play: phí đăng ký 25 USD một lần, cần xác minh danh tính. Thanh toán bằng thẻ phát hành tại Nga có thể không được chấp nhận — có thể cần thẻ của quốc gia khác.
- **Tài khoản cá nhân mới** thường phải chạy **thử nghiệm kín (closed testing) với ít nhất 12 người trong 14 ngày** trước khi được phát hành chính thức (production). Hãy kiểm tra yêu cầu hiện hành trong Play Console.
- **Mã app `com.chitieu.app` không đổi được sau khi đăng.** Nếu Play Console báo đã có người dùng, cần đổi mã app và build lại.
- **Chữ ký khi cài từ Play khác với APK tự cài** (Play dùng khoá ký của Google). Muốn chuyển từ bản tự cài sang bản Play: **Sao lưu → gỡ app → cài từ Play → Khôi phục**.

## 1. Tạo app trên Play Console
1. Play Console → **Tạo ứng dụng**: tên `WIMM – Where Is My Money`, ngôn ngữ mặc định Tiếng Việt, loại **Ứng dụng**, **Miễn phí**.
2. **Ký ứng dụng (Play App Signing)**: chọn để Google tạo và quản lý khoá ký ứng dụng (khuyến nghị). Khoá `wimm-release.jks` của bạn trở thành **khoá tải lên (upload key)**.
   Nếu mất khoá tải lên, có thể yêu cầu Google đặt lại; khoá ký ứng dụng vẫn được Google giữ an toàn.

## 2. Chính sách quyền riêng tư (bắt buộc)
Đăng nội dung `privacy_policy.md` lên một địa chỉ công khai (Google Sites, Notion công khai, GitHub Pages…), điền email liên hệ, rồi dán URL vào
**Nội dung ứng dụng → Chính sách quyền riêng tư**.

## 3. Nội dung ứng dụng (App content)
| Mục | Trả lời |
|---|---|
| Quyền truy cập ứng dụng | Không cần đăng nhập; mọi chức năng dùng được ngay (mã PIN là tuỳ chọn, người dùng tự đặt) |
| Quảng cáo | Không chứa quảng cáo |
| Xếp hạng nội dung (IARC) | Danh mục *Tiện ích/Năng suất*; trả lời **Không** cho bạo lực, tình dục, ngôn từ, chất kích thích, cờ bạc, nội dung do người dùng tạo/chia sẻ, mua hàng số → dự kiến xếp hạng *Mọi lứa tuổi / 3+* |
| Đối tượng mục tiêu | **18 tuổi trở lên** (không hướng tới trẻ em) |
| Ứng dụng tin tức / chính phủ | Không |
| Tính năng tài chính (Financial features) | App **không** cung cấp dịch vụ tài chính (không cho vay, thanh toán, đầu tư, tiền mã hoá, ngân hàng). Chọn mục mô tả đúng nhất: công cụ quản lý chi tiêu cá nhân / không có tính năng tài chính được quản lý |
| Quyền truy cập thông báo | App chỉ đọc thông báo của app ngân hàng do người dùng chọn, để gợi ý giao dịch; có màn giải thích rõ trong Cài đặt trước khi người dùng cấp quyền. Nếu Google yêu cầu khai báo, dùng mô tả này |

## 4. An toàn dữ liệu (Data safety)
- **Ứng dụng có thu thập hoặc chia sẻ dữ liệu người dùng không?** → **Không.**
  (Theo định nghĩa của Google, "thu thập" là truyền dữ liệu ra khỏi thiết bị. WIMM không có quyền Internet và xử lý mọi thứ trên máy.)
- Mã hoá khi truyền: không áp dụng (không truyền dữ liệu).
- Yêu cầu xoá dữ liệu: người dùng xoá trong app hoặc gỡ app.

## 5. Trang thông tin trên cửa hàng
Dùng nội dung trong `store_listing.md` và hình trong `graphics/`:
icon 512×512, hình nổi bật 1024×500, 8 ảnh điện thoại 1200×2400. Danh mục **Tài chính**.

## 6. Tải gói lên
1. **Kiểm thử → Kiểm thử nội bộ** (thử ngay với tối đa 100 người, không cần duyệt lâu): tạo bản phát hành, tải `app-full-release.aab`,
   tải `mapping-full.txt` ở mục *Tệp giải mã*, dán ghi chú phát hành trong `store_listing.md`.
2. Thêm email người thử, mở đường link tham gia, cài từ Google Play trên điện thoại.
3. Khi ổn: **Kiểm thử kín** (đủ số người và số ngày theo yêu cầu) → **Phát hành chính thức (Production)**, chọn quốc gia.

## 7. Bản cập nhật sau này
- Tăng `versionCode` trong `app/build.gradle.kts`, build `./gradlew bundleFullRelease` với `keystore.properties` và file khoá, tải AAB mới lên.
- Luôn ký bằng **cùng khoá tải lên** `wimm-release.jks`.
