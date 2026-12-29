# PHIẾU NỘP BÀI – HACKATHON 01

- **Mã đề:** 04
- **Họ và tên:** Trần Đức Anh
- **Lớp:** CNTT1
- **Link repository GitHub:** https://github.com/SKL05-AI-Driven/CNTT1_AIDD_Hackathon01
- **Hệ điều hành:** Windows 11
- **Phiên bản Java, Node.js:** Java 21 (JDK 21.0.10, Gradle toolchain Java 17.0.18), Node.js v22.14.0

---

## 1. Tài liệu chuẩn bị trước khi giao việc cho agent (mục 4.5)

Các tệp quy ước, đặc tả và kế hoạch được tạo và commit riêng (`3f80051`) trước khi chỉnh sửa mã nguồn sản phẩm:

```text
- AGENTS.md          : Quy ước dự án cho agent (tên tiếng Anh, lỗi 400/404/409, tệp bất biến, lệnh kiểm chứng JDK 21, an toàn Git)
- docs/spec.md       : Đặc tả API đầy đủ, bảng MySQL renewal_histories, bảng trường hợp biên (Mục 5) và phạm vi không làm (Mục 6)
  -> Quyết định tự quy định cho MINOR_DAMAGE (mục 4.3): docs/spec.md — Mục 4
     "Quy tắc nghiệp vụ tự quyết — Xử lý trả sách hỏng nhẹ (MINOR_DAMAGE, mục 4.3)"
     (gồm câu hỏi, công thức 20% giá sách có sàn 10.000 VND & trần bookPrice, tách bạch khỏi totalFine báo cáo,
      điểm thưởng -5 / -15 chặn đáy 0, chuẩn hoá condition, lý do và 4 ca kiểm chứng cụ thể)
- docs/plan.md       : Kế hoạch chia 6 bước thực thi kèm tiêu chí & lệnh kiểm chứng từng bước
```

---

## 2. Bằng chứng chạy thật – mục 4.1 (Tìm sách, lọc theo thành viên, nhận sách)

Chạy thật trên MySQL 8.0.44 đã nạp `booknest-library/database/init.sql` gốc (`BOOKNEST_TODAY=2026-12-22`). JPA tự động tạo bảng `renewal_histories` không sửa `init.sql`:

```shell
mysql -u root -e "SHOW TABLES FROM booknest_db;"
curl.exe -s "http://localhost:8080/api/health"
curl.exe -s "http://localhost:8080/api/loans?keyword=harry"
curl.exe -s "http://localhost:8080/api/loans?keyword=%20Clean%20Code%20"
curl.exe -s "http://localhost:8080/api/loans?keyword=%20%20%20"
curl.exe -s "http://localhost:8080/api/loans?status=BORROWED&memberId=3&keyword=harry"
curl.exe -s -X GET "http://localhost:8080/api/loans?memberId=0"
curl.exe -s -X GET "http://localhost:8080/api/loans?memberId=abc"
curl.exe -s -X GET "http://localhost:8080/api/loans?memberId=999"
curl.exe -s -X POST "http://localhost:8080/api/loans/1/pickup"
curl.exe -s -X POST "http://localhost:8080/api/loans/4/pickup"
curl.exe -s -X POST "http://localhost:8080/api/loans/2/pickup"
curl.exe -s -X POST "http://localhost:8080/api/loans/3/pickup"
curl.exe -s -X POST "http://localhost:8080/api/loans/5/pickup"
curl.exe -s -X POST "http://localhost:8080/api/loans/999/pickup"
```

