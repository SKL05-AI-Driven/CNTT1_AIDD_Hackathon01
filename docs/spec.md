# Đặc tả kỹ thuật — BookNest Library (Đề 04)

## 1. Quy ước nền

- **Ngày hệ thống:** `TODAY` đọc từ `BOOKNEST_TODAY` trong `.env` (mặc định `2026-12-22`), truy xuất qua `LoanService.getToday()`.
- **Hạn trả mặc định khi đặt giữ:** `dueDate = borrowDate + 14 ngày`.
- **Trạng thái phiếu:** `RESERVED`, `BORROWED`, `RETURNED`, `CANCELLED`. Phiếu đang giữ gồm `RESERVED` và `BORROWED` (tối đa **3 phiếu**/thành viên).
- **Số ngày trễ:** `lateDays = max(TODAY - dueDate, 0)` (đúng hạn trả → `0` ngày trễ).
- **Công thức phạt trễ dùng chung (`calculateLateFine`):**
  - Nếu `lateDays <= 0`, `dailyFine <= 0`, hoặc `bookPrice <= 0` → `0`.
  - Ngày trễ 1, 2, 3: mỗi ngày `1 × dailyFine`.
  - Từ ngày trễ thứ 4 trở đi: mỗi ngày `2 × dailyFine`.
  - Mỗi lần tính phạt (khi gia hạn hoặc khi trả) có **trần bằng `bookPrice`**: `min(rawFine, bookPrice)`.
- **Định dạng lỗi thống nhất:** `{ "error": "..." }` với HTTP `400`, `404`, hoặc `409`.
- **Tiền:** số nguyên VND. **Điểm thưởng:** số nguyên `>= 0`.

## 2. Thiết kế bảng MySQL mới (`renewal_histories`)

Bảng do JPA entity `com.booknest.model.RenewalHistory` tự động tạo qua `spring.jpa.hibernate.ddl-auto=update` (không chỉnh sửa `database/init.sql`):

| Cột | Kiểu dữ liệu | Ràng buộc | Mô tả |
|---|---|---|---|
| `id` | `BIGINT` | PK, `AUTO_INCREMENT` | Mã bản ghi lịch sử |
| `loan_id` | `BIGINT` | `NOT NULL`, indexed (`idx_renewal_histories_loan_id`) | Mã phiếu mượn được gia hạn |
| `old_due_date` | `DATE` | `NOT NULL` | Hạn trả cũ trước khi gia hạn |
| `new_due_date` | `DATE` | `NOT NULL` | Hạn trả mới sau khi gia hạn |
| `extra_days` | `INT` | `NOT NULL` | Số ngày gia hạn thêm (`1..7`) |
| `fine` | `INT` | `NOT NULL` | Tiền phạt trễ của lần gia hạn này (VND) |
| `renewed_date` | `DATE` | `NOT NULL` | Ngày thực hiện gia hạn (`TODAY`) |

## 3. Đặc tả API

### 3.1. Mục 4.1 — Tìm sách, lọc thành viên & nhận sách

#### `GET /api/loans?status=&keyword=&memberId=`
- Sắp xếp tăng dần theo `id`.
- `status`: tùy chọn; nếu có và khác rỗng phải thuộc `LoanStatus` (sai → `400`).
- `keyword`: tùy chọn; `trim()` và so khớp **không phân biệt chữ hoa/thường** (`Locale.ROOT`) trên `book.title`. Chuỗi chỉ chứa khoảng trắng được coi như không lọc.
- `memberId`: tùy chọn; nếu có và khác rỗng:
  - Phải khớp `^[1-9]\d{0,17}$` (số nguyên dương); sai → `400`.
  - Thành viên phải tồn tại; không tồn tại → `404`.
- Cả 3 bộ lọc kết hợp đồng thời (AND).
- Phản hồi `200`: `{ "loans": [ ... ] }`.

#### `POST /api/loans/{id}/pickup`
- Không tồn tại phiếu `id` → `404`.
- Trạng thái khác `RESERVED` → `409`.
- Chỉ cho phép khi `borrowDate <= TODAY <= borrowDate + 2`. Ngoài khoảng → `409`.
- Khi hợp lệ: chuyển `status = BORROWED`, **giữ nguyên** `borrowDate` và `dueDate`.
- Phản hồi `200`: `{ "loan": { ... } }`.

### 3.2. Mục 4.2 — Gia hạn phiếu mượn & lịch sử

#### `GET /api/loans/{id}` và `GET /api/loans/{id}/renewals`
- Không tồn tại phiếu `id` → `404`.
- Phản hồi `200`: `{ "loan": { ... }, "history": [ ... ] }` (`history` sắp xếp tăng dần theo `id`).

