# PHIẾU NỘP BÀI – HACKATHON 01

- **Mã đề:** 02
- **Họ và tên:** Phong
- **Lớp:** CNTT1
- **Link repository GitHub:** https://github.com/latp1102/HN-KS24_LaThePhong-CNTT1_AIDD_Hackathon_de02
- **Hệ điều hành:** Windows
- **Phiên bản Java, Node.js:** Java 17.0.12, Node.js v24.20.0

---

## 1. Tài liệu chuẩn bị trước khi giao việc cho agent (mục 4.5)

Ghi đường dẫn các tệp quy ước dự án, đặc tả và kế hoạch trong repository (giảng viên chấm trực tiếp trên các tệp này). Ghi rõ tệp và mục chứa quyết định của bạn về trường hợp trả máy sớm (mục 4.3):

```text
- Quy ước dự án cho agent: AGENTS.md
- Đặc tả nghiệp vụ và trường hợp biên: docs/spec.md
- Kế hoạch triển khai theo bước: docs/plan.md
- Vị trí quy tắc tự quyết khi khách trả máy sớm (mục 4.3):
  Tệp docs/spec.md -> Mục "4.2. Quy tắc nghiệp vụ tự quyết — Khách trả máy sớm (TODAY < endDate)"
  (Quyết định: Không hoàn tiền thuê đối với những ngày chưa sử dụng; giữ nguyên rentalFee và extensionFee; lateFee = 0; quyết toán deposit với damageFee bình thường).
```

---

## 2. Bằng chứng chạy thật – mục 4.1 (Lọc theo ngày, theo loại, nhận máy)

Ghi đầu vào và kết quả chạy thật: ca thành công và ca lỗi (VD: lọc ngày `2026-12-22`, ngày sai, loại sai, nhận máy chưa tới ngày, nhận máy đơn không tồn tại).

```shell
# Lọc ngày 2026-12-22 (phải gồm các đơn kết thúc đúng ngày 2026-12-22 như #3, #6)
curl.exe -i "http://localhost:8080/api/rentals?date=2026-12-22"

# Lọc ngày sai (2026-13-01) -> 400
curl.exe -i "http://localhost:8080/api/rentals?date=2026-13-01"

# Kết hợp lọc category + status + date
curl.exe -i "http://localhost:8080/api/rentals?category=CAMERA&status=PICKED_UP&date=2026-12-21"

# Lọc category không hợp lệ -> 400
curl.exe -i "http://localhost:8080/api/rentals?category=TRIPOD"

# Nhận máy đơn #2 (chưa tới ngày thuê 2026-12-24) -> 409
curl.exe -i -X POST http://localhost:8080/api/rentals/2/pickup

# Nhận máy đơn #3 (đã PICKED_UP) -> 409
curl.exe -i -X POST http://localhost:8080/api/rentals/3/pickup

# Nhận máy đơn #999 (không tồn tại) -> 404
curl.exe -i -X POST http://localhost:8080/api/rentals/999/pickup

# Nhận máy đơn #1 (RESERVED, 2026-12-21..2026-12-23) -> 200
curl.exe -i -X POST http://localhost:8080/api/rentals/1/pickup
```