```text
Tables_in_booknest_db: books, loans, members, renewal_histories
GET /api/health -> {"today":"2026-12-22","ok":true}

GET /api/loans?keyword=harry
HTTP_STATUS:200 | count=6 | loans: #1(Harry Potter and the Chamber of Secrets, RESERVED, TV#1); #6(Harry Potter and the Prisoner of Azkaban, BORROWED, TV#2); #10(Harry Potter and the Chamber of Secrets, BORROWED, TV#3); #13(Harry Potter and the Chamber of Secrets, RETURNED, TV#1); #14(Harry Potter and the Prisoner of Azkaban, RETURNED, TV#4); #20(Harry Potter and the Prisoner of Azkaban, BORROWED, TV#5)

GET /api/loans?keyword=%20Clean%20Code%20
HTTP_STATUS:200 | count=3 | loans: #2(Clean Code, RESERVED, TV#2); #9(Clean Code, BORROWED, TV#3); #15(Clean Code, RETURNED, TV#2)

GET /api/loans?keyword=%20%20%20
HTTP_STATUS:200 | count=20 | (toàn bộ 20 phiếu từ #1 đến #20)

GET /api/loans?status=BORROWED&memberId=3&keyword=harry
HTTP_STATUS:200 | count=1 | loans: #10(Harry Potter and the Chamber of Secrets, BORROWED, TV#3)

GET /api/loans?memberId=0
{"error":"memberId must be a positive integer"}
HTTP_STATUS:400

GET /api/loans?memberId=abc
{"error":"memberId must be a positive integer"}
HTTP_STATUS:400

GET /api/loans?memberId=999
{"error":"Member not found"}
HTTP_STATUS:404

POST /api/loans/1/pickup (borrowDate=2026-12-22, ngày đầu khung giữ)
{"loan":{"id":1,"book":{"id":3,"title":"Harry Potter and the Chamber of Secrets","author":"J.K. Rowling","price":150000,"dailyFine":5000},"member":{"id":1,"fullName":"Nguyen Thu Trang","points":40},"borrowDate":"2026-12-22","dueDate":"2027-01-05","status":"BORROWED","renewalCount":0,"renewedDays":0,"renewalFine":0,"lateFine":0,"damageFee":0,"pointsChange":0,"returnCondition":null,"returnedDate":null}}
HTTP_STATUS:200

POST /api/loans/4/pickup (borrowDate=2026-12-20, ngày thứ 3 khung giữ)
{"loan":{"id":4,"book":{"id":4,"title":"Sapiens: A Brief History of Humankind","author":"Yuval Noah Harari","price":240000,"dailyFine":8000},"member":{"id":4,"fullName":"Tran Duc Huy","points":25},"borrowDate":"2026-12-20","dueDate":"2027-01-03","status":"BORROWED","renewalCount":0,"renewedDays":0,"renewalFine":0,"lateFine":0,"damageFee":0,"pointsChange":0,"returnCondition":null,"returnedDate":null}}
HTTP_STATUS:200

POST /api/loans/2/pickup (borrowDate=2026-12-24, chưa tới ngày)
{"error":"Loan can only be picked up from borrowDate to borrowDate + 2 days"}
HTTP_STATUS:409

POST /api/loans/3/pickup (borrowDate=2026-12-18, hết hạn giữ 3 ngày)
{"error":"Loan can only be picked up from borrowDate to borrowDate + 2 days"}
HTTP_STATUS:409

POST /api/loans/5/pickup (đang BORROWED)
{"error":"Only RESERVED loans can be picked up"}
HTTP_STATUS:409

POST /api/loans/999/pickup
{"error":"Loan not found"}
HTTP_STATUS:404
```

---

## 3. Bằng chứng chạy thật – mục 4.2 (Gia hạn và lịch sử)

Đã dừng Backend, nạp lại `database/init.sql` gốc, khởi động lại Backend trước khi chạy các ca 4.2:

```shell
curl.exe -s -X POST "http://localhost:8080/api/loans/5/renew" -H "Content-Type: application/json" -d "{\"extraDays\":3}"
curl.exe -s -X POST "http://localhost:8080/api/loans/6/renew" -H "Content-Type: application/json" -d "{\"extraDays\":7}"
curl.exe -s -X POST "http://localhost:8080/api/loans/10/renew" -H "Content-Type: application/json" -d "{\"extraDays\":4}"
curl.exe -s -X POST "http://localhost:8080/api/loans/10/renew" -H "Content-Type: application/json" -d "{\"extraDays\":3}"
curl.exe -s -X POST "http://localhost:8080/api/loans/9/renew" -H "Content-Type: application/json" -d "{\"extraDays\":1}"
curl.exe -s -X POST "http://localhost:8080/api/loans/7/renew" -H "Content-Type: application/json" -d "{\"extraDays\":2}"
curl.exe -s -X POST "http://localhost:8080/api/loans/1/renew" -H "Content-Type: application/json" -d "{\"extraDays\":2}"
curl.exe -s -X POST "http://localhost:8080/api/loans/5/renew" -H "Content-Type: application/json" -d "{\"extraDays\":2.5}"
curl.exe -s -X POST "http://localhost:8080/api/loans/5/renew" -H "Content-Type: application/json" -d "{\"extraDays\":\"3\"}"
curl.exe -s -X POST "http://localhost:8080/api/loans/5/renew" -H "Content-Type: application/json" -d "{\"extraDays\":8}"
curl.exe -s -X POST "http://localhost:8080/api/loans/999/renew" -H "Content-Type: application/json" -d "{\"extraDays\":2}"
curl.exe -s -X GET "http://localhost:8080/api/loans/6"
mysql -u root -e "SELECT id, loan_id, old_due_date, new_due_date, extra_days, fine, renewed_date FROM booknest_db.renewal_histories ORDER BY id;"
```