#### `POST /api/loans/{id}/renew`
- Body JSON: `{ "extraDays": <số nguyên 1..7> }`.
  - Kiểm tra chặt qua Jackson `JsonNode`: bắt buộc `isIntegralNumber() && canConvertToInt()` và `1 <= extraDays <= 7`. Thiếu body, thiếu `extraDays`, `null`, `2.5`, `3.0`, `"3"`, `"abc"`, boolean, `< 1`, `> 7` → `400`.
- Thứ tự kiểm tra nghiệp vụ:
  1. Phiếu không tồn tại → `404`.
  2. Trạng thái khác `BORROWED` → `409`.
  3. Quá hạn `> 5` ngày (`TODAY - dueDate >= 6`) → `409`.
  4. `renewalCount >= 2` (lần thứ 3) → `409`.
  5. Tổng `renewedDays` của mọi phiếu `BORROWED` thuộc thành viên đó `+ extraDays > 10` → `409` (bằng đúng `10` vẫn được phép; không tính phiếu `RETURNED`/`CANCELLED`).
- Tính toán (trong `@Transactional`):
  - Lưu biến `oldDueDate = loan.getDueDate()` **trước** khi cập nhật `loan`.
  - `overdueDays = max(TODAY - oldDueDate, 0)`.
  - `fine = calculateLateFine(book.dailyFine, book.price, overdueDays)` (chưa quá hạn → `0`).
  - `newDueDate = (overdueDays > 0 ? TODAY : oldDueDate) + extraDays`.
  - Cập nhật `dueDate = newDueDate`, `renewalCount += 1`, `renewedDays += extraDays`, `renewalFine += fine`.
  - Lưu bản ghi `RenewalHistory(loanId, oldDueDate, newDueDate, extraDays, fine, TODAY)`.
- Phản hồi `200`: `{ "loan": { ... }, "fine": <int>, "history": [ ... ] }`.

### 3.3. Mục 4.3 — Trả sách, điểm thưởng & báo cáo theo thành viên

#### `POST /api/loans/{id}/return`
- Body JSON (không bắt buộc): `{ "condition": "GOOD" | "MINOR_DAMAGE" }`.
  - Body rỗng / `null`, thiếu trường `condition`, hoặc `condition: null` → mặc định `"GOOD"`.
  - `condition` phân biệt hoa/thường chặt; mọi giá trị/kiểu khác (`""`, `"minor_damage"`, `"LOST"`, số, boolean) → `400`.
- Kiểm tra nghiệp vụ:
  1. Phiếu không tồn tại → `404`.
  2. Trạng thái khác `BORROWED` → `409`.
- Tính toán (trong `@Transactional`):
  - `lateDays = max(TODAY - dueDate, 0)`.
  - `lateFine = calculateLateFine(book.dailyFine, book.price, lateDays)` (trần `book.price`).
  - Nếu `condition == "GOOD"`:
    - `damageFee = 0`.
    - `rawDelta`: `lateDays == 0` → `+10`; `1 <= lateDays <= 3` → `0`; `lateDays >= 4` → `-10`.
  - Nếu `condition == "MINOR_DAMAGE"`: áp dụng quy tắc tự quyết ở **Mục 4**.
  - Điểm thành viên chặn đáy ở `0`:
    - `updatedPoints = Math.max(0, currentPoints + rawDelta)`.
    - `pointsChange = updatedPoints - currentPoints`.
  - Cập nhật `loan`: `status = RETURNED`, `lateFine`, `damageFee`, `pointsChange`, `returnCondition = condition`, `returnedDate = TODAY`.
  - Cập nhật `member.points = updatedPoints`.
- Sau khi `RETURNED`, mọi thao tác `pickup`, `renew`, `return` lại trên phiếu đó đều trả `409`.
- Phản hồi `200`: `{ "loan": { ... } }`.

#### `GET /api/reports/members?from=YYYY-MM-DD&to=YYYY-MM-DD`
- Validate chặt cả `from` và `to` bằng `parseStrictDate`: thiếu, sai định dạng, ngày không tồn tại trên lịch (`2026-02-29`, `2026-02-30`, `2026-13-01`), hoặc `from > to` → `400`.
- Chỉ lấy các phiếu `RETURNED` có `from <= returnedDate <= to` (bao gồm cả hai đầu mút).
- Gom nhóm theo thành viên (bỏ qua thành viên có 0 phiếu trả trong khoảng), sắp xếp tăng dần theo `memberId` (không xếp hạng).
- Với mỗi thành viên:
  - `memberId`, `fullName`
  - `returnedCount`: số phiếu đã trả
  - `lateCount`: số phiếu có `returnedDate > dueDate`
  - `totalFine`: tổng `renewalFine + lateFine` (**không cộng `damageFee`**)
- Phản hồi `200`: `{ "from": "...", "to": "...", "items": [ ... ] }`.