```text
1) GET /api/rentals?date=2026-12-22 -> HTTP 200
Trả về đúng 4 đơn gồm id = 1 (2026-12-21..2026-12-23), id = 3 (2026-12-19..2026-12-22), id = 6 (2026-12-20..2026-12-22), id = 7 (2026-12-18..2026-12-23).

2) GET /api/rentals?date=2026-13-01 -> HTTP 400
{"error":"date is not a valid calendar date"}

3) GET /api/rentals?category=CAMERA&status=PICKED_UP&date=2026-12-21 -> HTTP 200
{"rentals":[{"id":3,"device":{"id":3,"name":"Fujifilm X-T5","category":"CAMERA","dailyRate":250000,"deposit":800000},"customerName":"Le Thu Ha","startDate":"2026-12-19","endDate":"2026-12-22","rentalFee":1000000,"deposit":800000,"status":"PICKED_UP","extensionCount":0,"extensionFee":0,"lateFee":0,"damageFee":0,"refundAmount":0,"extraCharge":0,"returnedDate":null}]}

4) GET /api/rentals?category=TRIPOD -> HTTP 400
{"error":"Invalid category filter"}

5) POST /api/rentals/2/pickup -> HTTP 409
{"error":"Pick-up is only allowed during the rental period"}

6) POST /api/rentals/3/pickup -> HTTP 409
{"error":"Only RESERVED rentals can be picked up"}

7) POST /api/rentals/999/pickup -> HTTP 404
{"error":"Rental not found"}

8) POST /api/rentals/1/pickup -> HTTP 200
{"rental":{"id":1,"device":{"id":1,"name":"Canon EOS R6","category":"CAMERA","dailyRate":300000,"deposit":1000000},"customerName":"Nguyen Minh Anh","startDate":"2026-12-21","endDate":"2026-12-23","rentalFee":900000,"deposit":1000000,"status":"PICKED_UP","extensionCount":0,"extensionFee":0,"lateFee":0,"damageFee":0,"refundAmount":0,"extraCharge":0,"returnedDate":null}}
```

---

## 3. Bằng chứng chạy thật – mục 4.2 (Gia hạn và lịch sử)

Ghi các ca: thêm 1–3 ngày, thêm từ 4 ngày, trùng đơn khác của cùng thiết bị, gia hạn lần 3, ngày mới sai, đơn quá hạn, xem lịch sử.

```shell
# Thêm 2 ngày (1-3 ngày): đơn #4 (150.000/ngày) lên 2026-12-27 -> fee = 300.000
curl.exe -i -X POST http://localhost:8080/api/rentals/4/extend -H "Content-Type: application/json" -d "{\"newEndDate\":\"2026-12-27\"}"

# Thêm 5 ngày (>= 4 ngày): đơn #1 (300.000/ngày) lên 2026-12-28 -> fee = 1.380.000
curl.exe -i -X POST http://localhost:8080/api/rentals/1/extend -H "Content-Type: application/json" -d "{\"newEndDate\":\"2026-12-28\"}"

# Trùng đơn khác bắt đầu đúng ngày trả mới: đơn #7 lên 2026-12-24 đụng đơn #8 -> 409
curl.exe -i -X POST http://localhost:8080/api/rentals/7/extend -H "Content-Type: application/json" -d "{\"newEndDate\":\"2026-12-24\"}"

# Đơn CANCELLED (#12) không chặn gia hạn đơn #6 -> 200
curl.exe -i -X POST http://localhost:8080/api/rentals/6/extend -H "Content-Type: application/json" -d "{\"newEndDate\":\"2026-12-24\"}"

# Gia hạn lần 3: đơn #9 (đã extension_count = 2) -> 409
curl.exe -i -X POST http://localhost:8080/api/rentals/9/extend -H "Content-Type: application/json" -d "{\"newEndDate\":\"2026-12-30\"}"

# Đơn quá hạn: đơn #10 (endDate = 2026-12-19 < 2026-12-21) -> 409
curl.exe -i -X POST http://localhost:8080/api/rentals/10/extend -H "Content-Type: application/json" -d "{\"newEndDate\":\"2026-12-22\"}"

# Đơn CANCELLED (#12) và RETURNED (#13) không được gia hạn -> 409
curl.exe -i -X POST http://localhost:8080/api/rentals/12/extend -H "Content-Type: application/json" -d "{\"newEndDate\":\"2026-12-26\"}"
curl.exe -i -X POST http://localhost:8080/api/rentals/13/extend -H "Content-Type: application/json" -d "{\"newEndDate\":\"2026-12-25\"}"

# Ngày mới sai / không sau ngày cũ / quá 7 ngày / đơn không tồn tại
curl.exe -i -X POST http://localhost:8080/api/rentals/4/extend -H "Content-Type: application/json" -d "{\"newEndDate\":\"2026-12-26\"}"
curl.exe -i -X POST http://localhost:8080/api/rentals/4/extend -H "Content-Type: application/json" -d "{\"newEndDate\":\"2027-01-05\"}"
curl.exe -i -X POST http://localhost:8080/api/rentals/4/extend -H "Content-Type: application/json" -d "{\"newEndDate\":\"2026-13-01\"}"
curl.exe -i -X POST http://localhost:8080/api/rentals/999/extend -H "Content-Type: application/json" -d "{\"newEndDate\":\"2026-12-25\"}"

# Xem chi tiết và lịch sử gia hạn lưu trong MySQL (đã kiểm chứng cả khi F5 trên trình duyệt)
curl.exe -i http://localhost:8080/api/rentals/1
```

