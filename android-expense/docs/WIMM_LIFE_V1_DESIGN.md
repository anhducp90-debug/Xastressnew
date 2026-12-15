# WIMM LIFE — Version 1.0 (Basic): thiết kế triển khai

Nguồn chuẩn: *WIMM LIFE Product Specification* (Source of Truth). Tài liệu này chỉ mô tả **cách** triển khai Version 1.0 trong app Android hiện tại.
Mọi con số XP / Gem / ngưỡng cấp đều là **TẠM THỜI (provisional)**, cần chỉnh sau khi thử nghiệm (spec §13, §21.6).

## 0. Quyết định đã chốt với chủ sản phẩm
| Chủ đề | Quyết định |
|---|---|
| Điều hướng | 5 tab: **Trang chủ · Tổng kết · Wimmi · Nhiệm vụ · Cài đặt**. WIMM Store và lịch sử phần thưởng nằm trong tab Wimmi. Sổ nợ, Ngân sách, Mục tiêu là lối tắt ở Trang chủ. Tắt WIMM LIFE thì ẩn tab Wimmi và Nhiệm vụ. |
| Ngân sách & Mục tiêu | Làm cả hai trong V1.0 để nhiệm vụ dựa trên dữ liệu thật. Nút Thu/Chi/Quyết toán giữ nguyên; thêm Ngân sách, Mục tiêu. |
| Hình Wimmi | Chủ sản phẩm cung cấp ảnh. Trong lúc chờ dùng hình tạm vẽ bằng code. Thả file vào `res/drawable-nodpi/` là app tự dùng (xem §8). |
| Lưu trữ | Offline. Dữ liệu game nằm trong DB trên máy và trong file sao lưu .zip. Chưa đồng bộ đám mây. |

## 1. Giả định (cần xác nhận khi có dữ liệu sử dụng)
- **A1. Mục tiêu tiết kiệm là "phân bổ" tiền, không tạo giao dịch.** Góp vào mục tiêu không làm thay đổi Thu/Chi/Số dư (không đổi nghiệp vụ tài chính hiện có). Mục tiêu hiển thị "đã để dành X / Y".
- **A2. Ngân sách** = ngân sách chi tiêu theo tháng do người dùng đặt; ngân sách ngày = ngân sách tháng ÷ số ngày của tháng. Đổi ngân sách chỉ có hiệu lực với nhiệm vụ **từ ngày hôm sau** (chống đặt ngân sách thật lớn để qua nhiệm vụ).
- **A3. "Check In"** được xác nhận khi người dùng mở **Tổng kết** và ở lại ít nhất 5 giây (sự kiện `REPORT_VIEWED`), không chỉ bấm nút.
- **A4. Nhiệm vụ "Budget Awareness"** của một ngày chỉ hoàn thành **sau khi ngày đó kết thúc** (khi đó mới chắc chắn chi trong ngân sách), nên hiển thị là "Giữ ngân sách (hôm qua)" và nhận được trong ngày hôm sau.
- **A5. Giao dịch được tính** khi người dùng *tạo mới* (thời điểm tạo, không phải ngày ghi trên giao dịch, để chặn ghi lùi ngày). Giao dịch đã xoá không còn được tính. Giao dịch nhận từ thông báo được tính khi người dùng xác nhận.
- **A6. Nghỉ linh hoạt**: mỗi tuần (thứ Hai–Chủ nhật) được bỏ lỡ 1 ngày mà chuỗi ngày không bị ngắt.
- **A7. WIMM Store V1.0** bán nền phòng cho Wimmi (vẽ bằng code). Trang phục/phụ kiện cần ảnh nên để khi có bộ ảnh.

## 2. Mô hình kinh tế (TẠM THỜI)
| Nhiệm vụ ngày | Điều kiện (dữ liệu xác thực) | XP | Gem |
|---|---|---|---|
| Ghi chép cẩn thận | ≥1 giao dịch hợp lệ được tạo hôm nay, còn tồn tại | 10 | 0 |
| Check-in | Xem Tổng kết ≥5 giây hôm nay | 10 | 0 |
| Giữ ngân sách | Chi trong ngày ≤ ngân sách ngày (cần có ngân sách; xác nhận sau khi hết ngày) | 20 | 0 |
| Bước tiết kiệm | ≥1 lần góp vào mục tiêu hôm nay, còn tồn tại (cần có mục tiêu) | 30 | 0 |
| Tiến bộ mỗi ngày | Hoàn thành 3 nhiệm vụ ngày ở trên | 20 | 10 |

