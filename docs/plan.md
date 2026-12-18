# Kế hoạch triển khai — LensHub Rental (AIDD Hackathon 01 - Đề 02)

Kế hoạch chia nhỏ công việc thành các bước tuần tự, có phạm vi tệp rõ ràng và cách kiểm chứng thực tế sau mỗi bước.

---

## Bước 0: Kiểm tra & Khởi tạo Git an toàn, kiểm tra môi trường chạy nền

- **Mục tiêu**: Tạo lịch sử Git đúng quy định (commit đầu tiên chỉ chứa starter-kit nguyên bản, commit thứ hai chứa 3 tài liệu chuẩn bị) dựa trên trạng thái thực tế trên đĩa, và xác nhận MySQL / Backend hoạt động.
- **Trạng thái Git thực tế đã kiểm tra**: Hiện tại thư mục `starter-kit/` (cũng như thư mục cha và `lenshub-rental/`) chưa có `.git` (`not a git repository`), trong khi 3 tệp `AGENTS.md`, `docs/spec.md`, `docs/plan.md` đã tồn tại trên đĩa cùng bộ starter-kit gốc.
- **Thao tác**:
  1. Kiểm tra lại `git status` và `git log --oneline` trước khi thao tác:
     - **Nếu chưa có `.git` (trạng thái hiện tại)**: chạy `git init` tại `starter-kit/`.
     - **Nếu phát hiện đã có lịch sử Git**: **tuyệt đối không** `git reset`, `git rebase` hay xóa commit; dừng lại để đối chiếu commit hiện có và đề xuất commit bổ sung an toàn theo nhánh hiện tại.
  2. Kiểm tra `lenshub-rental/.gitignore` trước khi chạy `git add lenshub-rental/`: đảm bảo các tệp/thư mục nhạy cảm và sinh ra (`lenshub-rental/.env`, `backend/build/`, `backend/.gradle/`, `frontend/node_modules/`, `frontend/dist/`) đều bị bỏ qua (kiểm tra bằng `git status --ignored` hoặc `git check-ignore -v lenshub-rental/.env`), tuyệt đối không stage `.env` hay file build/node_modules.
  3. **Commit đầu tiên (starter-kit nguyên bản — không gồm 3 tài liệu mới)**:
     - Chỉ stage các tệp gốc: `git add submission.md sample-agent.diff lenshub-rental/` (không add `AGENTS.md` và `docs/`).
     - Chạy `git status` và `git diff --cached --name-only` xác nhận chỉ có các tệp starter-kit gốc (không có `.env`, không có `build/`, `.gradle/`, `node_modules/`, không có `AGENTS.md`, `docs/`), rồi commit bởi sinh viên.
  4. **Commit thứ hai (3 tài liệu chuẩn bị)**:
     - Stage `git add AGENTS.md docs/spec.md docs/plan.md`, kiểm tra `git status` và commit bởi sinh viên.
     - Agent **không** tự ý `git commit`, `git push`, `git reset` hay `git rebase`.
  5. Sinh viên sửa `DB_PASSWORD` trong `lenshub-rental/.env`, nạp `database/init.sql` (chạy tại `lenshub-rental/`), chạy `.\gradlew.bat bootRun` (tại `lenshub-rental/backend/`) và kiểm tra `GET http://localhost:8080/api/health`.
- **Điều kiện hoàn thành**: `git log --oneline` có commit đầu là starter-kit nguyên bản, commit 2 là 3 tài liệu chuẩn bị; `GET /api/health` trả `{"ok":true,"today":"2026-12-21"}`; `git status` không theo dõi `.env`.

---

## Bước 1: Hoàn thiện mục 4.1 — Sửa lỗi lọc ngày, lọc loại và nhận máy

- **Mục tiêu**: Sửa triệt để lỗi lọc ngày `GET /api/rentals`, bổ sung lọc theo `category` (`CAMERA`/`LENS`), triển khai `POST /api/rentals/{id}/pickup` và cập nhật giao diện React.
- **Phạm vi tệp được sửa**:
  - `lenshub-rental/backend/src/main/java/com/lenshub/service/RentalService.java`
  - `lenshub-rental/backend/src/main/java/com/lenshub/controller/RentalController.java`
  - `lenshub-rental/frontend/src/api/rentalsApi.js`
  - `lenshub-rental/frontend/src/App.jsx`
  - `lenshub-rental/frontend/src/styles.css`
