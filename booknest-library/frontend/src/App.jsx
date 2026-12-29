import { useEffect, useState } from "react";
import {
  createLoan,
  fetchBooks,
  fetchHealth,
  fetchLoanDetail,
  fetchLoans,
  fetchMemberReport,
  fetchMembers,
  pickUpLoan,
  renewLoan,
  returnLoan,
} from "./api/loansApi";

const STATUS_LABELS = {
  RESERVED: "Đã đặt",
  BORROWED: "Đang mượn",
  RETURNED: "Đã trả",
  CANCELLED: "Đã huỷ",
};

const CONDITION_LABELS = {
  GOOD: "Bình thường (GOOD)",
  MINOR_DAMAGE: "Hỏng nhẹ (MINOR_DAMAGE)",
};

const money = (value) => `${Number(value || 0).toLocaleString("vi-VN")} VND`;
const signedPoints = (value) => (value > 0 ? `+${value}` : `${value}`);

export default function App() {
  const [today, setToday] = useState("...");
  const [books, setBooks] = useState([]);
  const [members, setMembers] = useState([]);
  const [loans, setLoans] = useState([]);
  const [form, setForm] = useState({ memberId: "", bookId: "", borrowDate: "" });
  const [filters, setFilters] = useState({ status: "", keyword: "", memberId: "" });
  const [banner, setBanner] = useState(null);
  const [busyLoanId, setBusyLoanId] = useState(null);
  const [renewTarget, setRenewTarget] = useState(null);
  const [extraDays, setExtraDays] = useState("3");
  const [historyState, setHistoryState] = useState(null);
  const [returnTarget, setReturnTarget] = useState(null);
  const [returnCondition, setReturnCondition] = useState("GOOD");
  const [reportRange, setReportRange] = useState({ from: "2026-12-01", to: "2026-12-21" });
  const [reportData, setReportData] = useState(null);
  const [reportError, setReportError] = useState("");
  const [reportLoading, setReportLoading] = useState(false);

  async function refreshList(nextFilters = filters) {
    try {
      const [healthData, loansData, membersData] = await Promise.all([
        fetchHealth(),
        fetchLoans(nextFilters),
        fetchMembers(),
      ]);
      setToday(healthData.today);
      setLoans(loansData.loans);
      setMembers(membersData.members);
      setForm((prev) => ({
        memberId: prev.memberId || (membersData.members[0] ? String(membersData.members[0].id) : ""),
        bookId: prev.bookId,
        borrowDate: prev.borrowDate || healthData.today,
      }));
    } catch (err) {
      setBanner({ type: "err", text: err.message });
    }
  }

  useEffect(() => {
    refreshList();
    fetchBooks()
      .then((data) => {
        setBooks(data.books);
        setForm((prev) => ({
          ...prev,
          bookId: prev.bookId || (data.books[0] ? String(data.books[0].id) : ""),
        }));
      })
      .catch((err) => setBanner({ type: "err", text: err.message }));
  }, []);

  async function handleCreate(event) {
    event.preventDefault();
    try {
      const data = await createLoan({
        memberId: Number(form.memberId),
        bookId: Number(form.bookId),
        borrowDate: form.borrowDate,
      });
      setBanner({ type: "ok", text: `Đã tạo phiếu mượn #${data.loan.id}, hạn trả ${data.loan.dueDate}` });
      setForm({
        memberId: members[0] ? String(members[0].id) : "",
        bookId: books[0] ? String(books[0].id) : "",
        borrowDate: today !== "..." ? today : "",
      });
      await refreshList();
    } catch (err) {
      setBanner({ type: "err", text: err.message });
    }
  }

  async function handlePickUp(loanId) {
    setBusyLoanId(loanId);
    try {
      const data = await pickUpLoan(loanId);
      setBanner({
        type: "ok",
        text: `Đã nhận sách cho phiếu #${data.loan.id}. Hạn trả giữ nguyên: ${data.loan.dueDate}`,
      });
      await refreshList();
    } catch (err) {
      setBanner({ type: "err", text: err.message });
    } finally {
      setBusyLoanId(null);
    }
  }

  async function handleOpenHistory(loanId) {
    try {
      const data = await fetchLoanDetail(loanId);
      setHistoryState(data);
    } catch (err) {
      setBanner({ type: "err", text: err.message });
    }
  }

  async function handleConfirmRenew(event) {
    event.preventDefault();
    if (!renewTarget) return;
    setBusyLoanId(renewTarget.id);
    try {
      const parsedDays = Number(extraDays);
      const data = await renewLoan(renewTarget.id, parsedDays);
      setBanner({
        type: "ok",
        text: `Đã gia hạn phiếu #${data.loan.id} thêm ${parsedDays} ngày. Hạn trả mới: ${data.loan.dueDate} · Phạt gia hạn lần này: ${money(data.fine)}`,
      });
      setHistoryState({ loan: data.loan, history: data.history });
      setRenewTarget(null);
      await refreshList();
    } catch (err) {
      setBanner({ type: "err", text: err.message });
    } finally {
      setBusyLoanId(null);
    }
  }

  async function handleConfirmReturn(event) {
    event.preventDefault();
    if (!returnTarget) return;
    setBusyLoanId(returnTarget.id);
    try {
      const data = await returnLoan(returnTarget.id, returnCondition);
      const damageText =
        data.loan.damageFee > 0 ? ` · Phí hỏng nhẹ: ${money(data.loan.damageFee)}` : "";
      setBanner({
        type: "ok",
        text: `Đã trả phiếu #${data.loan.id} (${data.loan.returnCondition}). Phạt trễ: ${money(data.loan.lateFine)}${damageText} · Biến động điểm: ${signedPoints(data.loan.pointsChange)} điểm`,
      });
      setReturnTarget(null);
      await refreshList();
    } catch (err) {
      setBanner({ type: "err", text: err.message });
    } finally {
      setBusyLoanId(null);
    }
  }

  async function handleLoadReport(event) {
    event.preventDefault();
    setReportLoading(true);
    setReportError("");
    try {
      const data = await fetchMemberReport(reportRange.from, reportRange.to);
      setReportData(data);
    } catch (err) {
      setReportData(null);
      setReportError(err.message);
    } finally {
      setReportLoading(false);
    }
  }

  function changeFilter(field, value) {
    const next = { ...filters, [field]: value };
    setFilters(next);
    refreshList(next);
  }

  return (
    <main className="page-shell">
      <header className="page-header">
        <h1>BookNest</h1>
        <p className="meta">Quản lý mượn trả sách thư viện · Ngày hệ thống: <span className="tabular">{today}</span></p>
      </header>

      {banner && (
        <div className={`banner ${banner.type}`} role="status" aria-live="polite">
          <span>{banner.text}</span>
          <button
            type="button"
            className="banner-close"
            aria-label="Đóng thông báo"
            onClick={() => setBanner(null)}
          >
            Đóng
          </button>
        </div>
      )}

      <section className="card" aria-labelledby="create-heading">
        <h2 id="create-heading" className="section-title">Tạo phiếu mượn (đặt giữ sách)</h2>
        <form className="form-grid" onSubmit={handleCreate}>
          <label className="field">
            <span>Thành viên</span>
            <select
              value={form.memberId}
              onChange={(e) => setForm({ ...form, memberId: e.target.value })}
            >
              {members.map((member) => (
                <option key={member.id} value={member.id}>
                  {member.fullName} ({member.points} điểm)
                </option>
              ))}
            </select>
          </label>
          <label className="field">
            <span>Sách</span>
            <select
              value={form.bookId}
              onChange={(e) => setForm({ ...form, bookId: e.target.value })}
            >
              {books.map((book) => (
                <option key={book.id} value={book.id}>
                  {book.title}
                </option>
              ))}
            </select>
          </label>
          <label className="field">
            <span>Ngày hẹn lấy</span>
            <input
              type="date"
              value={form.borrowDate}
              onChange={(e) => setForm({ ...form, borrowDate: e.target.value })}
            />
          </label>
          <div className="form-submit">
            <button type="submit">Tạo phiếu</button>
          </div>
        </form>
      </section>

      <section className="card" aria-labelledby="loans-heading">
        <div className="section-header">
          <h2 id="loans-heading" className="section-title">Danh sách phiếu mượn</h2>
          <span className="meta tabular">{loans.length} phiếu</span>
        </div>
        <div className="filter-row">
          <select
            aria-label="Lọc theo trạng thái"
            value={filters.status}
            onChange={(e) => changeFilter("status", e.target.value)}
          >
            <option value="">Tất cả trạng thái</option>
            {Object.entries(STATUS_LABELS).map(([value, label]) => (
              <option key={value} value={value}>{label}</option>
            ))}
          </select>
          <select
            aria-label="Lọc theo thành viên"
            value={filters.memberId}
            onChange={(e) => changeFilter("memberId", e.target.value)}
          >
            <option value="">Tất cả thành viên</option>
            {members.map((member) => (
              <option key={member.id} value={member.id}>
                {member.fullName} ({member.points} điểm)
              </option>
            ))}
          </select>
          <input
            aria-label="Tìm theo tên sách"
            placeholder="Tìm theo tên sách..."
            value={filters.keyword}
            onChange={(e) => changeFilter("keyword", e.target.value)}
          />
        </div>
        <div className="table-wrap">
          <table>
            <thead>
              <tr>
                <th>ID</th>
                <th>Sách</th>
                <th>Thành viên</th>
                <th>Ngày mượn</th>
                <th>Hạn trả</th>
                <th>Gia hạn</th>
                <th>Phạt</th>
                <th>Trạng thái</th>
                <th>Thao tác</th>
              </tr>
            </thead>
            <tbody>
              {loans.length === 0 ? (
                <tr>
                  <td colSpan="9" className="empty-cell">
                    Không tìm thấy phiếu mượn phù hợp với bộ lọc hiện tại.
                  </td>
                </tr>
              ) : (
                loans.map((loan) => (
                  <tr key={loan.id}>
                    <td className="tabular">{loan.id}</td>
                    <td>{loan.book?.title}</td>
                    <td>{loan.member?.fullName}</td>
                    <td className="tabular nowrap">{loan.borrowDate}</td>
                    <td className="tabular nowrap">{loan.dueDate}</td>
                    <td className="tabular nowrap">{loan.renewalCount}/2 ({loan.renewedDays} ngày)</td>
                    <td className="tabular nowrap">
                      {money(loan.renewalFine + loan.lateFine)}
                      {loan.damageFee > 0 && (
                        <div className="sub-note">Hỏng nhẹ: {money(loan.damageFee)}</div>
                      )}
                    </td>
                    <td>
                      <span className={`status-pill status-${loan.status}`}>
                        {STATUS_LABELS[loan.status] || loan.status}
                      </span>
                    </td>
                    <td className="actions-cell">
                      <div className="actions-group">
                        {loan.status === "RESERVED" && (
                          <button
                            type="button"
                            disabled={busyLoanId === loan.id}
                            onClick={() => handlePickUp(loan.id)}
                          >
                            Nhận sách
                          </button>
                        )}
                        {loan.status === "BORROWED" && (
                          <>
                            <button
                              type="button"
                              disabled={busyLoanId === loan.id}
                              onClick={() => {
                                setRenewTarget(loan);
                                setExtraDays("3");
                              }}
                            >
                              Gia hạn
                            </button>
                            <button
                              type="button"
                              className="secondary"
                              disabled={busyLoanId === loan.id}
                              onClick={() => {
                                setReturnTarget(loan);
                                setReturnCondition("GOOD");
                              }}
                            >
                              Trả sách
                            </button>
                          </>
                        )}
                        <button
                          type="button"
                          className="ghost"
                          onClick={() => handleOpenHistory(loan.id)}
                        >
                          Lịch sử
                        </button>
                      </div>
                    </td>
                  </tr>
                ))
              )}
            </tbody>
          </table>
        </div>
      </section>

      <section className="card" aria-labelledby="report-heading">
        <h2 id="report-heading" className="section-title">Báo cáo theo thành viên</h2>
        <p className="meta">
          Chỉ tính phiếu đã trả (RETURNED) trong khoảng ngày được chọn (bao gồm cả hai đầu mút). Tổng phạt = phạt gia hạn + phạt trễ, không cộng phí hỏng nhẹ.
        </p>
        <form className="report-form" onSubmit={handleLoadReport}>
          <label className="field">
            <span>Từ ngày</span>
            <input
              type="date"
              value={reportRange.from}
              onChange={(e) => setReportRange({ ...reportRange, from: e.target.value })}
            />
          </label>
          <label className="field">
            <span>Đến ngày</span>
            <input
              type="date"
              value={reportRange.to}
              onChange={(e) => setReportRange({ ...reportRange, to: e.target.value })}
            />
          </label>
          <div className="form-submit">
            <button type="submit" disabled={reportLoading}>
              {reportLoading ? "Đang tải..." : "Xem báo cáo"}
            </button>
          </div>
        </form>

        {reportError && (
          <div className="banner err" role="alert">{reportError}</div>
        )}

        {reportData && (
          <div className="table-wrap">
            <table>
              <thead>
                <tr>
                  <th>Mã TV</th>
                  <th>Thành viên</th>
                  <th>Số phiếu đã trả</th>
                  <th>Số phiếu trả trễ</th>
                  <th>Tổng phạt</th>
                </tr>
              </thead>
              <tbody>
                {reportData.items.length === 0 ? (
                  <tr>
                    <td colSpan="5" className="empty-cell">
                      Không có phiếu trả nào trong khoảng {reportData.from} đến {reportData.to}.
                    </td>
                  </tr>
                ) : (
                  reportData.items.map((item) => (
                    <tr key={item.memberId}>
                      <td className="tabular">{item.memberId}</td>
                      <td>{item.fullName}</td>
                      <td className="tabular">{item.returnedCount}</td>
                      <td className="tabular">{item.lateCount}</td>
                      <td className="tabular nowrap">{money(item.totalFine)}</td>
                    </tr>
                  ))
                )}
              </tbody>
            </table>
          </div>
        )}
      </section>

      {renewTarget && (
        <div className="modal-backdrop" role="dialog" aria-modal="true" aria-labelledby="renew-title">
          <div className="modal-panel">
            <h3 id="renew-title">Gia hạn phiếu #{renewTarget.id}</h3>
            <p className="meta">
              {renewTarget.book?.title} · Hạn hiện tại: <span className="tabular">{renewTarget.dueDate}</span> · Đã gia hạn: <span className="tabular">{renewTarget.renewalCount}/2</span> lần
            </p>
            <form onSubmit={handleConfirmRenew}>
              <label className="field">
                <span>Số ngày gia hạn (1–7)</span>
                <input
                  type="number"
                  min="1"
                  max="7"
                  step="1"
                  value={extraDays}
                  onChange={(e) => setExtraDays(e.target.value)}
                />
              </label>
              <div className="modal-actions">
                <button type="button" className="ghost" onClick={() => setRenewTarget(null)}>
                  Đóng
                </button>
                <button type="submit" disabled={busyLoanId === renewTarget.id}>
                  Xác nhận gia hạn
                </button>
              </div>
            </form>
          </div>
        </div>
      )}

      {returnTarget && (
        <div className="modal-backdrop" role="dialog" aria-modal="true" aria-labelledby="return-title">
          <div className="modal-panel">
            <h3 id="return-title">Trả sách — phiếu #{returnTarget.id}</h3>
            <p className="meta">
              {returnTarget.book?.title} · {returnTarget.member?.fullName} · Hạn trả: <span className="tabular">{returnTarget.dueDate}</span>
            </p>
            <form onSubmit={handleConfirmReturn}>
              <label className="field">
                <span>Tình trạng sách khi trả</span>
                <select
                  value={returnCondition}
                  onChange={(e) => setReturnCondition(e.target.value)}
                >
                  {Object.entries(CONDITION_LABELS).map(([value, label]) => (
                    <option key={value} value={value}>{label}</option>
                  ))}
                </select>
              </label>
              <p className="meta policy-note">
                Quy tắc hỏng nhẹ: thu 20% giá sách (tối thiểu 10.000 VND, không vượt giá sách), không cộng điểm thưởng và trừ 5 điểm (cộng dồn với mức trừ trễ nếu có, điểm không âm).
              </p>
              <div className="modal-actions">
                <button type="button" className="ghost" onClick={() => setReturnTarget(null)}>
                  Đóng
                </button>
                <button type="submit" disabled={busyLoanId === returnTarget.id}>
                  Xác nhận trả sách
                </button>
              </div>
            </form>
          </div>
        </div>
      )}

      {historyState && (
        <div className="modal-backdrop" role="dialog" aria-modal="true" aria-labelledby="history-title">
          <div className="modal-panel modal-wide">
            <h3 id="history-title">Lịch sử gia hạn phiếu #{historyState.loan.id}</h3>
            <p className="meta">
              {historyState.loan.book?.title} · {historyState.loan.member?.fullName} · Hạn hiện tại: <span className="tabular">{historyState.loan.dueDate}</span>
            </p>
            {historyState.history.length === 0 ? (
              <p className="meta">Chưa có bản ghi lịch sử gia hạn được lưu trong cơ sở dữ liệu.</p>
            ) : (
              <div className="table-wrap">
                <table>
                  <thead>
                    <tr>
                      <th>Lần</th>
                      <th>Hạn cũ</th>
                      <th>Hạn mới</th>
                      <th>Số ngày thêm</th>
                      <th>Phạt</th>
                      <th>Ngày thực hiện</th>
                    </tr>
                  </thead>
                  <tbody>
                    {historyState.history.map((entry, idx) => (
                      <tr key={entry.id}>
                        <td className="tabular">{idx + 1}</td>
                        <td className="tabular nowrap">{entry.oldDueDate}</td>
                        <td className="tabular nowrap">{entry.newDueDate}</td>
                        <td className="tabular">+{entry.extraDays}</td>
                        <td className="tabular nowrap">{money(entry.fine)}</td>
                        <td className="tabular nowrap">{entry.renewedDate}</td>
                      </tr>
                    ))}
                  </tbody>
                </table>
              </div>
            )}
            {historyState.loan.renewalCount > historyState.history.length && (
              <p className="meta">
                Lưu ý: Phiếu này có {historyState.loan.renewalCount} lần gia hạn từ dữ liệu khởi tạo mẫu trước khi lưu lịch sử chi tiết.
              </p>
            )}
            <div className="modal-actions">
              <button type="button" className="ghost" onClick={() => setHistoryState(null)}>
                Đóng
              </button>
            </div>
          </div>
        </div>
      )}
    </main>
  );
}