| Nhiệm vụ tuần | Điều kiện | XP | Gem |
|---|---|---|---|
| 5 ngày ghi chép | Có giao dịch được tạo vào 5 ngày khác nhau trong tuần | 100 | 20 |
| Xem tổng kết tuần | Xem Tổng kết chế độ Tuần ≥5 giây | 50 | 10 |
| Xem ngân sách tuần | Mở màn Ngân sách ≥5 giây (cần có ngân sách) | 50 | 10 |
| Tiến tới mục tiêu | Góp vào mục tiêu ở ≥2 ngày trong tuần | 100 | 20 |

- Ngưỡng cấp: lên cấp *n+1* cần `100 + 25·(n−1)` XP (cấp 1→2: 100 XP; 2→3: 125 XP…).
- Giai đoạn (hiển thị tên, chưa đổi hình ở V1.0): 1–5 Baby, 6–10 Young, 11–20 Explorer, 21–30 Adventurer, 31–50 Master, 51+ Legend.
- Mốc chuỗi ngày: 3, 7, 14, 30, 100 ngày → lời khen và +10/20/30/50/100 Gem (một lần cho mỗi mốc).
- Hoàn thành onboarding: +20 XP (một lần).
- XP **không bao giờ bị trừ**; Gem chỉ giảm khi người dùng mua vật phẩm.

## 3. Luồng sự kiện
```
Lưu/xoá giao dịch, góp mục tiêu, xem Tổng kết/Ngân sách
        → GameEvents.record(type, ref)   (bảng game_events, chỉ ghi id, không ghi số tiền)
        → MissionEngine.evaluate(ngày, tuần)  (đọc dữ liệu tài chính thật, tối thiểu)
        → trạng thái: Locked / Available / In progress / Completed / Claimed
        → Người dùng bấm "Nhận" → RewardLedger.grant(key duy nhất)  (UNIQUE: không thể nhận 2 lần)
        → cập nhật XP/Gem/Cấp → Wimmi chúc mừng
```
Khoá duy nhất của phần thưởng: `daily:<mã>:<yyyy-MM-dd>`, `weekly:<mã>:<yyyy-MM-dd của thứ Hai>`, `streak:<mốc>`, `onboarding`, `shop:<mã vật phẩm>`.
Ghi phần thưởng và cộng ví trong cùng một transaction SQLite (an toàn khi bấm 2 lần hoặc chạy đồng thời).

## 4. Chống gian lận (spec §10)
- Đếm theo **sự tồn tại hiện tại** của giao dịch/lần góp (xoá → mất tiến độ nếu chưa nhận). Đã nhận thì không thu hồi, nhưng nhiệm vụ của ngày đó không nhận lại được (khoá duy nhất).
- Mỗi nhiệm vụ ngày tối đa 1 lần/ngày: tách nhỏ giao dịch hay tạo nhiều giao dịch không cho thêm XP.
- Không nhiệm vụ nào thưởng theo số tiền chi/thu, theo việc vay nợ hay tạo khoản nợ.
- Ngày tính theo giờ địa phương; đổi ngày trên giao dịch không ảnh hưởng (dùng thời điểm tạo).

## 5. Quyền riêng tư
- Bảng game chỉ lưu loại sự kiện, id tham chiếu, thời điểm. Không lưu số tiền.
- Không có bảng xếp hạng, không chia sẻ.
- Tắt WIMM LIFE: ẩn mọi thứ thuộc game, tài chính không đổi. "Xoá dữ liệu game": xoá bảng game, giữ nguyên dữ liệu tài chính.
- Cài đặt giải thích rõ những sự kiện tài chính nào được dùng để tính nhiệm vụ.

## 6. Lời khen theo ngữ cảnh (spec §9)
| Sự kiện xác thực | Lời nhắn |
|---|---|
| Tạo giao dịch | "Tuyệt vời! Bạn đang làm chủ tiền của mình." |
| Đạt mốc 7 ngày | "Bảy ngày bền bỉ. Wimmi tự hào về bạn!" |
| Góp vào mục tiêu | "Những bước nhỏ tạo nên tiến bộ lớn." |
| Đặt/xem ngân sách | "Bạn vừa lên kế hoạch chi tiêu thật chu đáo." |
| Quay lại sau ≥3 ngày | "Chào mừng trở lại! Mình tiếp tục theo nhịp của bạn nhé." |
| Số dư đang âm | "Không sao cả. Mình cùng đi từng bước một." |
Không bao giờ dùng lời trách móc. Wimmi không buồn hay đau khổ để ép người dùng quay lại.