- **Điều kiện hoàn thành**:
  - Danh sách trả về từ `GET /api/rentals` sắp xếp tăng dần theo `id`.
  - Query param (`status`, `category`, `date`) không truyền hoặc là chuỗi rỗng `""` được coi như không lọc theo tham số đó.
  - Lọc ngày `D` trả đủ các đơn có `startDate <= D <= endDate` (gồm cả ngày bắt đầu và ngày kết thúc); ngày sai định dạng hoặc không tồn tại trả `400`.
  - Lọc `category` hoạt động đúng và kết hợp được đồng thời với `status` và `date`; `category` sai trả `400`.
  - `POST /api/rentals/{id}/pickup` chuyển `RESERVED` → `PICKED_UP` khi `startDate <= TODAY <= endDate`, ngoài kỳ hoặc sai trạng thái trả `409`, không tồn tại trả `404`.
  - Giao diện có ô chọn loại thiết bị và nút `Nhận máy`.
- **Cách kiểm chứng** (đối chiếu `database/init.sql` gốc với `TODAY = 2026-12-21`):
  - Gọi `curl.exe` tới:
    - `/api/rentals?status=&category=&date=` (trả đủ 20 đơn mẫu tăng dần theo `id` từ `#1` đến `#20`).
    - `/api/rentals?date=2026-12-21` (gồm `#1` bắt đầu đúng `2026-12-21`, cùng `#3`, `#6`, `#7`).
    - `/api/rentals?date=2026-12-22` (phải gồm đơn `#3` `2026-12-19..2026-12-22` và `#6` `2026-12-20..2026-12-22` kết thúc đúng ngày `2026-12-22`, cùng `#1`, `#7`).
    - `/api/rentals?date=2026-13-01` (`400 Bad Request`).
    - `/api/rentals?category=CAMERA&status=PICKED_UP&date=2026-12-21` (trước khi nhận máy đơn `#1`, chỉ trả `#3`).
    - `/api/rentals?category=TRIPOD` (`400 Bad Request`).
  - Gọi `curl.exe` kiểm tra nhận máy:
    - `POST /api/rentals/1/pickup` (`200`, đơn `#1` là `RESERVED`, kỳ thuê `2026-12-21..2026-12-23` → chuyển `PICKED_UP`).
    - `POST /api/rentals/2/pickup` (`409`, đơn `#2` là `RESERVED`, kỳ thuê `2026-12-24..2026-12-26` chưa tới ngày nhận).
    - `POST /api/rentals/3/pickup` (`409`, đơn `#3` đang là `PICKED_UP`).
    - `POST /api/rentals/999/pickup` (`404`, không tồn tại).
  - Kiểm tra thao tác lọc và bấm nút `Nhận máy` trên giao diện React.
  - Commit tiến độ #1.

---

## Bước 2: Hoàn thiện mục 4.2 — Gia hạn đơn thuê và lưu lịch sử MySQL

- **Mục tiêu**: Triển khai bảng `extension_logs` qua JPA Entity, API gia hạn `POST /api/rentals/{id}/extend`, API xem chi tiết/lịch sử `GET /api/rentals/{id}` và giao diện React.
- **Phạm vi tệp được sửa**:
  - Mới: `lenshub-rental/backend/src/main/java/com/lenshub/model/ExtensionLog.java`
  - Mới: `lenshub-rental/backend/src/main/java/com/lenshub/repository/ExtensionLogRepository.java`
  - Mới: `lenshub-rental/backend/src/main/java/com/lenshub/dto/ExtendRentalRequest.java`
  - Sửa: `RentalService.java`, `RentalController.java`, `rentalsApi.js`, `App.jsx`, `styles.css`
