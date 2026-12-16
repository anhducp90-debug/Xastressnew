# SmartCleaner – Giải phóng ổ C: triệt để

Ứng dụng Windows (WPF, .NET 8) quét toàn bộ ổ đĩa, phân loại **tệp hệ thống (không được xoá) / ứng dụng / rác hệ thống / dữ liệu cá nhân**, sắp xếp dữ liệu cá nhân theo **thời gian mở gần nhất**, và xử lý các "hố đen dung lượng" trên ổ C: mà Disk Cleanup và phần lớn app dọn rác bỏ qua.

Bản phát hành là **một tệp `SmartCleaner.exe` duy nhất** (self-contained, không cần cài .NET), chạy trên Windows 10/11 x64.

## Tính năng

| Tab | Chức năng |
|---|---|
| 💽 **Ổ C: & Khắc phục** | Thanh dung lượng ổ C:, phát hiện **dung lượng "vô hình"** (đã dùng − quét được). 11 bản sửa dùng công cụ chính thức của Windows: hiberfil.sys (`powercfg`), Shadow Copies/điểm khôi phục (`vssadmin`), WinSxS (`DISM /StartComponentCleanup [/ResetBase]`), Disk Cleanup nâng cao tự động bật mọi handler (xoá Windows.old, Windows Update Cleanup…), Reserved Storage, **gói MSI mồ côi trong `Windows\Installer`** (đối chiếu MSI API + Registry, chỉ cách ly), Windows Search index bị phình, **nén ổ ảo WSL/Docker `.vhdx`** (`diskpart compact`), CompactOS, Thùng rác, pagefile. Sắp xếp theo dung lượng thu hồi được. |
| 📊 **Tổng quan** | Dung lượng theo 4 nhóm phân loại, 100 tệp lớn nhất, **gợi ý thông minh**: bộ cài cũ, ISO lâu không dùng, video > 1 năm, tệp > 1 GB không mở 6 tháng, zip đã giải nén, Downloads cũ, `node_modules` bỏ dở, máy ảo Android, bản sao lưu iPhone. |
| 🗑 **Rác hệ thống** | 19 nhóm quy tắc (Temp, Windows Update, crash dump, CBS log, shader cache, cache trình duyệt – không đụng mật khẩu/cookie, Teams/Discord/Zalo/Spotify, cache npm/pip/NuGet/Gradle…), có mức rủi ro, ngưỡng tuổi tệp, tuỳ chọn tạo điểm khôi phục trước khi dọn. |
| 👤 **Dữ liệu cá nhân** | Phân loại theo loại tệp, lọc theo "chưa mở trong", dung lượng, tìm kiếm; sắp xếp theo **lần mở gần nhất** (kèm nguồn & độ tin cậy). |
| 👯 **Trùng lặp** | Kích thước → băm nhanh đầu/cuối → băm toàn bộ xxHash128; tự chọn giữ bản mở gần nhất, chặn xoá hết mọi bản. |
| 📁 **Thư mục lớn** | Duyệt cây thư mục theo dung lượng; **di chuyển thư mục sang ổ khác + tạo junction** (ứng dụng vẫn chạy bình thường); chuyển Documents/Downloads/Desktop… sang ổ khác bằng `SHSetKnownFolderPath`. |
| 🧩 **Ứng dụng** | Liệt kê app Win32 (64/32-bit, theo người dùng) và app Store. Phân loại **Nên gỡ (app rác) / Có thể gỡ / Cân nhắc / Hệ thống – không gỡ**, kèm lý do. Hiện dung lượng thật và **lần chạy cuối** (Prefetch). Gỡ hàng loạt, gỡ im lặng khi nhận diện được trình gỡ (MSI, Inno Setup, NSIS, QuietUninstallString). Với app Store có tuỳ chọn gỡ luôn bản cài sẵn cho tài khoản mới. Sau khi gỡ thì dọn thư mục còn sót (InstallLocation, AppData, ProgramData, Packages). |
| ⚙ **Nhật ký & Cài đặt** | Khôi phục từ vùng cách ly, danh sách loại trừ, nhật ký kiểm toán mọi thao tác. |

### 3 chế độ xử lý
1. **Cách ly sang ổ khác** (mặc định) – di chuyển sang `D:\SmartCleaner.Quarantine\…`, giải phóng C: ngay và **khôi phục được**.
2. **Xoá vĩnh viễn**.
3. **Thùng rác** – lưu ý: Thùng rác nằm trên chính ổ C: nên **chưa giải phóng** dung lượng cho tới khi làm trống.

## Thiết kế kỹ thuật

