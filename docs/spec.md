``# Đặc tả nghiệp vụ — LensHub Rental (Đề số 02)

Tài liệu đặc tả chi tiết các yêu cầu nghiệp vụ, trường hợp biên, quy tắc tự quyết và phạm vi không làm cho dự án `lenshub-rental`.

---

## 1. Quy ước nền của hệ thống

- **Ngày hệ thống (`TODAY`)**: Đọc từ `LENSHUB_TODAY` trong `.env` (mặc định `2026-12-21`). Không dùng đồng hồ hệ điều hành (`LocalDate.now()`).
- **Kỳ thuê**: Tính cả ngày bắt đầu (`startDate`) và ngày kết thúc (`endDate`).
  - `days = (endDate - startDate) + 1`.
  - `rentalFee = days * device.dailyRate`.
- **Quy tắc trùng lịch**:
  - Hai đơn của cùng một thiết bị trùng nhau khi có chung ít nhất 1 ngày: `startA <= endB && startB <= endA`.
  - Chỉ các đơn ở trạng thái `RESERVED` hoặc `PICKED_UP` mới giữ thiết bị; các đơn `CANCELLED` và `RETURNED` không giữ thiết bị.
- **Tiền tệ**: Số nguyên VND (`int`), làm tròn đến đồng (`Math.round`).
- **Định dạng lỗi**: `{ "error": "<thông báo>" }` với mã HTTP `400`, `404` hoặc `409`.
- **Định dạng ngày chuẩn**: `YYYY-MM-DD` và phải tồn tại trên lịch (dùng `parseStrictDate`).

---

## 2. Chức năng 4.1 — Sửa lỗi lọc ngày, lọc loại và nhận máy

### 2.1. Lọc danh sách đơn thuê (`GET /api/rentals`)
- **Query params** (tất cả đều tùy chọn, chuỗi rỗng `""` coi như không lọc):
  - `status`: `RESERVED | PICKED_UP | RETURNED | CANCELLED`. Giá trị khác → `400 Bad Request`.
  - `category`: `CAMERA | LENS`. Giá trị khác → `400 Bad Request`.
  - `date`: `YYYY-MM-DD` hợp lệ. Sai định dạng hoặc ngày không có thật (VD `2026-13-01`, `2026-02-30`) → `400 Bad Request` (sửa lỗi 500 hiện tại do `LocalDate.parse` ném `DateTimeParseException` chưa bắt).
- **Logic lọc & sắp xếp**:
  - Danh sách sắp xếp tăng dần theo `id`.
  - Kết hợp đồng thời các bộ lọc `status`, `category` (so sánh `rental.device.category`) và `date`.
  - Điều kiện lọc ngày `D`: `startDate <= D <= endDate`, tức `!rental.startDate.isAfter(D) && !rental.endDate.isBefore(D)` (sửa lỗi hiện tại dùng `endDate.isAfter(D)` làm thiếu đơn kết thúc đúng ngày `D`, VD đơn `#3` và `#6` khi lọc `2026-12-22`).
- **Response `200 OK`**: `{ "rentals": [ ... ] }`.

### 2.2. Nhận máy (`POST /api/rentals/{id}/pickup`)
- **Kiểm tra đầu vào & quy tắc**:
  1. Không tìm thấy đơn `id` → `404 Not Found`.
  2. Trạng thái hiện tại không phải `RESERVED` (`PICKED_UP`, `RETURNED`, `CANCELLED`) → `409 Conflict`.
  3. Ngoài kỳ thuê: chỉ nhận được khi `startDate <= TODAY <= endDate`. Nếu `TODAY < startDate` (VD đơn `#2` có `startDate = 2026-12-24 > 2026-12-21`) hoặc `TODAY > endDate` → `409 Conflict`.
- **Kết quả thành công**:
  - Cập nhật `status = PICKED_UP`, lưu vào MySQL.
  - **Response `200 OK`**: `{ "rental": { ... } }`.

### 2.3. Giao diện React (mục 4.1)
- Bổ sung ô chọn loại thiết bị (`Tất cả loại`, `CAMERA`, `LENS`) trên thanh lọc, kết hợp cùng ô chọn trạng thái và ô chọn ngày.
- Bổ sung nút **Nhận máy** trên từng dòng đơn có trạng thái `RESERVED`. Khi bấm, gọi API `POST /api/rentals/{id}/pickup`, làm mới danh sách và hiển thị banner thành công hoặc thông báo lỗi từ backend (VD lỗi 409 nếu chưa tới ngày nhận).

---

## 3. Chức năng 4.2 — Gia hạn đơn thuê có tính phí và lưu lịch sử