- **Điều kiện hoàn thành**:
  - Bảng `extension_logs` tự tạo trong MySQL khi khởi động Backend (tương thích `init.sql` gốc), cột `created_at` ánh xạ kiểu `DATE`.
  - Thứ tự kiểm tra gia hạn `POST /api/rentals/{id}/extend` đúng như `docs/spec.md`:
    1. Tìm `rental` theo `id` (không thấy → `404`).
    2. Validate body và `newEndDate` (null/rỗng/sai định dạng/ngày không có thật → `400`).
    3. Kiểm tra trạng thái (`RESERVED` hoặc `PICKED_UP`; `RETURNED`/`CANCELLED` → `409`).
    4. Kiểm tra quá hạn (`endDate < TODAY` → `409`).
    5. Kiểm tra số lần gia hạn (`extensionCount >= 2` → `409`).
    6. Kiểm tra `newEndDate` sau `oldEndDate` (`!newEndDate.isAfter(oldEndDate)` → `400`).
    7. Kiểm tra `addedDays <= 7` (`addedDays > 7` → `400`).
    8. Kiểm tra trùng lịch trên khoảng ngày gia hạn `[oldEndDate + 1, newEndDate]` (tính cả hai đầu, chỉ xét đơn khác cùng thiết bị có trạng thái `RESERVED` hoặc `PICKED_UP`, loại `CANCELLED`/`RETURNED`; kể cả khi đơn khác bắt đầu đúng `newEndDate` → `409`).
  - Công thức phí đúng cho 1–3 ngày (100%) và 4–7 ngày (3 ngày đầu 100%, từ ngày thứ 4 trở đi 80%).
  - `GET /api/rentals/{id}` trả `{ rental, history }` với danh sách `history` sắp xếp tăng dần theo `id`.
  - Giao diện có nút `Gia hạn`, ô chọn ngày trả mới, hiển thị phí và lịch sử gia hạn (tải lại trang vẫn còn).
- **Cách kiểm chứng** (đối chiếu `database/init.sql` gốc với `TODAY = 2026-12-21`; lưu ý kiểm tra trạng thái DB hoặc chạy sau khi vừa nạp `init.sql`):
  - Gia hạn 1–3 ngày trên đơn `RESERVED`: đơn `#4` (thiết bị `#4`, `dailyRate = 150.000`, `2026-12-23..2026-12-25`, `RESERVED`) gia hạn lên `2026-12-27` (thêm 2 ngày, không đụng đơn `#5` bắt đầu `2026-12-28`) → `fee = 300.000`.
  - Gia hạn 4–7 ngày: đơn `#1` (thiết bị `#1`, `dailyRate = 300.000`, `2026-12-21..2026-12-23`, `RESERVED` hoặc `PICKED_UP` nếu đã nhận máy ở Bước 1) gia hạn lên `newEndDate = 2026-12-28` (`addedDays = 5`, không có đơn khác giữ thiết bị `#1` sau `2026-12-23`; đơn `#19` bắt đầu `2026-12-28` thuộc thiết bị `#2` nên không xung đột) → HTTP `200`, `fee = 3 * 300.000 + 2 * 300.000 * 0.8 = 1.380.000`.
  - Trùng lịch biên đúng ngày bắt đầu đơn khác: đơn `#7` (thiết bị `#6`, `2026-12-18..2026-12-23`, `PICKED_UP`) gia hạn lên `2026-12-24` đụng đơn `#8` (thiết bị `#6`, `2026-12-24..2026-12-25`, `RESERVED`) → `409`.
  - Gia hạn đơn `PICKED_UP` & đơn `CANCELLED` không chặn lịch: đơn `#6` (thiết bị `#5`, `2026-12-20..2026-12-22`, `PICKED_UP`) gia hạn lên `2026-12-24` đi qua khoảng của đơn `#12` (`2026-12-23..2026-12-24`, `CANCELLED`) → `200`, `fee = 240.000`.
  - Các ca chặn/lỗi: đơn `#9` (`extension_count = 2`) gia hạn lần 3 → `409`; đơn `#10` (`end_date = 2026-12-19 < TODAY`) quá hạn → `409`; đơn `#12` (`CANCELLED`) và đơn `#13` (`RETURNED`) gia hạn → `409`; gia hạn thêm 8 ngày hoặc sai định dạng ngày → `400`; đơn `#999` → `404`.
  - Gọi `GET /api/rentals/1` (và xem trên UI rồi F5 tải lại trang) xác nhận lịch sử gia hạn vẫn còn trong MySQL bảng `extension_logs`.
  - Commit tiến độ #2.

---

## Bước 3: Hoàn thiện mục 4.3 (Trả máy & Quyết toán)

