# Prompt cho ChatGPT: làm bộ asset WIMM LIFE v4

Cách dùng: mở một cuộc trò chuyện mới với ChatGPT (bản có tạo ảnh và chạy Python), **đính kèm file
`WIMM_LIFE_Production_Ready_v3.zip`**, dán **Prompt chính**, rồi gửi lần lượt các **Prompt từng phần** (1 → 6).
Chia thành nhiều phần vì một lượt trả lời không đủ thời gian và dung lượng để làm hơn 100 file.
Sau mỗi phần, tải file ZIP mà ChatGPT trả về và giữ lại.

---

## Prompt chính (dán đầu tiên)

```
Bạn là technical artist kiêm 3D pipeline engineer cho app Android "WIMM" (quản lý tài chính cá nhân có lớp game nuôi thú cưng "WIMM LIFE").
Tôi đính kèm gói WIMM_LIFE_Production_Ready_v3.zip. Nhiệm vụ: tạo gói v4 sửa toàn bộ lỗi của v3, dùng được ngay trong app.

QUY TẮC BẮT BUỘC
1. Giữ nguyên mọi ID, tên file, đường dẫn và cấu trúc thư mục/JSON của v3. Chỉ thay nội dung file, hoặc thêm trường mới khi tôi yêu cầu.
2. Không giả vờ đã làm. Mỗi phần phải chạy script Python kiểm tra và in báo cáo thật (số file, số tam giác, bounding box, lỗi).
3. Làm theo từng phần tôi gửi. Mỗi phần trả về 1 file ZIP chỉ chứa các file của phần đó, đúng đường dẫn như trong gói.

CÁC LỖI CỦA v3 CẦN SỬA
- 72 GLB nhân vật: scene graph chỉ tham chiếu khoảng 14/24 mesh (mất một mắt, một tai, ba chân khi mở bằng Three.js).
- 6 giai đoạn tiến hoá chỉ khác tỉ lệ, cùng một hình dáng.
- 15 GLB vật phẩm chỉ là khối cầu bán kính 0.45 hoặc khối hộp; 15 icon vật phẩm giống hệt nhau.
- Icon nhân vật trùng file chân dung; chân dung chỉ 512 px.
- characters.json tham chiếu nhiệm vụ unlock_mimi, unlock_bunbun, unlock_bobi, unlock_pipi nhưng missions.json không có; điều kiện achievement_count nhưng không có danh sách thành tựu.
- Trường "vi" của tên vật phẩm và mô tả nhân vật vẫn là tiếng Anh.

THÔNG SỐ KỸ THUẬT GLB (app dùng bộ dựng phần mềm riêng, phải tuân thủ chính xác)
- glTF 2.0 binary (.glb), Y-up, 1 đơn vị = 1 mét, nhân vật nhìn về hướng +Z, gốc toạ độ ở giữa hai chân, chân chạm y = 0.
- MỌI mesh phải được một node trong scene tham chiếu. Ưu tiên node không có transform (đỉnh đã ở toạ độ thế giới).
- Chỉ dùng tam giác (mode 4), có indices. Màu dùng thuộc tính COLOR_0 (vertex color) HOẶC material pbrMetallicRoughness.baseColorFactor. KHÔNG dùng texture ảnh (app chưa hỗ trợ).
- Không cần skeleton, skin hay animation clip (app tự tạo chuyển động toàn thân).
- Ngân sách: nhân vật 1.500–4.000 tam giác; vật phẩm đeo 200–1.200; nội thất 300–2.000.
- Tên mesh bắt buộc trên mọi nhân vật: "body", "head", "eye", "eye_1", "scarf_collar"; chân đặt tên "leg", "leg_1", "leg_2", "leg_3" (mỗi nhân vật đúng 4 chân). Các phần khác đặt tên tự do, có nghĩa.
- Chiều cao (m) theo giai đoạn: baby 1.64, young 1.85, explorer 2.02, adventurer 2.10, master 2.20, legend 2.31 (sai lệch ±3%).

PHONG CÁCH
"Cozy Premium 3D", chibi, tròn mềm, low-poly mượt, thân thiện nhưng không trẻ con.
Bảng màu thương hiệu: deep emerald #16845D, forest #1C6B50, ivory #F4EBDD, champagne gold #D9A84E, muted coral #D9675F.
Mỗi nhân vật dùng palette có sẵn trong characters.json (primary/secondary/accent/outline/eye).
Tránh neon, tránh màu quá bão hoà, tránh chi tiết rối.

Xác nhận bạn đã đọc ZIP: liệt kê 12 nhân vật (id, species, palette primary), 15 vật phẩm (id, equip_slot) và các lỗi bạn tự kiểm tra lại được. Chưa tạo file nào ở bước này.
```

---

## Phần 1 — 15 vật phẩm 3D

