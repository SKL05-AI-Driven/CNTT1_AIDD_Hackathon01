import { useEffect, useState } from "react";
import {
  createLoan,
  fetchBooks,
  fetchHealth,
  fetchLoanDetail,
  fetchLoans,
  fetchMembers,
  pickUpLoan,
  renewLoan,
} from "./api/loansApi";

const STATUS_LABELS = {
  RESERVED: "Đã đặt",
  BORROWED: "Đang mượn",
  RETURNED: "Đã trả",
  CANCELLED: "Đã huỷ",
};

const money = (value) => `${Number(value || 0).toLocaleString("vi-VN")} VND`;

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

  function changeFilter(field, value) {
    const next = { ...filters, [field]: value };
    setFilters(next);
    refreshList(next);
  }

  return (
    <div>
      <h1>BookNest</h1>
      <div className="meta">Quản lý mượn sách thư viện · Ngày hệ thống: {today}</div>

      {banner && <div className={`banner ${banner.type}`} role="status">{banner.text}</div>}

      <div className="card">
        <h3>Tạo phiếu mượn (đặt giữ sách)</h3>
        <form className="form-grid" onSubmit={handleCreate}>
          <select
            aria-label="Thành viên tạo phiếu"
            value={form.memberId}
            onChange={(e) => setForm({ ...form, memberId: e.target.value })}
          >
            {members.map((member) => (
              <option key={member.id} value={member.id}>
                {member.fullName} ({member.points} điểm)
              </option>
            ))}
          </select>
          <select
            aria-label="Sách tạo phiếu"
            value={form.bookId}
            onChange={(e) => setForm({ ...form, bookId: e.target.value })}
          >
            {books.map((book) => (
              <option key={book.id} value={book.id}>
                {book.title}
              </option>
            ))}
          </select>
          <label>
            Ngày hẹn lấy{" "}
            <input
              type="date"
              value={form.borrowDate}
              onChange={(e) => setForm({ ...form, borrowDate: e.target.value })}
            />
          </label>
          <button type="submit">Tạo phiếu</button>
        </form>
      </div>

      <div className="card">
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
            placeholder="Tìm theo tên sách"
            value={filters.keyword}
            onChange={(e) => changeFilter("keyword", e.target.value)}
          />
        </div>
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
            {loans.map((loan) => (
              <tr key={loan.id}>
                <td>{loan.id}</td>
                <td>{loan.book?.title}</td>
                <td>{loan.member?.fullName}</td>
                <td>{loan.borrowDate}</td>
                <td>{loan.dueDate}</td>
                <td>{loan.renewalCount}/2 ({loan.renewedDays} ngày)</td>
                <td>{money(loan.renewalFine + loan.lateFine)}</td>
                <td>{STATUS_LABELS[loan.status] || loan.status}</td>
                <td>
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
                  )}{" "}
                  <button
                    type="button"
                    className="secondary"
                    onClick={() => handleOpenHistory(loan.id)}
                  >
                    Lịch sử
                  </button>
                </td>
              </tr>
            ))}
          </tbody>
        </table>
      </div>

      {renewTarget && (
        <div className="modal-backdrop" role="dialog" aria-modal="true" aria-labelledby="renew-title">
          <div className="modal-panel">
            <h3 id="renew-title">Gia hạn phiếu #{renewTarget.id}</h3>
            <p className="meta">
              {renewTarget.book?.title} · Hạn hiện tại: {renewTarget.dueDate} · Đã gia hạn: {renewTarget.renewalCount}/2 lần
            </p>
            <form onSubmit={handleConfirmRenew}>
              <label>
                Số ngày gia hạn (1–7){" "}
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
                <button type="button" className="secondary" onClick={() => setRenewTarget(null)}>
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

      {historyState && (
        <div className="modal-backdrop" role="dialog" aria-modal="true" aria-labelledby="history-title">
          <div className="modal-panel modal-wide">
            <h3 id="history-title">Lịch sử gia hạn phiếu #{historyState.loan.id}</h3>
            <p className="meta">
              {historyState.loan.book?.title} · {historyState.loan.member?.fullName} · Hạn hiện tại: {historyState.loan.dueDate}
            </p>
            {historyState.history.length === 0 ? (
              <p className="meta">Chưa có bản ghi lịch sử gia hạn được lưu trong cơ sở dữ liệu.</p>
            ) : (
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
                      <td>{idx + 1}</td>
                      <td>{entry.oldDueDate}</td>
                      <td>{entry.newDueDate}</td>
                      <td>+{entry.extraDays}</td>
                      <td>{money(entry.fine)}</td>
                      <td>{entry.renewedDate}</td>
                    </tr>
                  ))}
                </tbody>
              </table>
            )}
            {historyState.loan.renewalCount > historyState.history.length && (
              <p className="meta">
                Lưu ý: Phiếu này có {historyState.loan.renewalCount} lần gia hạn từ dữ liệu khởi tạo mẫu trước khi lưu lịch sử chi tiết.
              </p>
            )}
            <div className="modal-actions">
              <button type="button" className="secondary" onClick={() => setHistoryState(null)}>
                Đóng
              </button>
            </div>
          </div>
        </div>
      )}
    </div>
  );
}