```text
POST /api/loans/5/renew {"extraDays":3} (chưa quá hạn, phạt 0)
{"history":[{"id":1,"loanId":5,"oldDueDate":"2026-12-24","newDueDate":"2026-12-27","extraDays":3,"fine":0,"renewedDate":"2026-12-22"}],"loan":{"id":5,"book":{"id":2,"title":"How to Win Friends and Influence People","author":"Dale Carnegie","price":86000,"dailyFine":3000},"member":{"id":1,"fullName":"Nguyen Thu Trang","points":40},"borrowDate":"2026-12-10","dueDate":"2026-12-27","status":"BORROWED","renewalCount":1,"renewedDays":3,"renewalFine":0,"lateFine":0,"damageFee":0,"pointsChange":0,"returnCondition":null,"returnedDate":null},"fine":0}
HTTP_STATUS:200

POST /api/loans/6/renew {"extraDays":7} (quá hạn 3 ngày, phạt 3 × 5.000 = 15.000, hạn mới TODAY + 7)
{"history":[{"id":2,"loanId":6,"oldDueDate":"2026-12-19","newDueDate":"2026-12-29","extraDays":7,"fine":15000,"renewedDate":"2026-12-22"}],"loan":{"id":6,"book":{"id":7,"title":"Harry Potter and the Prisoner of Azkaban","author":"J.K. Rowling","price":160000,"dailyFine":5000},"member":{"id":2,"fullName":"Le Minh Khoa","points":15},"borrowDate":"2026-12-05","dueDate":"2026-12-29","status":"BORROWED","renewalCount":1,"renewedDays":7,"renewalFine":15000,"lateFine":0,"damageFee":0,"pointsChange":0,"returnCondition":null,"returnedDate":null},"fine":15000}
HTTP_STATUS:200

POST /api/loans/10/renew {"extraDays":4} (TV#3 đang giữ #9 có 7 ngày -> 7+4=11 > 10)
{"error":"Member renewal quota (10 days on BORROWED loans) exceeded"}
HTTP_STATUS:409

POST /api/loans/10/renew {"extraDays":3} (TV#3: 7+3=10 hợp lệ, phiếu #17 RETURNED không tính)
{"history":[{"id":3,"loanId":10,"oldDueDate":"2026-12-26","newDueDate":"2026-12-29","extraDays":3,"fine":0,"renewedDate":"2026-12-22"}],"loan":{"id":10,"book":{"id":3,"title":"Harry Potter and the Chamber of Secrets","author":"J.K. Rowling","price":150000,"dailyFine":5000},"member":{"id":3,"fullName":"Pham Bao Ngoc","points":5},"borrowDate":"2026-12-12","dueDate":"2026-12-29","status":"BORROWED","renewalCount":1,"renewedDays":3,"renewalFine":0,"lateFine":0,"damageFee":0,"pointsChange":0,"returnCondition":null,"returnedDate":null},"fine":0}
HTTP_STATUS:200

POST /api/loans/9/renew {"extraDays":1} (gia hạn lần 3)
{"error":"Maximum renewal count (2) reached"}
HTTP_STATUS:409

POST /api/loans/7/renew {"extraDays":2} (quá hạn 7 ngày > 5 ngày)
{"error":"Loan is more than 5 days overdue and cannot be renewed"}
HTTP_STATUS:409

POST /api/loans/1/renew {"extraDays":2} (phiếu RESERVED)
{"error":"Only BORROWED loans can be renewed"}
HTTP_STATUS:409

POST /api/loans/5/renew {"extraDays":2.5}
{"error":"extraDays must be an integer from 1 to 7"}
HTTP_STATUS:400

POST /api/loans/5/renew {"extraDays":"3"}
{"error":"extraDays must be an integer from 1 to 7"}
HTTP_STATUS:400

POST /api/loans/5/renew {"extraDays":8}
{"error":"extraDays must be an integer from 1 to 7"}
HTTP_STATUS:400

POST /api/loans/999/renew {"extraDays":2}
{"error":"Loan not found"}
HTTP_STATUS:404

GET /api/loans/6
{"history":[{"id":2,"loanId":6,"oldDueDate":"2026-12-19","newDueDate":"2026-12-29","extraDays":7,"fine":15000,"renewedDate":"2026-12-22"}],"loan":{"id":6,"book":{"id":7,"title":"Harry Potter and the Prisoner of Azkaban","author":"J.K. Rowling","price":160000,"dailyFine":5000},"member":{"id":2,"fullName":"Le Minh Khoa","points":15},"borrowDate":"2026-12-05","dueDate":"2026-12-29","status":"BORROWED","renewalCount":1,"renewedDays":7,"renewalFine":15000,"lateFine":0,"damageFee":0,"pointsChange":0,"returnCondition":null,"returnedDate":null}}
HTTP_STATUS:200

MySQL renewal_histories:
id  loan_id  old_due_date  new_due_date  extra_days  fine   renewed_date
1   5        2026-12-24    2026-12-27    3           0      2026-12-22
2   6        2026-12-19    2026-12-29    7           15000  2026-12-22
3   10       2026-12-26    2026-12-29    3           0      2026-12-22
```

**Bổ sung chạy thật trên `init.sql` mới: gia hạn lần 1 (`200`) → lần 2 (`200`) → chặn lần 3 (`409`) trên phiếu `#5`:**

```shell
curl.exe -s -X POST "http://localhost:8080/api/loans/5/renew" -H "Content-Type: application/json" -d "{\"extraDays\":3}"
curl.exe -s -X POST "http://localhost:8080/api/loans/5/renew" -H "Content-Type: application/json" -d "{\"extraDays\":2}"
curl.exe -s -X POST "http://localhost:8080/api/loans/5/renew" -H "Content-Type: application/json" -d "{\"extraDays\":1}"
```