```
PHẦN 1: Làm lại 15 GLB trong assets/shared/items/ bằng Python (trimesh hoặc tự ghi GLB), mỗi món đúng hình dạng thật:
- hat_scholar: mũ tốt nghiệp (chóp vuông + thân trụ + tua vàng). hat_explorer: mũ thám hiểm vành rộng + dải băng.
- glasses_round: kính tròn 2 tròng + cầu kính + 2 càng. bow_garden: nơ 2 cánh + nút giữa.
- crown_legend: vương miện vàng 5–6 răng + đá emerald. scarf_winter: khăn len vòng cổ sọc coral/ivory + đuôi khăn rủ.
- outfit_signature_scarf: khăn vòng cổ màu champagne gold. backpack_mini: ba lô nhỏ có nắp và quai.
- wings_dream: đôi cánh mỏng màu ivory ánh vàng.
- bed_mossy: giường gỗ có đệm rêu xanh và gối. sofa_forest: sofa 3 chỗ màu emerald có tay vịn và tựa lưng.
- lamp_warm: đèn cây chân gỗ, chụp đèn vàng ấm. pond_little: ao tròn nước xanh nhạt, viền đá.
- tree_apple: cây táo thân gỗ, tán tròn, 5–7 quả đỏ. chest_basic: rương gỗ nắp cong, nẹp và khoá vàng.

QUY TẮC ĐIỂM GẮN (bắt buộc — app đặt GỐC TOẠ ĐỘ của vật phẩm vào điểm gắn trên nhân vật):
- equip_slot "head" (mũ, nơ, vương miện): gốc toạ độ = tâm đáy vật (đáy ở y = 0, tâm x = z = 0); app đặt điểm này lên đỉnh đầu. Độ rộng phù hợp đầu rộng ~0.8 m.
- Kính (category "glasses"): gốc toạ độ = điểm giữa hai tròng; app đặt điểm này ngang mắt, sát mặt trước đầu. Mặt kính hướng +Z, càng kính kéo về −Z.
- "neck" (khăn): tâm vòng khăn tại gốc toạ độ, đường kính trong ~0.75 m.
- "back" và "special" (ba lô, cánh): tâm tại gốc toạ độ, phần gắn vào lưng nằm ở z = 0, vật nhô về phía −Z.
- "world" (nội thất): đáy ở y = 0, tâm x = z = 0, kích thước theo nhân vật cao ~1.6–2.3 m.
- "inventory" (rương): như nội thất.

Sau khi tạo, cập nhật data/items.json: đổi "asset_status" của 15 món thành "ready"; điền "name.vi" tiếng Việt tự nhiên (ví dụ "Mũ học giả", "Khăn len mùa đông"). Không đổi trường nào khác.
Chạy script kiểm tra in ra: tên file, số tam giác, bounding box, có COLOR_0 hay baseColorFactor, mọi mesh có node tham chiếu. Trả ZIP gồm assets/shared/items/*.glb và data/items.json.
```

## Phần 2 — Sửa 72 mô hình nhân vật

```
PHẦN 2: Sửa và làm lại 72 GLB trong assets/characters/<slug>/models/<slug>_<stage>.glb.
1. Mọi mesh đều có node tham chiếu (sửa lỗi scene graph).
2. Mỗi nhân vật có hình dáng đúng loài (species trong characters.json): cáo có mõm dài và đuôi bông; mèo tai nhọn, đuôi dài; thỏ tai dài; chó tai cụp; gấu trúc mảng đen quanh mắt; gấu trúc đỏ có sọc đuôi; hươu có gạc nhỏ; rái cá đuôi dẹt; gà con có mỏ và cánh nhỏ; nhím có gai lưng; cú có mỏ, mắt to, đôi cánh; kỳ lân có sừng vàng và bờm.
3. 6 giai đoạn khác nhau RÕ về hình dáng, không chỉ phóng to:
   baby = đầu to so với thân, chân ngắn; young = cân đối hơn; explorer = thêm khăn quàng nhỏ;
   adventurer = dáng cao, tự tin; master = thêm chi tiết vàng (vòng cổ, hoa văn); legend = ánh vàng nhẹ, chi tiết sang trọng nhất.
   Chiều cao đúng bảng trong prompt chính.
4. Giữ các mesh bắt buộc: body, head, eye, eye_1, scarf_collar, leg, leg_1, leg_2, leg_3. Màu theo palette của từng nhân vật trong characters.json.
Làm 2 nhân vật mỗi lượt (12 file) để không quá tải: bắt đầu với wimmi và mimi. Mỗi lượt chạy kiểm tra (đủ mesh bắt buộc, đủ 4 chân, chiều cao đúng ±3%, số tam giác, không có mesh mồ côi) và render ảnh preview front và 3/4 của 6 giai đoạn để tôi duyệt trước khi làm tiếp.
```

Gửi tiếp: `Tiếp tục PHẦN 2 với bunbun và bobi` → `pando và kiko` → `lumi và toto` → `pipi và nori` → `sora và aria`.

## Phần 3 — Chân dung và icon (tạo ảnh)

