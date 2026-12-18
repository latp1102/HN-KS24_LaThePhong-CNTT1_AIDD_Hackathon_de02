# AGENTS.md — Quy ước dự án LensHub Rental (AIDD Hackathon 01 - Đề 02)

Tài liệu này quy định các ràng buộc kỹ thuật và quy trình làm việc bắt buộc cho AI coding agent khi làm việc trên kho mã `lenshub-rental`.

## 1. Cấu trúc kho mã thực tế

```text
starter-kit/
├── AGENTS.md                         # Quy ước dự án cho agent
├── docs/
│   ├── spec.md                       # Đặc tả nghiệp vụ và trường hợp biên
│   └── plan.md                       # Kế hoạch triển khai theo từng bước
├── submission.md                     # Phiếu nộp bài và bằng chứng chạy thật
├── sample-agent.diff                 # Mã mẫu để phản biện (TUYỆT ĐỐI KHÔNG SỬA)
└── lenshub-rental/
    ├── .env                          # Biến môi trường cục bộ (KHÔNG đọc bí mật, KHÔNG commit)
    ├── .env.example                  # Mẫu cấu hình môi trường
    ├── .gitignore                    # Danh sách tệp bỏ qua của Git
    ├── database/init.sql             # Khởi tạo lại DB mẫu (KHÔNG sửa)
    ├── backend/                      # Java 17 + Spring Boot 3.3.5 + JPA + MySQL 8 (cổng 8080)
    └── frontend/                     # React 18 + Vite 5 (cổng 5173, proxy /api -> :8080)
```

## 2. Lệnh chạy và kiểm chứng chuẩn (Windows PowerShell)

- **Nạp lại CSDL mẫu** (chạy tại `starter-kit/lenshub-rental/`, nhớ dừng Backend trước và bật lại sau):
  ```powershell
  Get-Content database/init.sql | mysql -u root -p
  ```
- **Chạy Backend** (chạy tại `starter-kit/lenshub-rental/backend/`):
  ```powershell
  .\gradlew.bat bootRun
  ```
- **Kiểm tra Backend sẵn sàng**:
  ```powershell
  curl.exe -s http://localhost:8080/api/health
  ```
  Kết quả kỳ vọng phải chứa `"ok":true` và `"today":"2026-12-21"`.
- **Chạy Frontend dev** (chạy tại `starter-kit/lenshub-rental/frontend/`):
  ```powershell
  npm install
  npm run dev
  ```
- **Build kiểm tra Frontend** (chạy tại `starter-kit/lenshub-rental/frontend/`):
  ```powershell
  npm run build
  ```

## 3. Quy ước kỹ thuật bắt buộc (kiểm chứng được)

1. **Không viết cứng dữ liệu mẫu (No Hardcoding)**:
   - Tuyệt đối không hardcode `deviceId`, `rentalId`, ngày tháng, `dailyRate`, `deposit`, hoặc kết quả tính toán theo dữ liệu trong `database/init.sql`.
   - Mọi logic phải tính toán động từ bản ghi đọc trong MySQL và giá trị `lenshub.today`.
2. **Ngày hệ thống (`TODAY`) & Quy tắc kỳ thuê / trùng lịch nền**:
   - `TODAY` đọc từ biến môi trường `LENSHUB_TODAY` qua cấu hình `@Value("${lenshub.today:2026-12-21}")` (`RentalService.getToday()`). Tuyệt đối không dùng `LocalDate.now()` cho nghiệp vụ và không sửa `LENSHUB_TODAY` trong `.env`.
   - Kỳ thuê tính cả ngày bắt đầu (`startDate`) và ngày kết thúc (`endDate`): `days = (endDate - startDate) + 1`.
   - Điều kiện trùng lịch chỉ xét các đơn giữ thiết bị ở trạng thái `RESERVED` hoặc `PICKED_UP`; loại trừ các đơn `CANCELLED` và `RETURNED`.
3. **Tương thích `database/init.sql` gốc & ánh xạ `extension_logs`**:
   - Khi chấm bài, giảng viên chạy lại `init.sql` gốc (hoặc bộ dữ liệu khác chỉ tạo bảng `devices` và `rentals`), sau đó chạy Backend bằng `gradlew`.
   - Vì `spring.jpa.hibernate.ddl-auto=update` đang bật trong `application.properties`, bảng lưu lịch sử gia hạn (`extension_logs`) **phải được khai báo bằng JPA `@Entity`** (`ExtensionLog`) để Hibernate tự động tạo bảng khi Backend khởi động mà không cần sửa `init.sql`.
   - Cột `created_at` trong `ExtensionLog` phải dùng kiểu `LocalDate` ánh xạ đúng kiểu `DATE` trong MySQL (`@Column(name = "created_at", nullable = false)`), lưu giá trị `TODAY`.
   - Mọi từ khóa SQL/MySQL (nếu có dùng trong native query hoặc tài liệu SQL) phải viết **chữ thường** (`select`, `from`, `where`, `create table`, ...).