```text
### 1st renewal on #5 (+3d -> 200)
{"loan":{"id":5,"book":{"id":2,"title":"How to Win Friends and Influence People","author":"Dale Carnegie","price":86000,"dailyFine":3000},"member":{"id":1,"fullName":"Nguyen Thu Trang","points":40},"borrowDate":"2026-12-10","dueDate":"2026-12-27","status":"BORROWED","renewalCount":1,"renewedDays":3,"renewalFine":0,"lateFine":0,"damageFee":0,"pointsChange":0,"returnCondition":null,"returnedDate":null},"history":[{"id":1,"loanId":5,"oldDueDate":"2026-12-24","newDueDate":"2026-12-27","extraDays":3,"fine":0,"renewedDate":"2026-12-22"}],"fine":0}
HTTP_STATUS:200

### 2nd renewal on #5 (+2d -> 200)
{"loan":{"id":5,"book":{"id":2,"title":"How to Win Friends and Influence People","author":"Dale Carnegie","price":86000,"dailyFine":3000},"member":{"id":1,"fullName":"Nguyen Thu Trang","points":40},"borrowDate":"2026-12-10","dueDate":"2026-12-29","status":"BORROWED","renewalCount":2,"renewedDays":5,"renewalFine":0,"lateFine":0,"damageFee":0,"pointsChange":0,"returnCondition":null,"returnedDate":null},"history":[{"id":1,"loanId":5,"oldDueDate":"2026-12-24","newDueDate":"2026-12-27","extraDays":3,"fine":0,"renewedDate":"2026-12-22"},{"id":2,"loanId":5,"oldDueDate":"2026-12-27","newDueDate":"2026-12-29","extraDays":2,"fine":0,"renewedDate":"2026-12-22"}],"fine":0}
HTTP_STATUS:200

### 3rd renewal on #5 (+1d -> 409)
{"error":"Maximum renewal count (2) reached"}
HTTP_STATUS:409
```

**Ca quá hạn 4–5 ngày và trần giá sách (chứng minh qua JUnit 5 chạy thật vì `init.sql` tại `2026-12-22` không có phiếu `BORROWED` quá hạn đúng 4–5 ngày):**

```text
.\gradlew.bat test (JAVA_HOME = C:\Program Files\Java\jdk-21.0.10, toolchain Java 17.0.18):
- com.booknest.service.LoanServiceTest: tests=16 failures=0 errors=0 skipped=0
  PASS renewLoan_overdue1To5Days_chargesCorrectlyAndExtendsFromToday()
    (quá hạn 4 ngày, dailyFine 4.000 -> 3*4.000 + 1*8.000 = 20.000, hạn mới 2026-12-24;
     quá hạn 5 ngày, dailyFine 4.000, giá sách 25.000 -> tính ra 28.000, trần 25.000, hạn mới 2026-12-25)
  PASS renewLoan_allowsSecondRenewalAndExact10DayQuota_blocksThirdAndOverQuotaAndOverdue6()
  PASS calculateLateFine_appliesTieredRatesAndCapsAtBookPrice()
- com.booknest.controller.LoanControllerTest: tests=5 failures=0 errors=0 skipped=0
  PASS renewLoan_parsesStrictIntegerAndRejectsNonIntegers() (chặn 2.5, 3.0, "3", "abc", true, null, {}, body rỗng -> 400)
- com.booknest.controller.ReportControllerTest: tests=1 failures=0 errors=0 skipped=0
```

---

## 4. Bằng chứng chạy thật – mục 4.3 (Trả sách và báo cáo)

Đã dừng Backend, nạp lại `database/init.sql` gốc, khởi động lại Backend trước khi chạy các ca 4.3:

```shell
curl.exe -s -X POST "http://localhost:8080/api/loans/7/return" -H "Content-Type: application/json" -d "{\"condition\":\"GOOD\"}"
curl.exe -s -X POST "http://localhost:8080/api/loans/20/return" -H "Content-Type: application/json" -d "{}"
curl.exe -s -X POST "http://localhost:8080/api/loans/6/return" -H "Content-Type: application/json" -d "{\"condition\":\"GOOD\"}"
curl.exe -s -X POST "http://localhost:8080/api/loans/8/return" -H "Content-Type: application/json" -d "{\"condition\":\"GOOD\"}"
curl.exe -s -X POST "http://localhost:8080/api/loans/5/return" -H "Content-Type: application/json" -d "{\"condition\":\"MINOR_DAMAGE\"}"
curl.exe -s -X POST "http://localhost:8080/api/loans/1/return" -H "Content-Type: application/json" -d "{}"
curl.exe -s -X POST "http://localhost:8080/api/loans/10/return" -H "Content-Type: application/json" -d "{\"condition\":\"LOST\"}"
curl.exe -s -X POST "http://localhost:8080/api/loans/999/return" -H "Content-Type: application/json" -d "{}"
curl.exe -s -X POST "http://localhost:8080/api/loans/20/renew" -H "Content-Type: application/json" -d "{\"extraDays\":2}"
curl.exe -s -X POST "http://localhost:8080/api/loans/20/pickup"
curl.exe -s -X GET "http://localhost:8080/api/reports/members?from=2026-12-01&to=2026-12-21"
curl.exe -s -X GET "http://localhost:8080/api/reports/members?from=2026-12-22&to=2026-12-22"
curl.exe -s -X GET "http://localhost:8080/api/reports/members?from=2026-12-25&to=2026-12-20"
curl.exe -s -X GET "http://localhost:8080/api/reports/members?from=2026-02-30&to=2026-12-22"
curl.exe -s -X GET "http://localhost:8080/api/reports/members?from=2026-12-01"
```