```text
1) Đơn #4 thêm 2 ngày -> HTTP 200
{"rental":{"id":4,"device":{"id":4,"name":"Canon RF 24-70mm","category":"LENS","dailyRate":150000,"deposit":600000},"customerName":"Pham Gia Huy","startDate":"2026-12-23","endDate":"2026-12-27","rentalFee":450000,"deposit":600000,"status":"RESERVED","extensionCount":1,"extensionFee":300000,"lateFee":0,"damageFee":0,"refundAmount":0,"extraCharge":0,"returnedDate":null},"history":[{"id":1,"rentalId":4,"oldEndDate":"2026-12-25","newEndDate":"2026-12-27","addedDays":2,"fee":300000,"createdAt":"2026-12-21"}],"fee":300000}

2) Đơn #1 thêm 5 ngày -> HTTP 200
{"rental":{"id":1,"device":{"id":1,"name":"Canon EOS R6","category":"CAMERA","dailyRate":300000,"deposit":1000000},"customerName":"Nguyen Minh Anh","startDate":"2026-12-21","endDate":"2026-12-28","rentalFee":900000,"deposit":1000000,"status":"PICKED_UP","extensionCount":1,"extensionFee":1380000,"lateFee":0,"damageFee":0,"refundAmount":0,"extraCharge":0,"returnedDate":null},"history":[{"id":2,"rentalId":1,"oldEndDate":"2026-12-23","newEndDate":"2026-12-28","addedDays":5,"fee":1380000,"createdAt":"2026-12-21"}],"fee":1380000}

3) Đơn #7 trùng đơn #8 ngày 2026-12-24 -> HTTP 409
{"error":"Device is booked by another rental in the extra days"}

4) Đơn #6 gia hạn lên 2026-12-24 qua đơn CANCELLED #12 -> HTTP 200
{"rental":{"id":6,"device":{"id":5,"name":"Sony FE 85mm","category":"LENS","dailyRate":120000,"deposit":500000},"customerName":"Vo Lan Chi","startDate":"2026-12-20","endDate":"2026-12-24","rentalFee":360000,"deposit":500000,"status":"PICKED_UP","extensionCount":1,"extensionFee":240000,"lateFee":0,"damageFee":0,"refundAmount":0,"extraCharge":0,"returnedDate":null},"history":[{"id":3,"rentalId":6,"oldEndDate":"2026-12-22","newEndDate":"2026-12-24","addedDays":2,"fee":240000,"createdAt":"2026-12-21"}],"fee":240000}

5) Đơn #9 lần 3 -> HTTP 409: {"error":"Maximum extension limit (2) reached"}
6) Đơn #10 quá hạn -> HTTP 409: {"error":"Rental is overdue; return it instead of extending"}
7) Đơn #12 (CANCELLED) -> HTTP 409: {"error":"Only RESERVED or PICKED_UP rentals can be extended"}
8) Đơn #13 (RETURNED) -> HTTP 409: {"error":"Only RESERVED or PICKED_UP rentals can be extended"}
9) Ngày mới 2026-12-26 <= 2026-12-27 -> HTTP 400: {"error":"newEndDate must be after the current endDate"}
10) Thêm > 7 ngày (2027-01-05) -> HTTP 400: {"error":"One extension adds at most 7 days"}
11) Ngày sai 2026-13-01 -> HTTP 400: {"error":"newEndDate is not a valid calendar date"}
12) Đơn #999 -> HTTP 404: {"error":"Rental not found"}

13) GET /api/rentals/1 -> HTTP 200
{"rental":{"id":1,"device":{"id":1,"name":"Canon EOS R6","category":"CAMERA","dailyRate":300000,"deposit":1000000},"customerName":"Nguyen Minh Anh","startDate":"2026-12-21","endDate":"2026-12-28","rentalFee":900000,"deposit":1000000,"status":"PICKED_UP","extensionCount":1,"extensionFee":1380000,"lateFee":0,"damageFee":0,"refundAmount":0,"extraCharge":0,"returnedDate":null},"history":[{"id":2,"rentalId":1,"oldEndDate":"2026-12-23","newEndDate":"2026-12-28","addedDays":5,"fee":1380000,"createdAt":"2026-12-21"}]}
```