## 7. Tiêu chí nghiệm thu V1.0 (spec §18) → cách kiểm tra
| Tiêu chí | Kiểm tra |
|---|---|
| Bật WIMM LIFE, đặt tên, tương tác với Wimmi | Onboarding; chạm Wimmi đổi biểu cảm |
| Hiện đúng cấp và XP | Unit test bảng cấp |
| Sự kiện tài chính kích hoạt đánh giá nhiệm vụ, tiến độ tự cập nhật | Unit test MissionEngine |
| Nhận thưởng; chặn cộng XP/Gem trùng | Unit test nhận 2 lần → lần 2 bị từ chối |
| Chuỗi ngày theo giờ địa phương, có ngày nghỉ | Unit test StreakCalculator |
| Không phạt khi vắng mặt | Không có cơ chế trừ; test chuỗi đứt vẫn giữ XP |
| Tắt game độc lập; dữ liệu tài chính không bị ảnh hưởng | Test: xoá dữ liệu game, tổng thu chi không đổi |
| Xem lịch sử phần thưởng | Màn Lịch sử phần thưởng |

## 8. Ảnh Wimmi (chủ sản phẩm cung cấp)
Đặt vào `app/src/main/res/drawable-nodpi/`, PNG hoặc WebP nền trong suốt, khuyến nghị 1024×1024:
`wimmi_happy`, `wimmi_excited`, `wimmi_proud`, `wimmi_curious`, `wimmi_supportive`, `wimmi_relaxed`.
Thiếu ảnh nào, app dùng hình tạm cho biểu cảm đó.


---

## 9. Bản 4.0 — tích hợp gói WIMM_LIFE_Production_Ready_v3 (3D)
- Gói nằm ở `app/src/main/assets/wimm_life/` với nguyên ID, đường dẫn, cấu trúc JSON. Báo cáo kiểm tra: `WIMM_LIFE_ASSET_REPORT.md`.
- **Nhiệm vụ**: `missions.json` là gốc (ID, tên, XP/Gem). Nhiệm vụ bổ sung của WIMM có ID `wimm_*`
  (giữ ngân sách hôm qua, bước tiết kiệm, xem tổng kết tuần, góp mục tiêu 2 ngày/tuần). Mục §2 ở trên được thay bằng giá trị của gói.
- **Cấp độ**: đường cong 60 cấp và trần mềm 150 XP / 20 Gem mỗi ngày từ `economy.json`.
  Cấp người chơi = tổng XP; cấp thú = XP nhận khi thú đó đang đồng hành × `xp_multiplier`. Giai đoạn tiến hoá theo `stages` của nhân vật.
- **Mở khoá nhân vật** theo `characters.json`. Định nghĩa còn thiếu — TẠM THỜI:
  `unlock_mimi` = ghi giao dịch 3 ngày khác nhau; `unlock_bunbun` = góp mục tiêu lần đầu; `unlock_bobi` = có thói quen 7 ngày khác nhau;
  `unlock_pipi` = hoàn tất một lần Quyết toán.
- **Thành tựu** — TẠM THỜI (theo spec §6.4), mỗi cái +10 Gem: First Step, 7-Day Hero, Budget Master, Saving Star (mục tiêu đạt 100%, tạo ≥24h),
  Financial Explorer, Debt Fighter (trả ≥50% một khoản mình nợ).
- **Mốc tiết kiệm 25%** (`savings_milestone_25`): mỗi mục tiêu một lần; mục tiêu phải tạo ≥24 giờ (chống tạo mục tiêu nhỏ để lấy thưởng).
- **Túi đồ**: mua bằng Gem theo `price` và `unlock.player_level`; vật phẩm giá 0 tự có khi đủ cấp. Mỗi thú một bộ trang bị theo `equip_slot`;
  `default_equipment` mặc sẵn. Nội thất (`world`) đặt/cất trong phòng.
- **3D**: bộ dựng phần mềm (Canvas) đọc GLB, chuyển động theo `animations.json`, kéo để xoay, ảnh chân dung làm phương án dự phòng khi lỗi.