```text
POST /api/loans/7/return {"condition":"GOOD"} (trễ 7 ngày -> phạt 33.000, TV#5: 8 -> 0 điểm, pointsChange=-8)
{"loan":{"id":7,"book":{"id":6,"title":"The Little Prince","author":"Antoine de Saint-Exupery","price":45000,"dailyFine":3000},"member":{"id":5,"fullName":"Vo Thanh Tam","points":0},"borrowDate":"2026-12-01","dueDate":"2026-12-15","status":"RETURNED","renewalCount":0,"renewedDays":0,"renewalFine":0,"lateFine":33000,"damageFee":0,"pointsChange":-8,"returnCondition":"GOOD","returnedDate":"2026-12-22"}}
HTTP_STATUS:200

POST /api/loans/20/return {} (mặc định GOOD, đúng hạn -> phạt 0, TV#5: 0 -> 10 điểm, pointsChange=+10)
{"loan":{"id":20,"book":{"id":7,"title":"Harry Potter and the Prisoner of Azkaban","author":"J.K. Rowling","price":160000,"dailyFine":5000},"member":{"id":5,"fullName":"Vo Thanh Tam","points":10},"borrowDate":"2026-12-08","dueDate":"2026-12-22","status":"RETURNED","renewalCount":0,"renewedDays":0,"renewalFine":0,"lateFine":0,"damageFee":0,"pointsChange":10,"returnCondition":"GOOD","returnedDate":"2026-12-22"}}
HTTP_STATUS:200

POST /api/loans/6/return {"condition":"GOOD"} (trễ 3 ngày -> phạt 15.000, TV#2 giữ 15 điểm, pointsChange=0)
{"loan":{"id":6,"book":{"id":7,"title":"Harry Potter and the Prisoner of Azkaban","author":"J.K. Rowling","price":160000,"dailyFine":5000},"member":{"id":2,"fullName":"Le Minh Khoa","points":15},"borrowDate":"2026-12-05","dueDate":"2026-12-19","status":"RETURNED","renewalCount":0,"renewedDays":0,"renewalFine":0,"lateFine":15000,"damageFee":0,"pointsChange":0,"returnCondition":"GOOD","returnedDate":"2026-12-22"}}
HTTP_STATUS:200

POST /api/loans/8/return {"condition":"GOOD"} (trễ 22 ngày -> 123.000 chạm trần giá sách 79.000, TV#4: 25 -> 15 điểm)
{"loan":{"id":8,"book":{"id":1,"title":"The Alchemist","author":"Paulo Coelho","price":79000,"dailyFine":3000},"member":{"id":4,"fullName":"Tran Duc Huy","points":15},"borrowDate":"2026-11-16","dueDate":"2026-11-30","status":"RETURNED","renewalCount":0,"renewedDays":0,"renewalFine":0,"lateFine":79000,"damageFee":0,"pointsChange":-10,"returnCondition":"GOOD","returnedDate":"2026-12-22"}}
HTTP_STATUS:200

POST /api/loans/5/return {"condition":"MINOR_DAMAGE"} (đúng/trước hạn -> lateFine=0, damageFee=17.200 (20% của 86.000), TV#1: 40 -> 35 điểm, pointsChange=-5)
{"loan":{"id":5,"book":{"id":2,"title":"How to Win Friends and Influence People","author":"Dale Carnegie","price":86000,"dailyFine":3000},"member":{"id":1,"fullName":"Nguyen Thu Trang","points":35},"borrowDate":"2026-12-10","dueDate":"2026-12-24","status":"RETURNED","renewalCount":0,"renewedDays":0,"renewalFine":0,"lateFine":0,"damageFee":17200,"pointsChange":-5,"returnCondition":"MINOR_DAMAGE","returnedDate":"2026-12-22"}}
HTTP_STATUS:200

POST /api/loans/1/return {} (RESERVED -> 409)
{"error":"Only BORROWED loans can be returned"}
HTTP_STATUS:409

POST /api/loans/10/return {"condition":"LOST"} (condition sai -> 400)
{"error":"condition must be GOOD or MINOR_DAMAGE"}
HTTP_STATUS:400

POST /api/loans/999/return {} (không tồn tại -> 404)
{"error":"Loan not found"}
HTTP_STATUS:404

POST /api/loans/20/renew {"extraDays":2} (sau khi RETURNED -> 409)
{"error":"Only BORROWED loans can be renewed"}
HTTP_STATUS:409

POST /api/loans/20/pickup (sau khi RETURNED -> 409)
{"error":"Only RESERVED loans can be picked up"}
HTTP_STATUS:409

GET /api/reports/members?from=2026-12-01&to=2026-12-21
{"items":[{"memberId":1,"fullName":"Nguyen Thu Trang","returnedCount":1,"lateCount":0,"totalFine":0},{"memberId":2,"fullName":"Le Minh Khoa","returnedCount":1,"lateCount":1,"totalFine":70000},{"memberId":3,"fullName":"Pham Bao Ngoc","returnedCount":1,"lateCount":1,"totalFine":56000},{"memberId":4,"fullName":"Tran Duc Huy","returnedCount":1,"lateCount":1,"totalFine":10000}],"from":"2026-12-01","to":"2026-12-21"}
HTTP_STATUS:200

GET /api/reports/members?from=2026-12-22&to=2026-12-22 (chứng minh damageFee=17.200 của TV#1 KHÔNG cộng vào totalFine)
{"items":[{"memberId":1,"fullName":"Nguyen Thu Trang","returnedCount":1,"lateCount":0,"totalFine":0},{"memberId":2,"fullName":"Le Minh Khoa","returnedCount":1,"lateCount":1,"totalFine":15000},{"memberId":4,"fullName":"Tran Duc Huy","returnedCount":1,"lateCount":1,"totalFine":79000},{"memberId":5,"fullName":"Vo Thanh Tam","returnedCount":2,"lateCount":1,"totalFine":33000}],"from":"2026-12-22","to":"2026-12-22"}
HTTP_STATUS:200

GET /api/reports/members?from=2026-12-25&to=2026-12-20
{"error":"from date must not be after to date"}
HTTP_STATUS:400

GET /api/reports/members?from=2026-02-30&to=2026-12-22
{"error":"from is not a valid calendar date"}
HTTP_STATUS:400

GET /api/reports/members?from=2026-12-01
{"error":"to must be a valid YYYY-MM-DD date"}
HTTP_STATUS:400
```