- **Đọc thẳng MFT của NTFS** (cần quyền Admin, giống WizTree): đọc tuần tự toàn bộ `$MFT` theo từng khối 4 MB, theo đúng data run (kể cả khi MFT bị phân mảnh). Áp dụng update-sequence fixup, gộp các record mở rộng, đọc cả `$ATTRIBUTE_LIST` dạng resident lẫn non-resident. **Hard link chỉ tính một lần**, nên WinSxS không bị đếm trùng. Nhìn thấy cả `System Volume Information`, `$Recycle.Bin` và các metafile (`$MFT`, `$LogFile`…), nên phần dung lượng "không giải thích được" gần như bằng 0. Hỗ trợ ổ 512e/4Kn và cluster tới 64 KB. Benchmark: 100.000 record đọc và dựng cây trong khoảng 0,1 giây.
- **USN Journal**: sau mỗi lần quét, snapshot MFT được lưu lại. Lần sau app chỉ đọc các thay đổi trong USN Journal và đọc lại đúng những record đó, thay vì đọc cả MFT. Nếu journal bị reset hoặc quá nhiều thay đổi thì tự đọc lại toàn bộ.
- **Dự phòng – quét song song theo từng ổ** (khi không có quyền Admin hoặc ổ không phải NTFS): SSD dùng 4–16 luồng, HDD dùng 2 luồng (phát hiện qua `IOCTL_STORAGE_QUERY_PROPERTY`). Enumerator dùng `NtQueryDirectoryFile` với bộ đệm 64 KB, lấy thuộc tính/kích thước/thời gian trong cùng một syscall. Có chế độ I/O nền (`THREAD_MODE_BACKGROUND_BEGIN`).
- **Chỉ mục nén dạng struct-of-arrays**: ~90–100 byte/tệp (kể cả tên); đường dẫn được dựng lại khi cần. 1 triệu tệp ≈ 100 MB RAM.
- Không đi theo junction/symlink; không đọc tệp OneDrive chỉ-trên-cloud (không kích hoạt tải về) và không tính chúng vào dung lượng.
- **"Lần mở gần nhất"** = max của: Recent Items (`.lnk`, có parser riêng), Office MRU (registry), NTFS Last Access (*chỉ khi* `NtfsDisableLastAccessUpdate` cho thấy đang bật), ngày sửa/ngày tạo. Hiển thị nguồn để người dùng biết độ tin cậy.
- **Quy tắc phân loại dạng JSON** (`src/SmartCleaner.Core/Classification/DefaultRules.json`), có thể ghi đè bằng `rules.json` đặt cạnh exe.
- **Nhiều lớp an toàn khi xoá**: phân loại lại đường dẫn ngay trước khi xoá, chặn các thư mục gốc quan trọng và cha của chúng, kiểm tra kích thước/ngày sửa còn khớp với lúc quét, không xoá reparse point, ghi nhật ký kiểm toán.
- UI chạy quyền thường; nút "🛡 Chạy quyền Admin" khi cần các bản sửa hệ thống.

## Build

```powershell
# Trên Windows, cần .NET 8 SDK
./build.ps1           # => dist\SmartCleaner.exe
```

Hoặc trên Linux/macOS (cross-compile):
```bash
dotnet publish src/SmartCleaner.App/SmartCleaner.App.csproj -c Release -o dist
```

CI (`.github/workflows/build.yml`) chạy trên `windows-latest`: unit test → smoke test quét ổ C: thật (chỉ phát hiện, không xoá) → publish exe → mở app, bấm Quét, chụp màn hình từng tab → tải lên artifact.

## Ký số (Authenticode)

Bản exe được ký **SHA-256 Authenticode**, kèm **dấu thời gian RFC 3161** của DigiCert. Nhờ có dấu thời gian, chữ ký vẫn hợp lệ sau khi chứng thư hết hạn.

| Loại chứng thư | Kết quả trên Windows |
|---|---|
| **Tự ký** (`signing/SmartCleaner-SelfSigned.cer`, hiện đang dùng) | Đảm bảo exe không bị sửa đổi. Hiện "SmartCleaner (Self-Signed)" là nhà phát hành hợp lệ **chỉ trên máy đã chạy** `signing/install-trust.ps1` (với quyền Admin). Trên máy khác vẫn hiện "Unknown publisher", và SmartScreen vẫn cảnh báo. |
| **OV/EV do CA cấp** (Sectigo, DigiCert, GlobalSign, SSL.com…) hoặc **Azure Trusted Signing** | Windows tin cậy trên mọi máy. Với EV hoặc Trusted Signing, SmartScreen gần như không cảnh báo ngay từ đầu; với OV, cảnh báo giảm dần khi có đủ lượt tải. |

Ký lại bằng chứng thư của bạn:

```bash
# Linux/macOS (osslsigncode)
SIGN_PFX=cert.pfx SIGN_PFX_PASSWORD='...' scripts/sign.sh dist/SmartCleaner.exe
```
```powershell
# Windows (signtool – Windows SDK); -Thumbprint dùng cho chứng thư EV trên token/HSM
./scripts/sign.ps1 -Pfx cert.pfx -Password (Read-Host -AsSecureString)
./scripts/sign.ps1 -Thumbprint <SHA1>
```

CI tự ký nếu repo có secret `SIGN_PFX_BASE64` (nội dung `.pfx` mã hoá base64) và `SIGN_PFX_PASSWORD`. **Không bao giờ commit tệp `.pfx` vào repo.**

## Cấu trúc

```
src/SmartCleaner.Core     Lõi: quét, chỉ mục, phân loại, thời gian sử dụng, phân tích, dọn dẹp, bản sửa hệ thống
src/SmartCleaner.App      Giao diện WPF
tests/SmartCleaner.Tests  Unit test (xUnit). Test MFT chạy trên ảnh NTFS thật (mkntfs + ntfs-3g, Linux)
tools/SmartCleaner.Smoke  Smoke test không giao diện trên ổ đĩa thật
```