### 3.1. Lưu trữ MySQL (`extension_logs`)
Khai báo JPA `@Entity` `ExtensionLog` ánh xạ bảng `extension_logs` với các cột:
- `id` (`BIGINT AUTO_INCREMENT PRIMARY KEY`)
- `rental_id` (`BIGINT NOT NULL`) — liên kết tới `rentals.id`
- `old_end_date` (`DATE NOT NULL`) — ngày kết thúc trước khi gia hạn
- `new_end_date` (`DATE NOT NULL`) — ngày kết thúc mới sau khi gia hạn
- `added_days` (`INT NOT NULL`) — số ngày thêm (`new_end_date - old_end_date`)
- `fee` (`INT NOT NULL`) — phí gia hạn của riêng lần này (VND)
- `created_at` (`DATE NOT NULL`) — ngày thực hiện (`TODAY`)

### 3.2. API xem chi tiết và lịch sử gia hạn (`GET /api/rentals/{id}`)
- Không tìm thấy đơn `id` → `404 Not Found`.
- **Response `200 OK`**: `{ "rental": { ... }, "history": [ ... ] }` (danh sách `ExtensionLog` của `rentalId`, sắp xếp tăng dần theo `id`).

### 3.3. API gia hạn (`POST /api/rentals/{id}/extend`)
- **Request Body**: `{ "newEndDate": "YYYY-MM-DD" }`.
- **Thứ tự kiểm tra và các trường hợp biên**:
  1. Kiểm tra `id`: không tồn tại → `404 Not Found`.
  2. Kiểm tra `newEndDate`: nếu body null hoặc `newEndDate` null/rỗng/sai định dạng `YYYY-MM-DD`/không phải ngày lịch hợp lệ → `400 Bad Request`.
  3. Trạng thái đơn: chỉ gia hạn được đơn `RESERVED` hoặc `PICKED_UP`. Nếu `RETURNED` hoặc `CANCELLED` → `409 Conflict`.
  4. Đơn quá hạn: nếu `rental.endDate < TODAY` (VD đơn `#10` kết thúc `2026-12-19`, đơn `#11` kết thúc `2026-12-16`) → không cho gia hạn → `409 Conflict`.
  5. Giới hạn số lần gia hạn: nếu `rental.extensionCount >= 2` (VD đơn `#9` đã gia hạn 2 lần) → `409 Conflict`.
  6. Ngày trả mới hợp lệ so với ngày cũ: phải sau `oldEndDate` (`newEndDate.isAfter(oldEndDate)`). Nếu `newEndDate <= oldEndDate` → `400 Bad Request`.
  7. Số ngày thêm mỗi lần: `addedDays = ChronoUnit.DAYS.between(oldEndDate, newEndDate)`. Nếu `addedDays > 7` → `400 Bad Request`.
  8. Kiểm tra trùng lịch trên khoảng ngày thêm `[oldEndDate + 1, newEndDate]` (tính cả hai đầu):
     - Chỉ xét các đơn khác (`other.id != rental.id`) cùng `device.id` và có `status` là `RESERVED` hoặc `PICKED_UP` (`CANCELLED`, `RETURNED` không chặn).
     - Trùng khi `!other.startDate.isAfter(newEndDate) && !other.endDate.isBefore(oldEndDate.plusDays(1))` (tương đương `periodsOverlap(oldEndDate.plusDays(1), newEndDate, other.startDate, other.endDate)`).
     - **Trường hợp biên quan trọng**: Nếu đơn khác bắt đầu đúng ngày `newEndDate` (`other.startDate == newEndDate`, VD đơn `#7` kết thúc `2026-12-23` gia hạn lên `2026-12-24` khi đơn `#8` bắt đầu `2026-12-24`), vẫn tính là trùng lịch → `409 Conflict`.
- **Công thức tính phí gia hạn (tính riêng cho lần gia hạn hiện tại)**:
  - `fullDays = Math.min(addedDays, 3)` (ngày thêm thứ 1 đến thứ 3: 100% giá ngày).
  - `discountedDays = Math.max(0, addedDays - 3)` (từ ngày thêm thứ 4 trở đi: 80% giá ngày).
  - `fee = fullDays * dailyRate + (int) Math.round(discountedDays * dailyRate * 0.8)`.
  - Ví dụ kiểm chứng: `dailyRate = 300.000`, `addedDays = 5` → `3 * 300.000 + (int) Math.round(2 * 300.000 * 0.8) = 900.000 + 480.000 = 1.380.000`.