**Kiểm chứng Playwright E2E trên Google Chrome thật & Ảnh chụp màn hình (có thể chạy lại độc lập trên `init.sql` gốc):**

- Tệp kịch bản kiểm thử đã đưa vào repo: `tests/e2e/verify_booknest.py`
- Lệnh chạy lại (khi Backend đang chạy cổng `8080` và Frontend đang chạy cổng `5173` trên `init.sql` gốc):

```shell
python tests/e2e/verify_booknest.py
```

```text
[PASS] 01 initial load: 20 loans, TODAY=2026-12-22
[PASS] 02 section 4.1 search/filter: harry=6, ' Clean Code '=3, '   '=20, combined=#10
[PASS] 03 section 4.1 pickup & limit: limit 409, created #21, pickup #1 OK, pickup #2 409
[PASS] 04 section 4.2 renew & history reload: #6 fine 15.000 VND, #5 2nd OK & 3rd 409, persisted after reload
[PASS] 05 section 4.3 returns: #5 MINOR_DAMAGE (17.200 VND, -5 pts), #7 (33.000, 0 pts floor), #8 (79.000 cap)
[PASS] 06 section 4.3 member report: 4 members sorted ascending, TV#3=56.000 VND
CHROME_CHANNEL=chrome
SCREENSHOTS_COUNT=6
  SAVED: docs/evidence/playwright/01-initial-loans.png
  SAVED: docs/evidence/playwright/02-section-4-1-search-filter.png
  SAVED: docs/evidence/playwright/03-section-4-1-pickup-and-limit.png
  SAVED: docs/evidence/playwright/04-section-4-2-renew-history-reload.png
  SAVED: docs/evidence/playwright/05-section-4-3-return-minor-damage.png
  SAVED: docs/evidence/playwright/06-section-4-3-member-report.png
CONSOLE_ERRORS_TOTAL=3 (expected HTTP 409 negative checks: 3) UNEXPECTED=0
PREEXISTING_FAVICON_404=1 (http://localhost:5173/favicon.ico)
PAGE_ERRORS=0
SERVER_5XX=0
E2E_SUITE_RESULT=PASS
```

**Danh sách ảnh chụp bằng chứng Playwright Chrome (đã commit trong repository):**

1. Trang khởi tạo trên `init.sql` gốc (`TODAY=2026-12-22`, 20 phiếu) — `docs/evidence/playwright/01-initial-loans.png`
   ![Initial loans](docs/evidence/playwright/01-initial-loans.png)
2. Mục 4.1 — Lọc kết hợp `status=BORROWED`, TV#3 (`Pham Bao Ngoc`), `keyword=harry` (còn đúng phiếu `#10`) — `docs/evidence/playwright/02-section-4-1-search-filter.png`
   ![Section 4.1 search and combined filter](docs/evidence/playwright/02-section-4-1-search-filter.png)
3. Mục 4.1 — Nhận sách `#1` thành công (`Đang mượn`, giữ nguyên hạn `2027-01-05`) & chặn nhận `#2` chưa tới ngày (`409`) — `docs/evidence/playwright/03-section-4-1-pickup-and-limit.png`
   ![Section 4.1 pickup and hold window check](docs/evidence/playwright/03-section-4-1-pickup-and-limit.png)