4. **Quy ước đặt tên**:
   - Mọi tên tệp, lớp, DTO, phương thức, biến, bảng và cột mới phải đặt bằng tiếng Anh có nghĩa, theo chuẩn Java (`PascalCase` cho lớp, `camelCase` cho biến/hàm) và SQL (`snake_case` cho bảng/cột).
5. **Định dạng lỗi và mã HTTP thống nhất**:
   - Mọi lỗi nghiệp vụ ném `ApiException(HttpStatus, message)` để `GlobalExceptionHandler` trả JSON chuẩn `{"error": "..."}`.
   - `400 Bad Request`: Dữ liệu đầu vào thiếu, sai định dạng ngày (`YYYY-MM-DD`), ngày không có thật, tham số lọc sai enum, số âm hoặc sai kiểu số.
   - `404 Not Found`: Không tìm thấy `Device` hoặc `Rental` theo `id`.
   - `409 Conflict`: Vi phạm chuyển trạng thái, ngoài kỳ thuê, quá hạn gia hạn, vượt quá 2 lần gia hạn, trùng lịch thuê.
6. **Kiểu dữ liệu tiền tệ và độ chính xác tính toán**:
   - **Không tự ý ép toàn bộ các biến/trường tiền sang `int`**: trước khi viết code mới, phải rà soát kiểu dữ liệu hiện có trong Entity (`Device.java`: `dailyRate`, `deposit` là `int`; `Rental.java`: `rentalFee`, `deposit`, `extensionFee`, `lateFee`, `damageFee`, `refundAmount`, `extraCharge` là `int`), DTO, `Repository` và schema MySQL (`database/init.sql`: các cột tiền đang là `INT`).
   - **Tránh tràn số trong phép tính trung gian (`int` overflow)**: trong Java, phép nhân/cộng giữa các `int` (VD `days * dailyRate` hay `rentalFee + extensionFee + lateFee + damageFee`) sẽ bị tràn kiểu `int` **trước khi** gán sang `long` nếu không chuyển kiểu trước phép tính. Luôn ưu tiên dùng `BigDecimal` hoặc ép toán hạng sang `long` / `double` **trước khi thực hiện phép nhân/cộng** (VD `(long) a + b`, `BigDecimal.valueOf(dailyRate)`).
   - **Thống nhất kiểu dữ liệu và kiểm tra giới hạn MySQL `INT`**: giữ nguyên kiểu `INT`/`int` ở các cột/trường đã có để không làm sai lệch schema gốc (`database/init.sql` không được phép sửa); với trường tổng hợp nhiều đơn (như `totalRevenue` trong báo cáo) dùng kiểu `long`. Mọi kết quả tiền trước khi lưu vào cột MySQL `INT` (hoặc nhận từ DTO như `damageFee`) phải kiểm tra không âm và không vượt quá giới hạn `Integer.MAX_VALUE` (`2.147.483.647`), trả `400` nếu đầu vào sai định dạng, số thập phân, âm hoặc tràn số.
   - **Chính xác, không mất phần lẻ trước khi làm tròn**: ưu tiên dùng `BigDecimal` cho phép tính tỷ lệ tiền (`0.8`, `0.5`, tỷ lệ `%`) hoặc tính trên `double` và làm tròn đến đồng bằng `RoundingMode.HALF_UP` / `Math.round(...)` ở bước cuối cùng, không chia/ép kiểu nguyên sớm. Giữ nguyên toàn bộ công thức và quy tắc làm tròn đã chốt trong `docs/spec.md`.
7. **Bảo toàn tính năng hiện có**:
   - Không làm thay đổi hành vi đúng của `GET /api/health`, `GET /api/devices`, `POST /api/rentals` (tạo đơn, tính `rentalFee`, lấy `deposit`, chặn trùng lịch) và không thêm API/luồng ngoài phạm vi `docs/spec.md`.
8. **Tính năng cần thực hiện theo từng bước nhỏ**:
   - Chỉ thực hiện đúng phạm vi của từng task trong `docs/plan.md`, kiểm chứng bằng chạy thật (`curl.exe` + giao diện React) trước khi chuyển sang bước tiếp theo.

## 4. Phạm vi không được phép sửa hoặc vi phạm

- **KHÔNG sửa** `sample-agent.diff`.
- **KHÔNG sửa** `lenshub-rental/database/init.sql`.
- **KHÔNG đọc/tiết lộ** mật khẩu trong `lenshub-rental/.env` và **KHÔNG commit** `.env`.
- **KHÔNG thêm** thư viện/dependency bên ngoài vào `build.gradle` hay `package.json` khi không cần thiết.
- **KHÔNG commit** thư mục sinh ra như `backend/build/`, `backend/.gradle/`, `frontend/node_modules/`, `frontend/dist/`.
- **KHÔNG tự ý `git commit`, `git push`, `git reset` hay `git rebase`** — sinh viên tự kiểm tra `git status` và thực hiện commit theo từng mốc.