- **Cập nhật DB (`@Transactional`)**:
  - `rental.endDate = newEndDate`.
  - `rental.extensionCount = rental.extensionCount + 1`.
  - `rental.extensionFee = rental.extensionFee + fee`.
  - Lưu bản ghi mới vào `extension_logs`.
- **Response `200 OK`**: `{ "rental": { ... }, "fee": <int>, "history": [ ... ] }`.

### 3.4. Giao diện React (mục 4.2)
- Thêm nút **Gia hạn** cho các đơn `RESERVED` / `PICKED_UP` để mở khu vực/hộp nhập `newEndDate` và xác nhận gia hạn; sau khi thành công hiển thị banner kèm `fee` vừa tính và cập nhật bảng + lịch sử.
- Thêm nút **Lịch sử** trên mỗi đơn (hoặc bảng lịch sử khi chọn đơn) để gọi `GET /api/rentals/{id}` và hiển thị các lần gia hạn (`oldEndDate`, `newEndDate`, `addedDays`, `fee`, `createdAt`). Tải lại trang vẫn xem lại được từ MySQL.

---

## 4. Chức năng 4.3 — Trả máy, quyết toán tiền cọc, quy tắc tự quyết và báo cáo

### 4.1. Trả máy và quyết toán (`POST /api/rentals/{id}/return`)
- **Request Body**: `{ "damageFee": <số nguyên >= 0, không bắt buộc> }` (nếu không gửi body hoặc `damageFee` là `null` / chuỗi rỗng → mặc định `0`).
- **Kiểm tra đầu vào & quy tắc**:
  1. Kiểm tra `damageFee`: phải là số nguyên `>= 0`. Nếu là số âm, số thập phân (VD `100.5`), chuỗi không phải số (VD `"abc"`), boolean, mảng/object → `400 Bad Request`.
  2. Tìm đơn `id`: không tồn tại → `404 Not Found`.
  3. Kiểm tra trạng thái: chỉ đơn `PICKED_UP` mới được trả; nếu `RESERVED`, `RETURNED` hoặc `CANCELLED` → `409 Conflict`.
- **Tính phí trễ (`lateFee`)**:
  - `lateDays = Math.max(0, (int) ChronoUnit.DAYS.between(rental.endDate, TODAY))`.
  - Nếu `lateDays == 0` → `lateFee = 0`.
  - Nếu `lateDays > 0`:
    - `firstTwoDays = Math.min(lateDays, 2)` (ngày trễ thứ 1 và 2: 50% giá ngày).
    - `extraLateDays = Math.max(0, lateDays - 2)` (từ ngày trễ thứ 3: 100% giá ngày).
    - `rawLateFee = (int) Math.round(firstTwoDays * dailyRate * 0.5) + extraLateDays * dailyRate`.
    - Trần bằng tiền cọc của đơn: `lateFee = Math.min(rawLateFee, rental.deposit)`.
- **Quyết toán tiền cọc**:
  - `totalCharge = lateFee + damageFee`.
  - `refundAmount = Math.max(rental.deposit - totalCharge, 0)`.
  - `extraCharge = Math.max(totalCharge - rental.deposit, 0)`.
- **Lưu trạng thái sau khi trả**:
  - `rental.lateFee = lateFee`, `rental.damageFee = damageFee`, `rental.refundAmount = refundAmount`, `rental.extraCharge = extraCharge`.
  - `rental.status = RentalStatus.RETURNED`.
  - `rental.returnedDate = TODAY`.
  - **Response `200 OK`**: `{ "rental": { ... } }`.
  - Sau khi `RETURNED`, mọi thao tác `POST /api/rentals/{id}/pickup` hoặc `POST /api/rentals/{id}/extend` đều trả về `409 Conflict`.

### 4.2. Quy tắc nghiệp vụ tự quyết — Khách trả máy sớm (`TODAY < endDate`)
- **Câu hỏi nghiệp vụ**: Khi khách hàng đang ở trạng thái `PICKED_UP` mang thiết bị đến trả sớm trước ngày kết thúc hợp đồng (`TODAY < endDate`), cửa hàng có hoàn lại tiền thuê của những ngày chưa sử dụng hay không, và cách tính tiền trả sớm như thế nào?
- **Quyết định**: **Không hoàn tiền thuê đối với những ngày chưa sử dụng**.
  - Giữ nguyên `rentalFee` và `extensionFee` của đơn.
  - Vì `TODAY < endDate`, số ngày trễ `lateDays = 0` nên `lateFee = 0`.
  - Tiền cọc (`deposit`) được quyết toán với `damageFee` như bình thường: `refundAmount = max(deposit - damageFee, 0)`, `extraCharge = max(damageFee - deposit, 0)`.
  - Đơn chuyển sang `RETURNED` và ghi `returnedDate = TODAY`, giải phóng thiết bị cho các đơn đặt mới sau này (nhưng không hoàn phí thuê cũ).