4. Mục 4.2 — Modal lịch sử gia hạn phiếu `#6` (`2026-12-19 -> 2026-12-29`, `+7`, `15.000 VND`, `2026-12-22`) **vẫn còn nguyên sau khi tải lại trang (F5 reload)** — `docs/evidence/playwright/04-section-4-2-renew-history-reload.png`
   ![Section 4.2 renewal history persisted after reload](docs/evidence/playwright/04-section-4-2-renew-history-reload.png)
5. Mục 4.3 — Trả sách `#5` (`MINOR_DAMAGE`: `17.200 VND`, `-5 điểm`, TV#1 còn `35 điểm`), `#7` (`33.000 VND`, điểm sàn `0`), `#8` (chạm trần giá sách `79.000 VND`) — `docs/evidence/playwright/05-section-4-3-return-minor-damage.png`
   ![Section 4.3 return and minor damage policy](docs/evidence/playwright/05-section-4-3-return-minor-damage.png)
6. Mục 4.3 — Báo cáo theo thành viên khoảng `2026-12-01..2026-12-21` (4 dòng sắp xếp tăng dần theo `memberId`, TV#3 `Pham Bao Ngoc` tổng phạt `56.000 VND`) — `docs/evidence/playwright/06-section-4-3-member-report.png`
   ![Section 4.3 member report](docs/evidence/playwright/06-section-4-3-member-report.png)

**Kiểm tra tương tác trực tiếp trên trình duyệt (`http://localhost:5173`, `init.sql` gốc) & UI Probe:**
- Trình duyệt tương tác đã thao tác trực tiếp toàn bộ luồng 4.1–4.3 (tìm `harry` → 6, ` Clean Code ` → 3, lọc kết hợp → `#10`, nhận `#1`, gia hạn `#6` +7 ngày → `15.000 VND` & reload vẫn còn nguyên lịch sử, trả `#5` `MINOR_DAMAGE` → `17.200 VND` / `-5 điểm` / TV#1 `35 điểm`, xem báo cáo `2026-12-01..2026-12-21` → TV#3 `56.000 VND`): tất cả đều PASS, không phát sinh lỗi runtime/JS Console hay lỗi API trên các thao tác hợp lệ.
- `ui_qa_probe.py` (4 viewport `375 / 768 / 1280 / 1920px`): `totalDefects: 0`, `consoleErrors: 0`, `pageErrors: 0`, `failedRequests: 0`, `overflowViewports: 0`, `keyboardFocusMissingIndicator: 0`.
- `unslop-anything/scripts/detect.js` trên `App.jsx` & `styles.css`: `findings: []` (0 lỗi).

---

## 5. Phản biện mã agent – mục 4.4 (`sample-agent.diff`)

| STT | Đoạn mã lỗi | Hậu quả khi chạy thật (ví dụ bằng dữ liệu mẫu) | Cách sửa đúng |
|---|---|---|---|
| 1 | `LoanService.renewLoan` (`sample-agent.diff` — sau `Loan loan = findLoan(loanId);`): **thiếu hoàn toàn** bước kiểm tra `if (loan.getStatus() != LoanStatus.BORROWED)` trước khi tính quá hạn và gia hạn. | Cho phép gia hạn cả phiếu không ở trạng thái `BORROWED` (`RESERVED`, `RETURNED`, `CANCELLED`). VD với dữ liệu mẫu: gọi `POST /api/loans/1/renew` với `{"extraDays":3}` (phiếu `#1` đang `RESERVED`, hạn `2027-01-05`) vẫn trả `200 OK` và đổi hạn sang `2027-01-08`, tăng `renewal_count` lên `1` thay vì chặn `409`. Tương tự phiếu `#12` (`CANCELLED`) hay `#13` (`RETURNED`) cũng bị gia hạn nhầm. | Thêm kiểm tra ngay sau `Loan loan = findLoan(loanId);`: `if (loan.getStatus() != LoanStatus.BORROWED) { throw new ApiException(HttpStatus.CONFLICT, "Only BORROWED loans can be renewed"); }` |
| 2 | `LoanService.renewLoan`: `if (usedDays + extraDays >= MEMBER_RENEWAL_DAY_QUOTA)` (sai toán tử `>=` thay vì `>`). | Chặn nhầm trường hợp tổng số ngày gia hạn **bằng đúng hạn mức 10 ngày** (mục 4.2 quy định *"Tổng không vượt quá 10 ngày"*). VD với dữ liệu mẫu: thành viên `#3` (`Pham Bao Ngoc`) có phiếu `#9` (`BORROWED`) đã gia hạn `7` ngày; khi gia hạn phiếu `#10` thêm `3` ngày (`7 + 3 = 10`), mã lỗi ném `409 Conflict` thay vì cho phép `200 OK`. | Đổi điều kiện thành dấu lớn hơn nghiêm ngặt: `if (usedDays + extraDays > MEMBER_RENEWAL_DAY_QUOTA)` |
| 3 | `LoanService.renewLoan`: gọi `loan.setDueDate(newDueDate);` rồi sau đó mới ghi lịch sử bằng `log.setOldDueDate(loan.getDueDate());`. | Vì `loan.getDueDate()` đã bị ghi đè thành `newDueDate`, mọi bản ghi trong bảng `renewal_logs` bị lưu sai `old_due_date == new_due_date`, làm mất hoàn toàn hạn trả cũ. VD với dữ liệu mẫu: gia hạn phiếu `#5` (hạn cũ `2026-12-24`) thêm `3` ngày thì lịch sử ghi sai `old_due_date = 2026-12-27`, `new_due_date = 2026-12-27` thay vì `2026-12-24 -> 2026-12-27`. | Sử dụng biến `oldDueDate` đã chụp lại trước khi cập nhật `loan`: `log.setOldDueDate(oldDueDate);` |

---

## 6. Git, phạm vi sửa và build (mục 4.5)

```text
=== git log --oneline (trước commit cập nhật submission.md cuối cùng) ===
d8df988 test(e2e): add reproducible Playwright Chrome verification suite and screenshots
8c370e4 docs(submission): add agent diff critique, real test evidence, and git report
d92f8c1 feat(returns-reports): add book return, minor damage policy, and member report
df99ee6 feat(renewals): add loan renewal with late fine calculation and MySQL history
3898f9a feat(loans): fix book search, add member filter and reservation pickup
3f80051 docs: add project conventions (AGENTS.md), specification, and execution plan
c4a5ab1 chore: initialize unmodified starter-kit baseline

=== git diff --stat c4a5ab1 HEAD (trước commit cập nhật submission.md cuối cùng) ===
 AGENTS.md                                          |  75 +++
 .../com/booknest/controller/LoanController.java    |  47 +-
 .../com/booknest/controller/ReportController.java  |  25 +
 .../java/com/booknest/dto/MemberReportItem.java    |  23 +
 .../booknest/exception/GlobalExceptionHandler.java |   7 +
 .../java/com/booknest/model/RenewalHistory.java    |  53 ++
 .../com/booknest/repository/LoanRepository.java    |   6 +
 .../repository/RenewalHistoryRepository.java       |   9 +
 .../java/com/booknest/service/LoanService.java     | 228 ++++++++-
 .../booknest/controller/LoanControllerTest.java    | 165 ++++++
 .../booknest/controller/ReportControllerTest.java  |  49 ++
 .../java/com/booknest/service/LoanServiceTest.java | 482 ++++++++++++++++++
 booknest-library/frontend/src/App.jsx              | 556 ++++++++++++++++++---
 booknest-library/frontend/src/api/loansApi.js      |  42 +-
 booknest-library/frontend/src/styles.css           | 398 ++++++++++++++-
 docs/evidence/playwright/01-initial-loans.png      | Bin 0 -> 185118 bytes
 .../playwright/02-section-4-1-search-filter.png    | Bin 0 -> 50369 bytes
 .../playwright/03-section-4-1-pickup-and-limit.png | Bin 0 -> 85159 bytes
 .../04-section-4-2-renew-history-reload.png        | Bin 0 -> 93373 bytes
 .../05-section-4-3-return-minor-damage.png         | Bin 0 -> 195927 bytes
 .../playwright/06-section-4-3-member-report.png    | Bin 0 -> 79906 bytes
 docs/plan.md                                       |  18 +
 docs/spec.md                                       | 183 +++++++
 submission.md                                      | 313 +++++++++++-
 tests/e2e/verify_booknest.py                       | 316 ++++++++++++
 25 files changed, 2880 insertions(+), 115 deletions(-)

=== Kiểm tra tệp bất biến & tệp nhạy cảm ===
git diff c4a5ab1 HEAD -- booknest-library/database/init.sql sample-agent.diff -> rỗng (0 dòng thay đổi)
git ls-files (lọc .env, node_modules/, backend/build/, backend/.gradle/, frontend/dist/, .agent-state/) -> 0 tệp
git status (sau khi commit submission.md) -> working tree clean

=== npm run build (trong booknest-library/frontend) ===
> booknest-frontend@1.0.0 build
> vite build

vite v5.4.21 building for production...
transforming...
✓ 32 modules transformed.
rendering chunks...
computing gzip size...
dist/index.html                   0.42 kB │ gzip:  0.29 kB
dist/assets/index-t5lnIe4U.css    5.02 kB │ gzip:  1.68 kB
dist/assets/index-CgqZiSx4.js   156.83 kB │ gzip: 49.82 kB
✓ built in 468ms
```

**Nhận xét phạm vi sửa:** Không có tệp nào bị sửa ngoài phạm vi đề bài; `booknest-library/database/init.sql`, `sample-agent.diff`, `booknest-library/backend/build.gradle` và `BOOKNEST_TODAY=2026-12-22` được giữ nguyên 100%, mọi thay đổi chỉ tập trung vào tài liệu quy trình (`AGENTS.md`, `docs/spec.md`, `docs/plan.md`, `submission.md`), nghiệp vụ mục 4.1–4.3 (Backend, JPA entity `renewal_histories`, React UI), bộ test JUnit 5/MockMvc và bộ kiểm chứng Playwright Chrome có thể chạy lại (`tests/e2e/verify_booknest.py` kèm 6 ảnh bằng chứng trong `docs/evidence/playwright/`).