- **Mục tiêu**: Triển khai `POST /api/rentals/{id}/return` với phí trễ, phí hư hỏng, trần tiền cọc, hoàn cọc/thu thêm, quy tắc trả sớm đã chốt trong `docs/spec.md`, và nút Trả máy trên React.
- **Phạm vi tệp được sửa**:
  - Mới: `lenshub-rental/backend/src/main/java/com/lenshub/dto/ReturnRentalRequest.java` (xử lý parse `damageFee` chặt chẽ để bắt cả số thập phân/chuỗi lỗi → `400`).
  - Sửa: `RentalService.java`, `RentalController.java`, `rentalsApi.js`, `App.jsx`, `styles.css`.
- **Điều kiện hoàn thành**:
  - Thứ tự xử lý trả máy `POST /api/rentals/{id}/return` đúng như `docs/spec.md`:
    1. Validate `damageFee` (mặc định `0` nếu null/rỗng/không gửi body; âm, thập phân, sai kiểu số hoặc vượt giới hạn `INT` → `400`).
    2. Tìm `rental` theo `id` (không thấy → `404`).
    3. Kiểm tra `status == PICKED_UP` (`RESERVED`, `RETURNED`, `CANCELLED` → `409`).
    4. Tính `lateFee` (ngày trễ 1–2 bằng 50%/ngày, từ ngày 3 bằng 100%/ngày, trần tối đa bằng `deposit`), `refundAmount` và `extraCharge`. Trường hợp trả sớm (`TODAY < endDate`): `lateFee = 0`, **không hoàn tiền thuê**, **giữ nguyên `rentalFee` và `extensionFee`**, vẫn quyết toán cọc theo `damageFee`.
    5. Cập nhật `status = RETURNED` và `returnedDate = TODAY`, lưu DB.
  - Sau khi `RETURNED`, gọi `pickup` hoặc `extend` đều trả `409`.
- **Cách kiểm chứng** (đối chiếu `database/init.sql` gốc với `TODAY = 2026-12-21`):
  - Trả trễ 1–2 ngày: đơn `#10` (thiết bị `#1`, `dailyRate = 300.000`, `deposit = 1.000.000`, `end_date = 2026-12-19`, `PICKED_UP`) trả với `damageFee = 0` → trễ 2 ngày, `lateFee = 300.000`, `refundAmount = 700.000`, `extraCharge = 0`.
  - Trả trễ từ 3 ngày chạm trần cọc: đơn `#11` (thiết bị `#2`, `dailyRate = 350.000`, `deposit = 1.200.000`, `end_date = 2026-12-16`, `PICKED_UP`) trả trễ 5 ngày (`rawLateFee = 2 * 175.000 + 3 * 350.000 = 1.400.000` bị chặn trần bằng `deposit = 1.200.000`), với `damageFee = 0` → `lateFee = 1.200.000`, `refundAmount = 0`, `extraCharge = 0`.
  - Có `damageFee` gây `extraCharge > 0`: đơn `#6` (thiết bị `#5`, `deposit = 500.000`, `end_date >= 2026-12-22`, `PICKED_UP`) trả với `damageFee = 600.000` → `lateFee = 0`, `damageFee = 600.000`, `refundAmount = 0`, `extraCharge = 100.000` (hoặc thử trên đơn tạo mới nếu muốn kết hợp thêm `lateFee`).
  - Trả sớm theo quy tắc tự quyết: đơn `#7` (thiết bị `#6`, `dailyRate = 100.000`, `deposit = 400.000`, `2026-12-18..2026-12-23`, `rentalFee = 600.000`, `PICKED_UP`) trả với `damageFee = 0` → `rentalFee = 600.000`, `lateFee = 0`, `refundAmount = 400.000`, `extraCharge = 0`.
  - Ca lỗi & chặn sau khi trả: `damageFee = -1` / `"abc"` / `12.5` → `400`; trả đơn `RESERVED` (`#4`) → `409`; trả đơn `#999` → `404`; sau khi `#7` đã `RETURNED`, gọi `POST /api/rentals/7/pickup` và `POST /api/rentals/7/extend` → `409`.
  - Thử thao tác Trả máy trên giao diện React và tải lại trang.

---

## Bước 4: Hoàn thiện mục 4.3 (Báo cáo trả máy)