---

## 4. Quy tắc nghiệp vụ tự quyết — Xử lý trả sách hỏng nhẹ (`MINOR_DAMAGE`, mục 4.3)

- **Câu hỏi nghiệp vụ:** Khi thành viên trả sách ở tình trạng hỏng nhẹ (`MINOR_DAMAGE`), hệ thống có thu phí hư hỏng (`damageFee`) không, tính như thế nào, ảnh hưởng điểm thưởng (`points` / `pointsChange`) ra sao, có tính vào báo cáo tổng phạt không, và xử lý các trường hợp đặc biệt/ngoại lệ nào?
- **Quyết định:**
  1. **Phí hư hỏng cơ bản (`damageFee`):** Thu **20% giá sách**, tính theo số nguyên VND (làm tròn xuống): `(book.price * 20) / 100`, lưu vào cột `loans.damage_fee`.
  2. **Ngoại lệ 1 — Sàn tối thiểu và trần giá sách:**
     - Nếu `book.price <= 0` → `damageFee = 0`.
     - Nếu `book.price > 0` → áp **sàn tối thiểu `10.000` VND** (đủ chi phí sửa gáy/bọc bìa tối thiểu) nhưng **trần không vượt quá `book.price`** (không thu đắt hơn giá sách mới):
       `damageFee = Math.min(book.price, Math.max(10_000, ((long) book.price * 20) / 100))`.
     - VD: *The Little Prince* giá `45.000` → 20% = `9.000` < `10.000` → thu `10.000`. Sách giá `8.000` trong bộ dữ liệu khác → trần `8.000`.
  3. **Ngoại lệ 2 — Tách bạch với `lateFine` và báo cáo:**
     - `lateFine` tính độc lập theo công thức mục 3 (trần riêng bằng `book.price`).
     - `damageFee` lưu ở cột riêng `loans.damage_fee` và **không cộng vào `totalFine`** của báo cáo theo thành viên (`totalFine = sum(renewalFine + lateFine)`).
  4. **Ngoại lệ 3 — Điểm thưởng lũy tiến và chặn đáy 0:**
     - Trả sách `MINOR_DAMAGE` **không được cộng `+10` điểm** dù trả đúng hạn hoặc trước hạn.
     - Trừ **5 điểm** do làm hỏng sách, cộng dồn với mức trừ trễ hạn:
       - Trễ `0` ngày hoặc `1–3` ngày: mức trừ mục tiêu `-5` điểm.
       - Trễ `>= 4` ngày: mức trừ mục tiêu `-10 + (-5) = -15` điểm.
     - Điểm thành viên luôn chặn đáy ở `0`: `updatedPoints = Math.max(0, currentPoints + rawDelta)`, `pointsChange = updatedPoints - currentPoints`.
     - VD: thành viên đang có `8` điểm bị trừ `-15` → còn `0` điểm (`pointsChange = -8`); thành viên đang `0` điểm → vẫn `0` điểm (`pointsChange = 0`).
  5. **Ngoại lệ 4 — Chuẩn hóa `condition` và tính bất biến sau trả:**
     - Thiếu body hoặc `condition` là `null`/vắng mặt → mặc định `"GOOD"`.
     - Kiểm tra chuỗi phân biệt hoa/thường chặt (`"GOOD"` hoặc `"MINOR_DAMAGE"`), mọi giá trị/kiểu khác → `400`.
     - Sau khi chuyển sang `RETURNED`, phiếu không thể gọi `return`, `renew`, hoặc `pickup` lại (`409`), đồng thời giải phóng ngay 1 suất khỏi giới hạn 3 phiếu đang giữ và khỏi hạn mức 10 ngày gia hạn.
- **Lý do lựa chọn:** Tận dụng đúng cột `damage_fee` có sẵn, tự co giãn theo giá sách (không hardcode số tiền), có sàn bảo đảm chi phí sửa chữa tối thiểu và trần tránh thu quá giá sách, tách bạch báo cáo phạt trễ đúng yêu cầu đề bài, và giữ chính sách điểm thưởng nhất quán, công bằng nhưng không âm.
- **Các ca kiểm chứng:**
  - **Ca 1 (chuẩn 20%, trước hạn):** Phiếu `#5` (sách `#2`, giá `86.000`, hạn `2026-12-24`, TV `#1` có `40` điểm), trả `MINOR_DAMAGE` ngày `2026-12-22` → `lateFine = 0`, `damageFee = 17200`, `pointsChange = -5`, TV `#1` còn `35` điểm.
  - **Ca 2 (sàn `10.000` + trễ ≥ 4 ngày + chạm đáy 0 điểm):** Phiếu `#7` (sách `#6`, giá `45.000`, phạt ngày `3.000`, hạn `2026-12-15`, TV `#5` có `8` điểm), trả `MINOR_DAMAGE` ngày `2026-12-22` (trễ 7 ngày) → `lateFine = 33000`, `damageFee = 10000`, `pointsChange = -8`, TV `#5` còn `0` điểm.
  - **Ca 3 (trần giá sách siêu rẻ):** Unit test sách giá `8.000` → `damageFee = 8000`.
  - **Ca 4 (báo cáo loại trừ `damageFee`):** Báo cáo `2026-12-22..2026-12-22` sau khi trả `#5` (`MINOR_DAMAGE`) → TV `#1` có `totalFine = 0`.