- **Lý do**: Thiết bị đã được khóa lịch phục vụ riêng cho đơn hàng trong suốt kỳ thuê đã xác nhận (`startDate` đến `endDate`), làm phát sinh chi phí cơ hội do cửa hàng không thể cho khách khác đặt trùng khoảng thời gian đó trước thời điểm khách trả. Quy tắc này giữ nguyên giá trị hợp đồng đã ký và tránh phức tạp/tranh cãi khi tính lại bậc giá.
- **Ca kiểm chứng (Test case)**:
  - Với `TODAY = 2026-12-21`, chọn đơn `#7` (thiết bị `#6 Sigma 35mm Art`, `dailyRate = 100.000`, `deposit = 400.000`, `startDate = 2026-12-18`, `endDate = 2026-12-23`, `rentalFee = 600.000`, `status = PICKED_UP`).
  - Gọi `POST /api/rentals/7/return` với `{ "damageFee": 0 }` (trả sớm 2 ngày).
  - Kết quả mong đợi: `200 OK`, `status = "RETURNED"`, `returnedDate = "2026-12-21"`, `rentalFee = 600000` (giữ nguyên, không hoàn tiền 2 ngày còn lại), `lateFee = 0`, `damageFee = 0`, `refundAmount = 400000`, `extraCharge = 0`.

### 4.3. Báo cáo trả máy (`GET /api/rentals/report?from=YYYY-MM-DD&to=YYYY-MM-DD`)
- **Kiểm tra tham số**:
  - Thiếu `from` hoặc `to`, chuỗi rỗng, sai định dạng `YYYY-MM-DD`, ngày không có thật, hoặc `from.isAfter(to)` → `400 Bad Request`.
- **Phạm vi dữ liệu báo cáo**:
  - Lọc các đơn có `status == RETURNED`, `returnedDate != null`, và `from <= returnedDate <= to` (tính cả 2 đầu `from` và `to`).
- **Chỉ số trả về (`200 OK`)**:
  - `from`: chuỗi ngày `YYYY-MM-DD`.
  - `to`: chuỗi ngày `YYYY-MM-DD`.
  - `returnedCount`: tổng số đơn thỏa điều kiện.
  - `lateCount`: số đơn trong tập trên có trả trễ (`returnedDate.isAfter(endDate)`).
  - `lateRate`: tỷ lệ trả trễ (%) làm tròn đến số nguyên: nếu `returnedCount == 0` thì `0`; ngược lại `(int) Math.round((lateCount * 100.0) / returnedCount)`.
  - `totalRevenue`: tổng `rentalFee + extensionFee + lateFee + damageFee` của các đơn thỏa điều kiện (`long` hoặc `int`, không bị tràn).

### 4.4. Giao diện React (mục 4.3)
- Thêm nút **Trả máy** trên từng dòng đơn `PICKED_UP`, cho phép nhập `damageFee` (mặc định `0`), gửi `POST /api/rentals/{id}/return`, cập nhật danh sách và hiển thị rõ kết quả quyết toán (`lateFee`, `damageFee`, `refundAmount`, `extraCharge`).
- Hiển thị thêm thông tin quyết toán (`Phí trễ`, `Hư hỏng`, `Hoàn cọc`, `Thu thêm`, `Ngày trả`) trong bảng hoặc cột chi tiết đơn thuê để nhân viên đối chiếu trực tiếp sau khi trả và sau khi tải lại trang.
- Thêm khối **Báo cáo trả máy** gồm 2 ô ngày `Từ ngày`, `Đến ngày`, nút `Xem báo cáo`, hiển thị 4 chỉ số (`Số đơn đã trả`, `Số đơn trả trễ`, `Tỷ lệ trả trễ (%)`, `Tổng doanh thu`) và thông báo lỗi nếu nhập sai.

---

## 5. Phạm vi KHÔNG làm (Out of Scope)

- Không thêm chức năng hủy đơn (`CANCELLED`), sửa thông tin đơn hoặc xóa đơn.
- Không thêm CRUD thiết bị (tạo/sửa/xóa thiết bị).
- Không thêm đăng nhập, phân quyền hay quản lý tài khoản.
- Không sửa tệp `sample-agent.diff`, `database/init.sql`, hoặc `LENSHUB_TODAY` trong `.env`.
- Không thay đổi cấu trúc response hiện có của `GET /api/devices`, `GET /api/health`, `POST /api/rentals`.
``