```
PHẦN 3: Tạo ảnh 2D bằng công cụ tạo ảnh của bạn, khớp với mô hình 3D ở PHẦN 2.
- Chân dung: assets/characters/<slug>/portraits/<slug>_portrait.png, 1024×1024, nền TRONG SUỐT, nhân vật giai đoạn baby, nhìn 3/4, toàn thân, ánh sáng mềm, phong cách Cozy Premium 3D.
- Icon: assets/characters/<slug>/icons/<slug>_icon.png, 512×512, nền trong suốt, chỉ phần đầu, rõ ràng ở kích thước nhỏ. Icon KHÁC file chân dung.
- Icon vật phẩm: assets/shared/icons/<item_id>.png, 512×512, nền trong suốt, mỗi vật phẩm một hình riêng khớp PHẦN 1.
Giữ đồng bộ: cùng góc chiếu, cùng hướng sáng (từ trên bên trái), cùng độ đậm viền, không chữ, không watermark.
Làm theo lô 4 ảnh mỗi lượt. Dùng Python để đảm bảo kích thước, kênh alpha và tên file đúng; in báo cáo.
```

## Phần 4 — Dữ liệu còn thiếu

```
PHẦN 4: Bổ sung dữ liệu, giữ nguyên các ID đã có.
1. missions.json: thêm 4 nhiệm vụ mở khoá đúng ID unlock_mimi, unlock_bunbun, unlock_bobi, unlock_pipi
   (cadence "unlock", reward xp 0 gem 0, điều kiện dựa trên thói quen tài chính thật, KHÔNG thưởng theo số tiền, KHÔNG thưởng việc vay nợ hay mua sắm).
   Gợi ý đang dùng trong app: mimi = ghi giao dịch vào 3 ngày khác nhau; bunbun = góp vào mục tiêu tiết kiệm lần đầu;
   bobi = có thói quen tài chính vào 7 ngày khác nhau; pipi = hoàn tất một lần quyết toán kỳ.
2. Tạo data/achievements.json theo mẫu: id, title {en, vi}, description {en, vi}, condition, reward {gem}, badge_icon.
   Bắt buộc có: first_step, seven_day_hero, budget_master, saving_star, financial_explorer, debt_fighter.
   Tạo icon huy hiệu assets/shared/icons/achievement_<id>.png 512×512 nền trong suốt.
3. characters.json: điền "description.vi" tiếng Việt tự nhiên cho 12 nhân vật; trường "thumbnail" trỏ tới icon mới.
4. animations.json: giữ nguyên ID clip.
5. Cập nhật data/asset-index.json: kích thước byte đúng của MỌI file, kể cả README.
Kiểm tra characters.json theo schemas/character-catalog.schema.json bằng jsonschema và in kết quả.
```

## Phần 5 — Đóng gói v4 và kiểm tra cuối

```
PHẦN 5: Gộp kết quả các phần thành WIMM_LIFE_Production_Ready_v4.zip, cùng cấu trúc v3 (bỏ thư mục legacy_v1).
Chạy script kiểm tra toàn bộ và đính kèm VALIDATION_REPORT.md:
- Mọi đường dẫn trong characters.json và items.json tồn tại.
- 87 GLB: glTF 2.0 hợp lệ, không mesh mồ côi, chỉ tam giác, có COLOR_0 hoặc baseColorFactor, không texture, số tam giác trong ngân sách.
- Mỗi nhân vật: đủ mesh bắt buộc, đúng 4 chân, chiều cao từng giai đoạn đúng ±3%, chiều cao tăng dần.
- Mọi PNG đúng kích thước, có alpha, không trùng nội dung giữa icon và chân dung.
- characters.json hợp lệ theo schema; asset-index.json khớp kích thước thật.
Thêm CHANGELOG.md liệt kê thay đổi so với v3. Ghi rõ mọi phần chưa làm được, không bỏ qua.
```

## Phần 6 (tuỳ chọn) — Ảnh preview để duyệt

```
PHẦN 6: Render một contact sheet PNG cho mỗi nhân vật (6 giai đoạn, góc 3/4, nền ivory #F7F5EF) và một sheet cho 15 vật phẩm, để tôi duyệt trước khi đưa vào app.
```

---

## Sau khi có gói v4
Gửi file `WIMM_LIFE_Production_Ready_v4.zip` cho người phát triển app. App sẽ được cập nhật để đọc `achievements.json`
và các nhiệm vụ mở khoá chính thức thay cho định nghĩa tạm; bộ kiểm tra `AssetPackTest` sẽ xác nhận gói trước khi phát hành.

Lưu ý thực tế: mô hình ChatGPT dựng bằng Python thường đơn giản (ghép từ khối cầu, trụ, hộp). Nếu cần chất lượng như ảnh concept,
nên dùng ảnh ở Phần 3 làm đầu vào cho công cụ image-to-3D (Meshy, Tripo, Rodin…) rồi làm sạch trong Blender theo `WIMM_LIFE_3D_AI_GUIDE.md`.