---

## 4. Bằng chứng chạy thật – mục 4.3 (Trả máy và báo cáo)

Ghi các ca: trả trễ 1–2 ngày, trả trễ từ 3 ngày, phí trễ chạm trần cọc, có phí hư hỏng, phí hư hỏng sai, trả đơn chưa nhận máy, trả sớm (theo quyết định của bạn), báo cáo một khoảng ngày, báo cáo sai tham số.

```shell
# Báo cáo trên dữ liệu mẫu init.sql ban đầu (5 đơn RETURNED #13-#17)
curl.exe -i "http://localhost:8080/api/rentals/report?from=2026-12-01&to=2026-12-21"
curl.exe -i "http://localhost:8080/api/rentals/report?from=2026-11-01&to=2026-11-10"
curl.exe -i "http://localhost:8080/api/rentals/report?from=2026-12-22&to=2026-12-20"
curl.exe -i "http://localhost:8080/api/rentals/report?from=2026-12-01"
curl.exe -i "http://localhost:8080/api/rentals/report?from=2026-13-01&to=2026-12-21"

# Trả trễ 2 ngày: đơn #10 (300.000/ngày, cọc 1.000.000, không truyền damageFee -> 0)
curl.exe -i -X POST http://localhost:8080/api/rentals/10/return -H "Content-Type: application/json" -d "{}"

# Trả trễ 5 ngày chạm trần cọc: đơn #11 (350.000/ngày, cọc 1.200.000, raw = 1.400.000 -> trần 1.200.000)
curl.exe -i -X POST http://localhost:8080/api/rentals/11/return -H "Content-Type: application/json" -d "{\"damageFee\":0}"

# Có phí hư hỏng vượt cọc -> thu thêm extraCharge: đơn #6 (cọc 500.000, damageFee = 600.000)
curl.exe -i -X POST http://localhost:8080/api/rentals/6/return -H "Content-Type: application/json" -d "{\"damageFee\":600000}"

# Trả sớm theo quy tắc tự quyết: đơn #7 (18..23, trả ngày 21) -> giữ rentalFee 600.000, lateFee = 0, hoàn 400.000
curl.exe -i -X POST http://localhost:8080/api/rentals/7/return -H "Content-Type: application/json" -d "{\"damageFee\":0}"

# Sau khi #7 đã RETURNED -> không nhận máy, không gia hạn được (409)
curl.exe -i -X POST http://localhost:8080/api/rentals/7/pickup
curl.exe -i -X POST http://localhost:8080/api/rentals/7/extend -H "Content-Type: application/json" -d "{\"newEndDate\":\"2026-12-24\"}"

# Trả đơn chưa nhận máy (#4 RESERVED -> 409), damageFee sai (-1, "abc", 12.5 -> 400), không tồn tại (#999 -> 404)
curl.exe -i -X POST http://localhost:8080/api/rentals/4/return -H "Content-Type: application/json" -d "{\"damageFee\":0}"
curl.exe -i -X POST http://localhost:8080/api/rentals/1/return -H "Content-Type: application/json" -d "{\"damageFee\":-1}"
curl.exe -i -X POST http://localhost:8080/api/rentals/1/return -H "Content-Type: application/json" -d "{\"damageFee\":\"abc\"}"
curl.exe -i -X POST http://localhost:8080/api/rentals/1/return -H "Content-Type: application/json" -d "{\"damageFee\":12.5}"
curl.exe -i -X POST http://localhost:8080/api/rentals/999/return -H "Content-Type: application/json" -d "{\"damageFee\":0}"

# Báo cáo sau khi trả thêm #10, #11, #6, #7
curl.exe -i "http://localhost:8080/api/rentals/report?from=2026-12-01&to=2026-12-21"
```

