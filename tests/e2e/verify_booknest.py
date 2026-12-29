"""Reproducible end-to-end Playwright verification suite for BookNest Library (Exam 04).

Prerequisites:
  - MySQL 8 loaded with unmodified booknest-library/database/init.sql
  - Backend running on http://localhost:8080 (BOOKNEST_TODAY=2026-12-22)
  - Frontend running on http://localhost:5173

Run from repository root:
  python tests/e2e/verify_booknest.py
"""

from pathlib import Path
import sys
from playwright.sync_api import sync_playwright

APP_URL = "http://localhost:5173"
REPO_ROOT = Path(__file__).resolve().parents[2]
SCREENSHOT_DIR = REPO_ROOT / "docs" / "evidence" / "playwright"


def find_loan_row(page, loan_id: int):
    rows = page.locator("section[aria-labelledby='loans-heading'] tbody tr")
    for i in range(rows.count()):
        row = rows.nth(i)
        first_cell = row.locator("td").first.text_content()
        if first_cell and first_cell.strip() == str(loan_id):
            return row
    raise AssertionError(f"Loan row #{loan_id} not found")


def wait_for_loan_rows(page):
    page.wait_for_selector("section[aria-labelledby='loans-heading'] tbody tr td")


def main():
    SCREENSHOT_DIR.mkdir(parents=True, exist_ok=True)
    console_errors = []
    page_errors = []
    server_errors = []
    saved_screenshots = []
    browser_channel = "chrome"

    with sync_playwright() as p:
        try:
            browser = p.chromium.launch(channel="chrome")
        except Exception:
            browser_channel = "chromium"
            browser = p.chromium.launch()

        page = browser.new_page(viewport={"width": 1280, "height": 900})
        favicon_404 = []

        def on_console(msg):
            if msg.type != "error":
                return
            loc_url = (msg.location or {}).get("url", "")
            if loc_url.endswith("/favicon.ico") and "404" in msg.text:
                favicon_404.append(loc_url)
            else:
                console_errors.append(msg.text)

        page.on("console", on_console)
        page.on("pageerror", lambda err: page_errors.append(str(err)))
        page.on(
            "response",
            lambda res: server_errors.append(f"{res.status} {res.url}") if res.status >= 500 else None,
        )

        # 01. Initial load on unmodified init.sql (20 loans, TODAY=2026-12-22)
        page.goto(APP_URL, wait_until="networkidle")
        wait_for_loan_rows(page)
        header_text = page.text_content(".page-header")
        assert "2026-12-22" in header_text, f"Expected system date 2026-12-22, got: {header_text}"
        initial_count = page.locator("section[aria-labelledby='loans-heading'] tbody tr").count()
        assert initial_count == 20, f"Expected 20 initial loans, got {initial_count}"
        shot1 = SCREENSHOT_DIR / "01-initial-loans.png"
        page.screenshot(path=str(shot1), full_page=True)
        saved_screenshots.append(shot1)
        print("[PASS] 01 initial load: 20 loans, TODAY=2026-12-22")

        # 02. Section 4.1: Search & combined filter
        with page.expect_response(lambda r: "/api/loans" in r.url and "keyword=harry" in r.url):
            page.fill("input[aria-label='Tìm theo tên sách']", "harry")
        page.wait_for_timeout(150)
        harry_count = page.locator("section[aria-labelledby='loans-heading'] tbody tr").count()
        assert harry_count == 6, f"Expected 6 Harry Potter loans, got {harry_count}"

        with page.expect_response(lambda r: "/api/loans" in r.url and "Clean" in r.url):
            page.fill("input[aria-label='Tìm theo tên sách']", " Clean Code ")
        page.wait_for_timeout(150)
        clean_count = page.locator("section[aria-labelledby='loans-heading'] tbody tr").count()
        assert clean_count == 3, f"Expected 3 Clean Code loans, got {clean_count}"

        with page.expect_response(
            lambda r: "/api/loans" in r.url and "keyword=" in r.url and ("+" in r.url or "%20" in r.url)
        ):
            page.fill("input[aria-label='Tìm theo tên sách']", "   ")
        page.wait_for_timeout(150)
        blank_count = page.locator("section[aria-labelledby='loans-heading'] tbody tr").count()
        assert blank_count == 20, f"Expected 20 loans for whitespace-only keyword, got {blank_count}"

        with page.expect_response(lambda r: "/api/loans" in r.url and "status=BORROWED" in r.url):
            page.select_option("select[aria-label='Lọc theo trạng thái']", "BORROWED")
        with page.expect_response(lambda r: "/api/loans" in r.url and "memberId=3" in r.url):
            page.select_option("select[aria-label='Lọc theo thành viên']", "3")
        with page.expect_response(
            lambda r: "/api/loans" in r.url
            and "status=BORROWED" in r.url
            and "memberId=3" in r.url
            and "keyword=harry" in r.url
        ):
            page.fill("input[aria-label='Tìm theo tên sách']", "harry")
        page.wait_for_timeout(150)
        combo_rows = page.locator("section[aria-labelledby='loans-heading'] tbody tr")
        assert combo_rows.count() == 1, f"Expected 1 row for combined filter, got {combo_rows.count()}"
        assert combo_rows.first.locator("td").first.text_content().strip() == "10"
        shot2 = SCREENSHOT_DIR / "02-section-4-1-search-filter.png"
        page.screenshot(path=str(shot2), full_page=False)
        saved_screenshots.append(shot2)
        print("[PASS] 02 section 4.1 search/filter: harry=6, ' Clean Code '=3, '   '=20, combined=#10")

        # 03. Section 4.1: Reset filters, 3-loan limit (existing), create #21, pickup #1 (200) & #2 (409)
        page.select_option("select[aria-label='Lọc theo trạng thái']", "")
        page.select_option("select[aria-label='Lọc theo thành viên']", "")
        with page.expect_response(lambda r: r.url.endswith("/api/loans")):
            page.fill("input[aria-label='Tìm theo tên sách']", "")
        page.wait_for_timeout(150)

        create_form = page.locator("section[aria-labelledby='create-heading'] form")
        # Member 1 already holds 3 active loans (#1, #5, #19) -> expect 409 banner
        create_form.locator("select").nth(0).select_option("1")
        create_form.locator("select").nth(1).select_option("1")
        create_form.locator("input[type='date']").fill("2026-12-24")
        with page.expect_response(lambda r: r.request.method == "POST" and r.url.endswith("/api/loans")):
            create_form.locator("button[type='submit']").click()
        page.wait_for_selector(".banner.err")
        limit_err = page.text_content(".banner.err")
        assert "3" in limit_err, f"Expected 3-loan limit error banner, got: {limit_err}"

        # Member 2 holds 2 active loans (#2, #6) -> create #21 succeeds
        create_form.locator("select").nth(0).select_option("2")
        create_form.locator("select").nth(1).select_option("1")
        create_form.locator("input[type='date']").fill("2026-12-24")
        with page.expect_response(lambda r: r.request.method == "POST" and r.url.endswith("/api/loans")):
            create_form.locator("button[type='submit']").click()
        page.wait_for_selector(".banner.ok")
        assert "#21" in page.text_content(".banner.ok")

        # Pickup #1 (borrowDate=2026-12-22, valid) -> BORROWED, dates unchanged
        row1 = find_loan_row(page, 1)
        with page.expect_response(lambda r: r.url.endswith("/api/loans/1/pickup")):
            row1.locator("button", has_text="Nhận sách").click()
        page.wait_for_timeout(200)
        row1_after = find_loan_row(page, 1)
        row1_text = row1_after.text_content()
        assert "Đang mượn" in row1_text and "2026-12-22" in row1_text and "2027-01-05" in row1_text

        # Pickup #2 (borrowDate=2026-12-24, too early) -> 409 error banner
        row2 = find_loan_row(page, 2)
        with page.expect_response(lambda r: r.url.endswith("/api/loans/2/pickup")):
            row2.locator("button", has_text="Nhận sách").click()
        page.wait_for_selector(".banner.err")
        pickup_err = page.text_content(".banner.err")
        assert "borrowDate" in pickup_err or "2 days" in pickup_err, f"Unexpected pickup error: {pickup_err}"

        shot3 = SCREENSHOT_DIR / "03-section-4-1-pickup-and-limit.png"
        page.screenshot(path=str(shot3), full_page=False)
        saved_screenshots.append(shot3)
        print("[PASS] 03 section 4.1 pickup & limit: limit 409, created #21, pickup #1 OK, pickup #2 409")

        # 04. Section 4.2: Renew #6 (+7d overdue 3d -> 15.000), renew #5 twice + block 3rd, reload & check history
        with page.expect_response(lambda r: r.url.endswith("/api/loans/6/renew")):
            find_loan_row(page, 6).locator("button", has_text="Gia hạn").click()
            page.wait_for_selector("#renew-title")
            page.locator(".modal-panel input[type='number']").fill("7")
            page.locator(".modal-panel button[type='submit']").click()
        page.wait_for_selector("#history-title")
        h6 = page.locator(".modal-panel").text_content()
        assert "2026-12-19" in h6 and "2026-12-29" in h6 and "15.000 VND" in h6, f"Unexpected #6 history: {h6}"
        page.locator(".modal-panel button", has_text="Đóng").click()

        # Renew #5 1st time (+3d -> 2026-12-27)
        with page.expect_response(lambda r: r.url.endswith("/api/loans/5/renew")):
            find_loan_row(page, 5).locator("button", has_text="Gia hạn").click()
            page.wait_for_selector("#renew-title")
            page.locator(".modal-panel input[type='number']").fill("3")
            page.locator(".modal-panel button[type='submit']").click()
        page.wait_for_selector("#history-title")
        page.locator(".modal-panel button", has_text="Đóng").click()

        # Renew #5 2nd time (+2d -> 2026-12-29) — must SUCCEED
        with page.expect_response(lambda r: r.url.endswith("/api/loans/5/renew")):
            find_loan_row(page, 5).locator("button", has_text="Gia hạn").click()
            page.wait_for_selector("#renew-title")
            page.locator(".modal-panel input[type='number']").fill("2")
            page.locator(".modal-panel button[type='submit']").click()
        page.wait_for_selector("#history-title")
        h5_rows = page.locator(".modal-panel tbody tr").count()
        assert h5_rows == 2, f"Expected 2 history entries for loan #5, got {h5_rows}"
        page.locator(".modal-panel button", has_text="Đóng").click()

        # Attempt 3rd renewal on #5 (+1d) — must return 409 error banner
        with page.expect_response(lambda r: r.url.endswith("/api/loans/5/renew")):
            find_loan_row(page, 5).locator("button", has_text="Gia hạn").click()
            page.wait_for_selector("#renew-title")
            page.locator(".modal-panel input[type='number']").fill("1")
            page.locator(".modal-panel button[type='submit']").click()
        page.wait_for_selector(".banner.err")
        renew3_err = page.text_content(".banner.err")
        assert "Maximum renewal count" in renew3_err or "2" in renew3_err, f"Unexpected 3rd renewal error: {renew3_err}"
        page.locator(".modal-panel button", has_text="Đóng").click()

        # Reload browser and confirm BOTH #5 (2 entries) and #6 (1 entry) persist from MySQL!
        page.reload(wait_until="networkidle")
        wait_for_loan_rows(page)

        with page.expect_response(lambda r: r.url.endswith("/api/loans/5")):
            find_loan_row(page, 5).locator("button", has_text="Lịch sử").click()
        page.wait_for_selector("#history-title")
        assert page.locator(".modal-panel tbody tr").count() == 2, "#5 history did not persist 2 entries after reload"
        page.locator(".modal-panel button", has_text="Đóng").click()

        with page.expect_response(lambda r: r.url.endswith("/api/loans/6")):
            find_loan_row(page, 6).locator("button", has_text="Lịch sử").click()
        page.wait_for_selector("#history-title")
        h6_persisted = page.locator(".modal-panel").text_content()
        assert (
            "2026-12-19" in h6_persisted
            and "2026-12-29" in h6_persisted
            and "15.000 VND" in h6_persisted
            and "2026-12-22" in h6_persisted
        ), f"#6 history did not persist after reload: {h6_persisted}"
        shot4 = SCREENSHOT_DIR / "04-section-4-2-renew-history-reload.png"
        page.screenshot(path=str(shot4), full_page=False)
        saved_screenshots.append(shot4)
        page.locator(".modal-panel button", has_text="Đóng").click()
        print("[PASS] 04 section 4.2 renew & history reload: #6 fine 15.000 VND, #5 2nd OK & 3rd 409, persisted after reload")

        # 05. Section 4.3: Return #5 (MINOR_DAMAGE), #7 (GOOD, 7d late -> 0 pts floor), #8 (GOOD, 22d late -> cap 79.000)
        find_loan_row(page, 5).locator("button", has_text="Trả sách").click()
        page.wait_for_selector("#return-title")
        page.locator(".modal-panel select").select_option("MINOR_DAMAGE")
        with page.expect_response(lambda r: r.url.endswith("/api/members")):
            page.locator(".modal-panel button[type='submit']").click()
        page.wait_for_selector(".banner.ok")
        ret5_banner = page.text_content(".banner.ok")
        assert "17.200 VND" in ret5_banner and "-5 điểm" in ret5_banner, f"Unexpected #5 return banner: {ret5_banner}"
        page.wait_for_timeout(150)
        assert "Nguyen Thu Trang (35 điểm)" in page.locator("select[aria-label='Lọc theo thành viên']").text_content()

        find_loan_row(page, 7).locator("button", has_text="Trả sách").click()
        page.wait_for_selector("#return-title")
        page.locator(".modal-panel select").select_option("GOOD")
        with page.expect_response(lambda r: r.url.endswith("/api/members")):
            page.locator(".modal-panel button[type='submit']").click()
        page.wait_for_selector(".banner.ok")
        ret7_banner = page.text_content(".banner.ok")
        assert "33.000 VND" in ret7_banner and "-8 điểm" in ret7_banner, f"Unexpected #7 return banner: {ret7_banner}"
        page.wait_for_timeout(150)
        assert "Vo Thanh Tam (0 điểm)" in page.locator("select[aria-label='Lọc theo thành viên']").text_content()

        find_loan_row(page, 8).locator("button", has_text="Trả sách").click()
        page.wait_for_selector("#return-title")
        page.locator(".modal-panel select").select_option("GOOD")
        with page.expect_response(lambda r: r.url.endswith("/api/members")):
            page.locator(".modal-panel button[type='submit']").click()
        page.wait_for_selector(".banner.ok")
        ret8_banner = page.text_content(".banner.ok")
        assert "79.000 VND" in ret8_banner and "-10 điểm" in ret8_banner, f"Unexpected #8 return banner: {ret8_banner}"

        shot5 = SCREENSHOT_DIR / "05-section-4-3-return-minor-damage.png"
        page.screenshot(path=str(shot5), full_page=True)
        saved_screenshots.append(shot5)
        print("[PASS] 05 section 4.3 returns: #5 MINOR_DAMAGE (17.200 VND, -5 pts), #7 (33.000, 0 pts floor), #8 (79.000 cap)")

        # 06. Section 4.3: Member Report 2026-12-01..2026-12-21
        report_section = page.locator("section[aria-labelledby='report-heading']")
        report_section.locator("input[type='date']").nth(0).fill("2026-12-01")
        report_section.locator("input[type='date']").nth(1).fill("2026-12-21")
        with page.expect_response(lambda r: "/api/reports/members" in r.url):
            report_section.locator("button[type='submit']").click()
        report_section.locator("tbody tr").first.wait_for()
        report_rows = report_section.locator("tbody tr")
        assert report_rows.count() == 4, f"Expected 4 members in report, got {report_rows.count()}"
        assert "Nguyen Thu Trang" in report_rows.nth(0).text_content() and "0 VND" in report_rows.nth(0).text_content()
        assert "Le Minh Khoa" in report_rows.nth(1).text_content() and "70.000 VND" in report_rows.nth(1).text_content()
        assert "Pham Bao Ngoc" in report_rows.nth(2).text_content() and "56.000 VND" in report_rows.nth(2).text_content()
        assert "Tran Duc Huy" in report_rows.nth(3).text_content() and "10.000 VND" in report_rows.nth(3).text_content()
        report_section.scroll_into_view_if_needed()
        shot6 = SCREENSHOT_DIR / "06-section-4-3-member-report.png"
        page.screenshot(path=str(shot6), full_page=False)
        saved_screenshots.append(shot6)
        print("[PASS] 06 section 4.3 member report: 4 members sorted ascending, TV#3=56.000 VND")

        browser.close()

    unexpected_console = [e for e in console_errors if "409" not in e]
    print(f"CHROME_CHANNEL={browser_channel}")
    print(f"SCREENSHOTS_COUNT={len(saved_screenshots)}")
    for s in saved_screenshots:
        print(f"  SAVED: {s.relative_to(REPO_ROOT).as_posix()}")
    print(f"CONSOLE_ERRORS_TOTAL={len(console_errors)} (expected HTTP 409 negative checks: {len(console_errors) - len(unexpected_console)}) UNEXPECTED={len(unexpected_console)}")
    if favicon_404:
        print(f"PREEXISTING_FAVICON_404={len(favicon_404)} ({favicon_404[0]})")
    print(f"PAGE_ERRORS={len(page_errors)}")
    print(f"SERVER_5XX={len(server_errors)}")
    if unexpected_console or page_errors or server_errors:
        print("UNEXPECTED_CONSOLE:", unexpected_console)
        print("PAGE_ERRORS_DETAIL:", page_errors)
        print("SERVER_5XX_DETAIL:", server_errors)
        sys.exit(1)
    print("E2E_SUITE_RESULT=PASS")


if __name__ == "__main__":
    main()