---

## 5. Bảng trường hợp biên (Edge Cases)

| Nhóm | Trường hợp biên | Kỳ vọng |
|---|---|---|
| 4.1 | `keyword = "harry"`, `" Clean Code "` | Không phân biệt hoa/thường, bỏ khoảng trắng hai đầu |
| 4.1 | `keyword = "   "` (chỉ khoảng trắng) | Coi như không tìm, trả toàn bộ theo bộ lọc còn lại |
| 4.1 | `memberId = "0"`, `"-1"`, `"abc"`, `"1.5"`, `" "` | `400 { "error": "..." }` |
| 4.1 | `memberId = "999"` (chưa tồn tại) | `404 { "error": "..." }` |
| 4.1 | Nhận sách đúng `borrowDate` hoặc `borrowDate + 2` | `200`, `BORROWED`, giữ nguyên `borrowDate` & `dueDate` |
| 4.1 | Nhận sách trước `borrowDate` hoặc từ `borrowDate + 3` trở đi | `409` |
| 4.1 | Nhận sách phiếu không phải `RESERVED` / không tồn tại | `409` / `404` |
| 4.2 | `extraDays` là `2.5`, `3.0`, `"3"`, `"abc"`, `0`, `8`, `null`, thiếu body | `400` |
| 4.2 | Quá hạn `0` ngày (trước hạn hoặc đúng hạn `dueDate == TODAY`) | `fine = 0`, `newDueDate = oldDueDate + extraDays` |
| 4.2 | Quá hạn `1..3` ngày | Phạt `1x`/ngày, `newDueDate = TODAY + extraDays` |
| 4.2 | Quá hạn `4..5` ngày | Phạt `3*1x + (d-3)*2x`, trần `bookPrice`, `newDueDate = TODAY + extraDays` |
| 4.2 | Quá hạn `>= 6` ngày | `409` |
| 4.2 | Gia hạn lần 2 vs lần 3 | Lần 2 `200`, lần 3 `409` |
| 4.2 | Tổng `renewedDays` + `extraDays` = `10` vs `11` | `10` → `200`, `11` → `409`; phiếu `RETURNED`/`CANCELLED` không tính |
| 4.2 | Gia hạn phiếu `RESERVED`/`RETURNED`/`CANCELLED` / không tồn tại | `409` / `404` |
| 4.2 | Bản ghi `RenewalHistory` | `oldDueDate` giữ hạn cũ trước cập nhật; không mất khi F5 reload |
| 4.3 | Trả `GOOD` trễ `0` / `1..3` / `>= 4` ngày | Điểm `+10` / `0` / `-10` (chặn đáy `0`, `pointsChange` là thay đổi thực) |
| 4.3 | Phạt trễ vượt giá sách | Trần bằng `bookPrice` (VD: trễ 22 ngày `123000 -> 79000`) |
| 4.3 | `condition` vắng mặt/`null` vs `"minor_damage"`/`"LOST"`/`123` | Mặc định `"GOOD"` vs `400` |
| 4.3 | `pickup`/`renew`/`return` sau khi đã `RETURNED` | `409` |
| 4.3 | Báo cáo `from == to` (1 ngày duy nhất) | Hợp lệ, bao gồm cả 2 đầu mút |
| 4.3 | Báo cáo thiếu `from`/`to`, ngày sai lịch (`2026-02-29`, `2026-02-30`), `from > to` | `400` |
| 4.3 | Báo cáo có thành viên không có phiếu trả hoặc có `damageFee` | Thành viên 0 phiếu bị loại; `totalFine` không cộng `damageFee` |

---

## 6. Phạm vi không làm (Out of Scope)

- Không quản lý số bản sách tồn kho (mỗi đầu sách coi như có nhiều bản).
- Không xây dựng đăng nhập, phân quyền, xác thực người dùng.
- Không thêm chức năng huỷ phiếu, xoá phiếu, hoặc CRUD sách/thành viên.
- Không thêm cột xếp hạng thành viên trong báo cáo.
- Không cộng `damageFee` vào `totalFine` trong báo cáo theo thành viên.
- Không chỉnh sửa `database/init.sql`, `sample-agent.diff`, hay `BOOKNEST_TODAY`.