```text
1) Báo cáo init.sql ban đầu (2026-12-01 .. 2026-12-21) -> HTTP 200
{"lateCount":3,"from":"2026-12-01","to":"2026-12-21","returnedCount":5,"totalRevenue":4280000,"lateRate":60}

2) Báo cáo khoảng trống (2026-11-01 .. 2026-11-10) -> HTTP 200
{"lateCount":0,"from":"2026-11-01","to":"2026-11-10","returnedCount":0,"totalRevenue":0,"lateRate":0}

3) Báo cáo sai tham số:
- from > to (2026-12-22 .. 2026-12-20) -> HTTP 400: {"error":"from must not be after to"}
- thiếu to -> HTTP 400: {"error":"to must be a valid YYYY-MM-DD date"}
- ngày sai 2026-13-01 -> HTTP 400: {"error":"from is not a valid calendar date"}

4) Trả trễ 2 ngày (#10) -> HTTP 200
{"rental":{"id":10,"device":{"id":1,"name":"Canon EOS R6","category":"CAMERA","dailyRate":300000,"deposit":1000000},"customerName":"Ngo Bao Chau","startDate":"2026-12-16","endDate":"2026-12-19","rentalFee":1200000,"deposit":1000000,"status":"RETURNED","extensionCount":0,"extensionFee":0,"lateFee":300000,"damageFee":0,"refundAmount":700000,"extraCharge":0,"returnedDate":"2026-12-21"}}

5) Trả trễ 5 ngày chạm trần cọc (#11) -> HTTP 200
{"rental":{"id":11,"device":{"id":2,"name":"Sony A7 IV","category":"CAMERA","dailyRate":350000,"deposit":1200000},"customerName":"Ly Hoang Yen","startDate":"2026-12-12","endDate":"2026-12-16","rentalFee":1750000,"deposit":1200000,"status":"RETURNED","extensionCount":0,"extensionFee":0,"lateFee":1200000,"damageFee":0,"refundAmount":0,"extraCharge":0,"returnedDate":"2026-12-21"}}

6) Có damageFee 600.000 vượt cọc 500.000 (#6) -> HTTP 200
{"rental":{"id":6,"device":{"id":5,"name":"Sony FE 85mm","category":"LENS","dailyRate":120000,"deposit":500000},"customerName":"Vo Lan Chi","startDate":"2026-12-20","endDate":"2026-12-24","rentalFee":360000,"deposit":500000,"status":"RETURNED","extensionCount":1,"extensionFee":240000,"lateFee":0,"damageFee":600000,"refundAmount":0,"extraCharge":100000,"returnedDate":"2026-12-21"}}

7) Trả sớm (#7) -> HTTP 200
{"rental":{"id":7,"device":{"id":6,"name":"Sigma 35mm Art","category":"LENS","dailyRate":100000,"deposit":400000},"customerName":"Hoang Duc Anh","startDate":"2026-12-18","endDate":"2026-12-23","rentalFee":600000,"deposit":400000,"status":"RETURNED","extensionCount":0,"extensionFee":0,"lateFee":0,"damageFee":0,"refundAmount":400000,"extraCharge":0,"returnedDate":"2026-12-21"}}

8) Chặn sau khi #7 RETURNED:
- POST /api/rentals/7/pickup -> HTTP 409: {"error":"Only RESERVED rentals can be picked up"}
- POST /api/rentals/7/extend -> HTTP 409: {"error":"Only RESERVED or PICKED_UP rentals can be extended"}

9) Trả đơn #4 đang RESERVED -> HTTP 409: {"error":"Only PICKED_UP rentals can be returned"}
10) damageFee = -1 -> HTTP 400: {"error":"damageFee must be between 0 and 2147483647"}
11) damageFee = "abc" -> HTTP 400: {"error":"damageFee must be a non-negative integer"}
12) damageFee = 12.5 -> HTTP 400: {"error":"damageFee must be a non-negative integer"}
13) Đơn #999 -> HTTP 404: {"error":"Rental not found"}

14) Báo cáo sau khi trả thêm #10, #11, #6, #7 -> HTTP 200
{"lateCount":5,"from":"2026-12-01","to":"2026-12-21","returnedCount":9,"totalRevenue":10530000,"lateRate":56}
```

