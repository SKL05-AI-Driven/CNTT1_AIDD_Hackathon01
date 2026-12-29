# AGENTS.md — Quy ước dự án BookNest Library (Đề 04)

Tài liệu này quy định các nguyên tắc bắt buộc khi triển khai và kiểm chứng mã nguồn trong repository `CNTT1_AIDD_Hackathon01`.

## 1. Cấu trúc kho mã

```text
starter-kit/
├── AGENTS.md                        # Quy ước dự án cho agent
├── docs/
│   ├── spec.md                      # Đặc tả API, bảng MySQL, trường hợp biên, quy tắc MINOR_DAMAGE
│   └── plan.md                      # Kế hoạch chia bước và cách kiểm chứng từng bước
├── submission.md                    # Phiếu nộp bài & bằng chứng chạy thật
├── sample-agent.diff                # CHỈ ĐỌC — không được sửa (phục vụ mục 4.4)
└── booknest-library/
    ├── .env                         # KHÔNG commit (chứa DB_PASSWORD cục bộ)
    ├── .env.example
    ├── .gitignore
    ├── database/init.sql            # CHỈ ĐỌC — không được sửa (giảng viên chạy bản gốc)
    ├── backend/                     # Spring Boot 3.3.5 + JPA + MySQL 8 (cổng 8080)
    └── frontend/                    # React 18 + Vite 5 (cổng 5173, proxy /api -> 8080)
```

## 2. Tệp bất biến (Cấm sửa đổi)

- `sample-agent.diff` — chỉ đọc để phân tích 3 lỗi ở mục 4.4.
- `booknest-library/database/init.sql` — tuyệt đối giữ nguyên; bảng mới phải do JPA Hibernate (`spring.jpa.hibernate.ddl-auto=update`) tự động tạo khi Backend khởi động sau `init.sql`.
- `BOOKNEST_TODAY=2026-12-22` trong `booknest-library/.env` — không thay đổi ngày hệ thống.
- `booknest-library/backend/build.gradle` — giữ nguyên dependency sẵn có (`spring-boot-starter-test` đã được khai báo).

## 3. Quy ước đặt tên & kiến trúc

- **Tiếng Anh có nghĩa** cho mọi tên tệp, lớp, hàm, biến, bảng và cột mới:
  - SQL/Database: `snake_case` (VD: bảng `renewal_histories`, cột `old_due_date`, `new_due_date`, `extra_days`, `renewed_date`).
  - Java / JSON / JavaScript: `camelCase` cho biến, hàm, trường JSON; `PascalCase` cho lớp/component.
- **Không hardcode dữ liệu mẫu:** tuyệt đối không viết cứng ID sách, ID thành viên, ngày mượn/trả, giá sách hay điểm thưởng từ `init.sql`. Mọi logic và giao diện phải chạy đúng trên bộ dữ liệu chấm khác `init.sql`.
- **Giao diện người dùng** giữ ngôn ngữ tiếng Việt nhất quán, tuân thủ semantic HTML (`<button>`, `<label>`, `<select>`, `<dialog>`/`role="dialog"`), `focus-visible`, tương phản rõ, bảng có `overflow-x: auto` và `tabular-nums` cho ngày/tiền/số lượng.

## 4. Quy ước nghiệp vụ & API

- Mọi lỗi trả về định dạng JSON thống nhất: `{ "error": "..." }` thông qua `ApiException` và `GlobalExceptionHandler`:
  - `400 Bad Request`: dữ liệu đầu vào sai, thiếu trường bắt buộc, sai kiểu/định dạng, ngày không tồn tại trên lịch, `from > to`.
  - `404 Not Found`: không tìm thấy phiếu mượn hoặc thành viên.
  - `409 Conflict`: vi phạm trạng thái hoặc quy tắc nghiệp vụ (quá hạn > 5 ngày, lần gia hạn thứ 3, vượt hạn mức 10 ngày gia hạn, nhận sách sai khung 3 ngày, trả/gia hạn/nhận sách khi trạng thái không hợp lệ).
- Tiền là **số nguyên VND** (`int`, tránh floating-point). Điểm thưởng là **số nguyên không âm** (`>= 0`).
- Ngày hệ thống luôn đọc qua `LoanService.getToday()` (từ `booknest.today` / `BOOKNEST_TODAY`). Không gọi `LocalDate.now()`.
- Sử dụng `@Transactional` cho mọi thao tác cập nhật nhiều bảng hoặc nhiều bản ghi (`renewLoan`, `returnLoan`).
- Tách riêng hàm thuần `calculateLateFine(...)` và `calculateMinorDamageFee(...)` để tái sử dụng giữa gia hạn/trả sách và dễ kiểm thử đơn vị.

## 5. Lệnh kiểm chứng bắt buộc (Windows PowerShell)

Trên máy phát triển có JDK 25 mặc định (không tương thích Gradle 8.10.2), vì vậy **luôn đặt `JAVA_HOME` sang JDK 21 trước khi chạy `gradlew`**:

```powershell
# Backend unit & MockMvc tests
$env:JAVA_HOME = "C:\Program Files\Java\jdk-21.0.10"
$env:PATH = "$env:JAVA_HOME\bin;$env:PATH"
Set-Location booknest-library\backend
.\gradlew.bat test

# Chạy Backend (sau khi MySQL 8 đang chạy và đã nạp init.sql)
.\gradlew.bat bootRun

# Build Frontend (chạy trong booknest-library/frontend)
npm run build
```

## 6. An toàn Git & Bằng chứng trung thực

- **Cấm commit:** `.env`, `backend/build/`, `backend/.gradle/`, `frontend/node_modules/`, `frontend/dist/`, `.agent-state/`.
- Trước mỗi commit, kiểm tra:
  `git ls-files | Select-String -Pattern '(^|/)\.env$|node_modules/|backend/build/|backend/\.gradle/|frontend/dist/|\.agent-state/'`
  (phải không trả về dòng nào).
- Kiểm tra `git diff --stat` sau mỗi bước để đảm bảo không sửa lan ra ngoài phạm vi.
- **Không bịa bằng chứng:** mọi lệnh và kết quả ghi vào `submission.md` phải sao chép từ lần chạy thật.