- **Mục tiêu**: Triển khai `GET /api/rentals/report?from=...&to=...` và khu vực Báo cáo trên giao diện React.
- **Phạm vi tệp được sửa**:
  - `RentalService.java`, `RentalController.java`, `RentalRepository.java` (nếu cần), `rentalsApi.js`, `App.jsx`, `styles.css`.
- **Điều kiện hoàn thành**:
  - Thiếu `from`/`to`, chuỗi rỗng, sai định dạng/ngày không có thật hoặc `from > to` → `400`.
  - Chỉ tính các đơn thỏa đủ cả 3 điều kiện: `status == RETURNED`, `returnedDate != null`, và `from <= returnedDate <= to` (gồm cả hai đầu).
  - `lateRate` biểu diễn theo **phần trăm (`%`, giá trị nguyên từ `0` đến `100`)**, công thức: nếu `returnedCount == 0` thì trả `0` (tránh chia cho `0`); nếu `returnedCount > 0` thì `Math.round((lateCount * 100.0) / returnedCount)`.
  - `totalRevenue` dùng kiểu `long` (ép từng khoản sang `long` trước khi cộng để tránh tràn `int`), bằng tổng `rentalFee + extensionFee + lateFee + damageFee` của các đơn thỏa điều kiện.
  - Xem được báo cáo trên giao diện React.
- **Cách kiểm chứng**:
  - Đối chiếu số liệu gốc trên `database/init.sql` (5 đơn `RETURNED` từ `#13` đến `#17` với `returned_date` trong `2026-12-01..2026-12-21`): `returnedCount = 5`, `lateCount = 3` (`#14`, `#15`, `#17`), `lateRate = 60` (`%`), `totalRevenue = 900.000 + 600.000 + 680.000 + 1.400.000 + 700.000 = 4.280.000`. (Nếu đã chạy các ca trả máy ở Bước 3 trước đó thì số liệu cộng thêm đúng các đơn vừa trả, hoặc reset DB kiểm tra đúng bộ gốc).
  - Gọi `curl.exe` khoảng không có đơn trả (`from=2026-11-01&to=2026-11-10`) → `returnedCount = 0`, `lateCount = 0`, `lateRate = 0`, `totalRevenue = 0`.
  - Gọi `curl.exe` thiếu `from`/`to`, `from=2026-13-01`, `from=2026-12-22&to=2026-12-20` (`from > to`) → `400`.
  - Commit tiến độ #3.

---

## Bước 5: Kiểm thử hồi quy trên `init.sql` gốc & Kiểm tra Build

- **Mục tiêu**: Đảm bảo toàn bộ hệ thống chạy trơn tru từ trạng thái DB gốc, không lỗi chức năng cũ, không lỗi Console/build.
- **Cách kiểm chứng**:
  1. Dừng Backend, chạy lại `database/init.sql` gốc, bật lại Backend bằng `.\gradlew.bat bootRun` (xác nhận tự tạo `extension_logs` không lỗi).
  2. Chạy kiểm chứng lại các chức năng sẵn có (`GET /api/devices`, `POST /api/rentals`, chặn trùng lịch) và toàn bộ luồng 4.1–4.3 trên giao diện React, F5 tải lại trang kiểm tra dữ liệu bền vững, kiểm tra Console trình duyệt không có lỗi đỏ.
  3. Chạy `npm run build` trong `lenshub-rental/frontend/` xác nhận build thành công.

---

## Bước 6: Phản biện `sample-agent.diff`, ghi `submission.md` và hoàn tất Git

- **Mục tiêu**: Hoàn thiện phần B (15đ) và phần C (30đ).
- **Phạm vi tệp được sửa**: `submission.md` (TUYỆT ĐỐI KHÔNG sửa `sample-agent.diff`).
- **Cách kiểm chứng**:
  - Điền đủ 3 lỗi của `sample-agent.diff` vào bảng mục 5 của `submission.md` (đoạn mã lỗi, hậu quả + ví dụ dữ liệu mẫu, cách sửa đúng).
  - Ghi kết quả chạy thật (đầu vào + output thực tế) của các ca thành công và ca lỗi mục 4.1, 4.2, 4.3 vào `submission.md`.
  - Chạy `git log --oneline`, `git diff --stat <commit đầu> HEAD`, `git status` và dán vào mục 6 của `submission.md`.
  - Commit lần cuối, kiểm tra `git status` sạch, không có `.env`, `build/`, `.gradle/`, `node_modules/`.