---

## 5. Phản biện mã agent – mục 4.4 (`sample-agent.diff`)

| STT | Đoạn mã lỗi | Hậu quả khi chạy thật (ví dụ bằng dữ liệu mẫu) | Cách sửa đúng |
|---|---|---|---|
| 1 | `RentalService.java` (dòng 294 trong `sample-agent.diff`): `if (rental.getExtensionCount() > MAX_EXTENSION_COUNT)` (với `MAX_EXTENSION_COUNT = 2`) | Dùng dấu `>` thay vì `>=` khiến đơn đã gia hạn đủ 2 lần vẫn được gia hạn thêm **lần thứ 3** thay vì trả `409`. **Ví dụ dữ liệu mẫu:** Đơn `#9` (`Dang Quang Vinh`, `Fujifilm X-T5`, `2026-12-26..2026-12-29`, `extension_count = 2`) khi gọi gia hạn lên `2026-12-30` sẽ đi qua điều kiện `2 > 2` (`false`), tăng `extension_count` thành `3` và trả `200 OK` thay vì `409 Conflict`. | Đổi điều kiện thành `if (rental.getExtensionCount() >= MAX_EXTENSION_COUNT)` để chặn ngay khi `extensionCount` đạt `2`. |
| 2 | `RentalService.java` (dòng 299 trong `sample-agent.diff`): `.anyMatch(other -> other.getStartDate().isBefore(newEndDate) && other.getEndDate().isAfter(oldEndDate))` | So sánh `isBefore(newEndDate)` (không bao gồm dấu bằng) nên bỏ sót trường hợp đơn khác của cùng thiết bị bắt đầu **đúng vào ngày kết thúc mới `newEndDate`** (trong khi kỳ thuê tính cả ngày đầu và ngày cuối). **Ví dụ dữ liệu mẫu:** Đơn `#7` (`Sigma 35mm Art`, `device 6`, `2026-12-18..2026-12-23`, `PICKED_UP`) gia hạn lên `2026-12-24` bị trùng với đơn `#8` (`device 6`, `2026-12-24..2026-12-25`, `RESERVED`) ở ngày `2026-12-24`. Biểu thức `"2026-12-24".isBefore("2026-12-24")` trả `false`, nên hệ thống cho phép gia hạn (`200 OK`) thay vì chặn `409 Conflict`. | Kiểm tra trùng lịch bao gồm cả 2 đầu trên khoảng ngày gia hạn `[oldEndDate.plusDays(1), newEndDate]` bằng hàm `periodsOverlap(oldEndDate.plusDays(1), newEndDate, other.getStartDate(), other.getEndDate())`, tức `!other.getStartDate().isAfter(newEndDate) && !other.getEndDate().isBefore(oldEndDate.plusDays(1))`. |
| 3 | `RentalService.java` (dòng 305–307 trong `sample-agent.diff`): `int fee = addedDays <= FULL_PRICE_ADDED_DAYS ? dailyRate * addedDays : (int) Math.round(dailyRate * 0.8 * addedDays);` | Khi `addedDays > 3`, đoạn mã áp dụng mức giảm 80% cho **toàn bộ** `addedDays` ngày thêm thay vì chỉ từ ngày thứ 4 trở đi (3 ngày đầu vẫn phải tính 100%). **Ví dụ dữ liệu mẫu:** Đơn `#1` (`Canon EOS R6`, `dailyRate = 300.000`, `endDate = 2026-12-23`) gia hạn thêm 5 ngày lên `2026-12-28`. Code lỗi tính `300.000 * 0.8 * 5 = 1.200.000 VND`, hụt `180.000 VND` so với công thức đúng `3 * 300.000 + 2 * 240.000 = 1.380.000 VND`. | Tách riêng 3 ngày đầu (`fullDays = Math.min(addedDays, 3)`) tính 100% và các ngày từ thứ 4 (`discountedDays = Math.max(0, addedDays - 3)`) tính 80%: dùng `BigDecimal` tính `fullDays * dailyRate + round(discountedDays * dailyRate * 0.8)`. |

---

## 6. Git, phạm vi sửa và build (mục 4.5)

Dán kết quả `git log --oneline`, `git diff --stat <commit đầu> HEAD`, `git status` và `npm run build` (trong `frontend/`). Ghi 1–2 câu nhận xét: có tệp nào bị sửa ngoài phạm vi không.

```text
--- git log --oneline (trước commit hoàn thiện submission.md cuối cùng) ---
10ed9f5 feat(frontend): implement category filter, pickup, extension, return, and report UI
6ddbfa7 feat(backend): implement filtering, pickup, extension, return, and report APIs
06e0e5f docs: add project instructions and plan
f911c88 chore: add original starter-kit

--- git diff --stat f911c88 HEAD (và kiểm tra submission.md ở commit cuối) ---
 AGENTS.md                                          |  87 ++++
 docs/plan.md                                       | 155 +++++++
 docs/spec.md                                       | 165 +++++++
 .../com/lenshub/controller/RentalController.java   |  36 +-
 .../java/com/lenshub/dto/ExtendRentalRequest.java  |   8 +
 .../java/com/lenshub/dto/ReturnRentalRequest.java  |  10 +
 .../main/java/com/lenshub/model/ExtensionLog.java  |  56 +++
 .../lenshub/repository/ExtensionLogRepository.java |   9 +
 .../java/com/lenshub/service/RentalService.java    | 253 +++++++++-
 .../com/lenshub/service/RentalServiceTest.java     | 212 +++++++++
 lenshub-rental/frontend/src/App.jsx                | 508 +++++++++++++++++++--
 lenshub-rental/frontend/src/api/rentalsApi.js      |  43 +-
 lenshub-rental/frontend/src/styles.css             |  81 +++-
 13 files changed, 1579 insertions(+), 44 deletions(-)
(Commit cuối cùng bổ sung cập nhật submission.md, không sửa bất kỳ tệp code hay cấu hình nào khác.)

--- git status (sau khi commit hoàn tất) ---
On branch master
nothing to commit, working tree clean

--- npm run build (trong lenshub-rental/frontend/) ---
> lenshub-frontend@1.0.0 build
> vite build

vite v5.4.21 building for production...
transforming...
✓ 32 modules transformed.
rendering chunks...
computing gzip size...
dist/index.html                   0.42 kB │ gzip:  0.29 kB
dist/assets/index-DDg7Ml1d.css    1.97 kB │ gzip:  0.78 kB
dist/assets/index-Ce2j-PV1.js   155.17 kB │ gzip: 49.42 kB
✓ built in 608ms

Nhận xét phạm vi sửa: Tất cả các thay đổi chỉ nằm đúng trong tài liệu chuẩn bị (AGENTS.md, docs/), Backend (controller, dto, model, repository, service, test), Frontend (src/) và submission.md. Không có tệp nào bị sửa ngoài phạm vi; sample-agent.diff, database/init.sql và .env được giữ nguyên và .env, backend/build/, backend/.gradle/, frontend/node_modules/ đều không bị commit lên Git.
```
