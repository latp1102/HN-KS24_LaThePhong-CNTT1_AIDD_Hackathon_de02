import { useEffect, useState } from "react";
import {
  createRental,
  extendRental,
  fetchDevices,
  fetchHealth,
  fetchRentalDetail,
  fetchRentals,
  fetchReturnReport,
  pickUpRental,
  returnRental,
} from "./api/rentalsApi";

const INITIAL_FORM = {
  deviceId: "1",
  customerName: "",
  startDate: "2026-12-24",
  endDate: "2026-12-25",
};

const STATUS_LABELS = {
  RESERVED: "Đã đặt",
  PICKED_UP: "Đang thuê",
  RETURNED: "Đã trả",
  CANCELLED: "Đã huỷ",
};

const CATEGORY_LABELS = {
  CAMERA: "CAMERA",
  LENS: "LENS",
};

const money = (value) => `${Number(value || 0).toLocaleString("vi-VN")} VND`;

function addDaysToIso(isoDate, days) {
  if (!isoDate) return "";
  const [year, month, day] = isoDate.split("-").map(Number);
  const dt = new Date(Date.UTC(year, month - 1, day + days));
  return dt.toISOString().slice(0, 10);
}

export default function App() {
  const [today, setToday] = useState("...");
  const [devices, setDevices] = useState([]);
  const [rentals, setRentals] = useState([]);
  const [loadingList, setLoadingList] = useState(false);
  const [submitting, setSubmitting] = useState(false);

  const [form, setForm] = useState(INITIAL_FORM);
  const [filters, setFilters] = useState({ status: "", category: "", date: "" });
  const [banner, setBanner] = useState(null);

  const [extendingRental, setExtendingRental] = useState(null);
  const [newEndDate, setNewEndDate] = useState("");

  const [historyState, setHistoryState] = useState(null);
  const [loadingHistory, setLoadingHistory] = useState(false);

  const [returningRental, setReturningRental] = useState(null);
  const [damageFeeInput, setDamageFeeInput] = useState("0");

  const [reportRange, setReportRange] = useState({ from: "2026-12-01", to: "2026-12-21" });
  const [reportData, setReportData] = useState(null);
  const [loadingReport, setLoadingReport] = useState(false);

  async function refreshList(nextFilters = filters) {
    setLoadingList(true);
    try {
      const [healthData, rentalsData] = await Promise.all([
        fetchHealth(),
        fetchRentals(nextFilters),
      ]);
      setToday(healthData.today);
      setRentals(rentalsData.rentals || []);
    } catch (err) {
      setBanner({ type: "err", text: err.message });
    } finally {
      setLoadingList(false);
    }
  }

  async function loadReport(range = reportRange) {
    setLoadingReport(true);
    try {
      const data = await fetchReturnReport(range.from, range.to);
      setReportData(data);
    } catch (err) {
      setReportData(null);
      setBanner({ type: "err", text: err.message });
    } finally {
      setLoadingReport(false);
    }
  }

  useEffect(() => {
    refreshList();
    fetchDevices()
      .then((data) => {
        const list = data.devices || [];
        setDevices(list);
        if (list.length > 0) {
          setForm((prev) => ({ ...prev, deviceId: String(list[0].id) }));
        }
      })
      .catch((err) => setBanner({ type: "err", text: err.message }));
    loadReport({ from: "2026-12-01", to: "2026-12-21" });
  }, []);

  async function handleCreate(event) {
    event.preventDefault();
    setSubmitting(true);
    try {
      const data = await createRental({ ...form, deviceId: Number(form.deviceId) });
      setBanner({ type: "ok", text: `Đã tạo đơn #${data.rental.id}` });
      setForm((prev) => ({ ...INITIAL_FORM, deviceId: prev.deviceId }));
      await refreshList();
    } catch (err) {
      setBanner({ type: "err", text: err.message });
    } finally {
      setSubmitting(false);
    }
  }

  function changeFilter(field, value) {
    const next = { ...filters, [field]: value };
    setFilters(next);
    refreshList(next);
  }

  function resetFilters() {
    const next = { status: "", category: "", date: "" };
    setFilters(next);
    refreshList(next);
  }

  async function handlePickup(rental) {
    setSubmitting(true);
    try {
      const data = await pickUpRental(rental.id);
      setBanner({
        type: "ok",
        text: `Đã nhận máy cho đơn #${data.rental.id} (${data.rental.device?.name})`,
      });
      await refreshList();
    } catch (err) {
      setBanner({ type: "err", text: err.message });
    } finally {
      setSubmitting(false);
    }
  }

  function openExtendPanel(rental) {
    setReturningRental(null);
    setExtendingRental(rental);
    setNewEndDate(addDaysToIso(rental.endDate, 1));
  }

  async function handleExtendSubmit(event) {
    event.preventDefault();
    if (!extendingRental) return;
    setSubmitting(true);
    try {
      const data = await extendRental(extendingRental.id, newEndDate);
      setBanner({
        type: "ok",
        text: `Đã gia hạn đơn #${data.rental.id} đến ${data.rental.endDate} · Phí gia hạn: ${money(data.fee)}`,
      });
      setHistoryState({ rental: data.rental, history: data.history || [] });
      setExtendingRental(null);
      await refreshList();
    } catch (err) {
      setBanner({ type: "err", text: err.message });
    } finally {
      setSubmitting(false);
    }
  }

  async function handleViewHistory(rental) {
    setLoadingHistory(true);
    try {
      const data = await fetchRentalDetail(rental.id);
      setHistoryState({ rental: data.rental, history: data.history || [] });
    } catch (err) {
      setBanner({ type: "err", text: err.message });
    } finally {
      setLoadingHistory(false);
    }
  }

  function openReturnPanel(rental) {
    setExtendingRental(null);
    setReturningRental(rental);
    setDamageFeeInput("0");
  }

  async function handleReturnSubmit(event) {
    event.preventDefault();
    if (!returningRental) return;
    setSubmitting(true);
    const trimmed = damageFeeInput.trim();
    const damageFeePayload =
      trimmed === "" ? 0 : /^-?\d+$/.test(trimmed) ? Number(trimmed) : trimmed;

    try {
      const data = await returnRental(returningRental.id, damageFeePayload);
      const r = data.rental;
      setBanner({
        type: "ok",
        text: `Đã trả máy đơn #${r.id} · Phí trễ: ${money(r.lateFee)} · Hư hỏng: ${money(
          r.damageFee
        )} · Hoàn cọc: ${money(r.refundAmount)} · Thu thêm: ${money(r.extraCharge)}`,
      });
      setReturningRental(null);
      if (historyState?.rental?.id === r.id) {
        setHistoryState((prev) => (prev ? { ...prev, rental: r } : null));
      }
      await Promise.all([refreshList(), loadReport(reportRange)]);
    } catch (err) {
      setBanner({ type: "err", text: err.message });
    } finally {
      setSubmitting(false);
    }
  }

  function handleReportSubmit(event) {
    event.preventDefault();
    loadReport(reportRange);
  }

  return (
    <div>
      <h1>LensHub</h1>
      <div className="meta">Quản lý thuê thiết bị chụp ảnh · Ngày hệ thống: {today}</div>

      {banner && <div className={`banner ${banner.type}`}>{banner.text}</div>}

      <div className="card">
        <h3>Tạo đơn thuê</h3>
        <form className="form-grid" onSubmit={handleCreate}>
          <select value={form.deviceId} onChange={(e) => setForm({ ...form, deviceId: e.target.value })}>
            {devices.map((device) => (
              <option key={device.id} value={device.id}>
                {device.name} [{device.category}] ({money(device.dailyRate)}/ngày)
              </option>
            ))}
          </select>
          <input
            placeholder="Tên khách"
            value={form.customerName}
            onChange={(e) => setForm({ ...form, customerName: e.target.value })}
          />
          <span />
          <label>
            Từ ngày{" "}
            <input
              type="date"
              value={form.startDate}
              onChange={(e) => setForm({ ...form, startDate: e.target.value })}
            />
          </label>
          <label>
            Đến ngày{" "}
            <input
              type="date"
              value={form.endDate}
              onChange={(e) => setForm({ ...form, endDate: e.target.value })}
            />
          </label>
          <button type="submit" disabled={submitting}>
            Tạo đơn
          </button>
        </form>
      </div>

      <div className="card">
        <h3>Danh sách đơn thuê</h3>
        <div className="filter-row">
          <select value={filters.status} onChange={(e) => changeFilter("status", e.target.value)}>
            <option value="">Tất cả trạng thái</option>
            {Object.entries(STATUS_LABELS).map(([value, label]) => (
              <option key={value} value={value}>
                {label}
              </option>
            ))}
          </select>
          <select value={filters.category} onChange={(e) => changeFilter("category", e.target.value)}>
            <option value="">Tất cả loại</option>
            {Object.entries(CATEGORY_LABELS).map(([value, label]) => (
              <option key={value} value={value}>
                {label}
              </option>
            ))}
          </select>
          <label>
            Đang thuê vào ngày{" "}
            <input
              type="date"
              value={filters.date}
              onChange={(e) => changeFilter("date", e.target.value)}
            />
          </label>
          <button type="button" className="secondary" onClick={resetFilters}>
            Xoá lọc
          </button>
        </div>

        {loadingList ? (
          <div className="empty-state">Đang tải danh sách đơn thuê...</div>
        ) : rentals.length === 0 ? (
          <div className="empty-state">Không có đơn thuê phù hợp bộ lọc.</div>
        ) : (
          <div className="table-wrap">
            <table>
              <thead>
                <tr>
                  <th>ID</th>
                  <th>Thiết bị</th>
                  <th>Khách</th>
                  <th>Thời gian</th>
                  <th>Tiền thuê</th>
                  <th>Cọc</th>
                  <th>Trạng thái & Quyết toán</th>
                  <th>Thao tác</th>
                </tr>
              </thead>
              <tbody>
                {rentals.map((rental) => (
                  <tr key={rental.id}>
                    <td>{rental.id}</td>
                    <td>
                      <div>{rental.device?.name}</div>
                      <span className="badge">{rental.device?.category}</span>
                    </td>
                    <td>{rental.customerName}</td>
                    <td>
                      <div>
                        {rental.startDate} → {rental.endDate}
                      </div>
                      {rental.extensionCount > 0 && (
                        <div className="subtext">Đã gia hạn: {rental.extensionCount}/2 lần</div>
                      )}
                    </td>
                    <td>
                      <div>{money(rental.rentalFee + rental.extensionFee)}</div>
                      {rental.extensionFee > 0 && (
                        <div className="subtext">
                          Gốc: {money(rental.rentalFee)} + GH: {money(rental.extensionFee)}
                        </div>
                      )}
                    </td>
                    <td>{money(rental.deposit)}</td>
                    <td>
                      <div>{STATUS_LABELS[rental.status] || rental.status}</div>
                      {rental.status === "RETURNED" && (
                        <div className="subtext">
                          Trả: {rental.returnedDate} · Trễ: {money(rental.lateFee)} · Hư:{" "}
                          {money(rental.damageFee)} · Hoàn: {money(rental.refundAmount)}
                          {rental.extraCharge > 0 ? ` · Thu thêm: ${money(rental.extraCharge)}` : ""}
                        </div>
                      )}
                    </td>
                    <td>
                      <div className="actions">
                        {rental.status === "RESERVED" && (
                          <button
                            type="button"
                            disabled={submitting}
                            onClick={() => handlePickup(rental)}
                          >
                            Nhận máy
                          </button>
                        )}
                        {(rental.status === "RESERVED" || rental.status === "PICKED_UP") && (
                          <button
                            type="button"
                            className="secondary"
                            disabled={submitting}
                            onClick={() => openExtendPanel(rental)}
                          >
                            Gia hạn
                          </button>
                        )}
                        {rental.status === "PICKED_UP" && (
                          <button
                            type="button"
                            className="warn"
                            disabled={submitting}
                            onClick={() => openReturnPanel(rental)}
                          >
                            Trả máy
                          </button>
                        )}
                        <button
                          type="button"
                          className="ghost"
                          disabled={loadingHistory}
                          onClick={() => handleViewHistory(rental)}
                        >
                          Lịch sử
                        </button>
                      </div>
                    </td>
                  </tr>
                ))}
              </tbody>
            </table>
          </div>
        )}
      </div>

      {extendingRental && (
        <div className="card">
          <h3>
            Gia hạn đơn #{extendingRental.id} — {extendingRental.device?.name} ({extendingRental.customerName})
          </h3>
          <p className="subtext">
            Ngày kết thúc hiện tại: <strong>{extendingRental.endDate}</strong> · Đã gia hạn:{" "}
            <strong>{extendingRental.extensionCount}/2</strong> · Giá ngày:{" "}
            <strong>{money(extendingRental.device?.dailyRate)}</strong>
          </p>
          <form className="inline-form" onSubmit={handleExtendSubmit}>
            <label>
              Ngày kết thúc mới{" "}
              <input
                type="date"
                value={newEndDate}
                onChange={(e) => setNewEndDate(e.target.value)}
                required
              />
            </label>
            <button type="submit" disabled={submitting}>
              Xác nhận gia hạn
            </button>
            <button
              type="button"
              className="secondary"
              onClick={() => setExtendingRental(null)}
            >
              Đóng
            </button>
          </form>
        </div>
      )}

      {returningRental && (
        <div className="card">
          <h3>
            Trả máy đơn #{returningRental.id} — {returningRental.device?.name} ({returningRental.customerName})
          </h3>
          <p className="subtext">
            Kỳ thuê: <strong>{returningRental.startDate}</strong> →{" "}
            <strong>{returningRental.endDate}</strong> · Ngày trả hệ thống:{" "}
            <strong>{today}</strong> · Tiền cọc: <strong>{money(returningRental.deposit)}</strong>
          </p>
          <form className="inline-form" onSubmit={handleReturnSubmit}>
            <label>
              Phí hư hỏng (VND){" "}
              <input
                type="text"
                inputMode="numeric"
                value={damageFeeInput}
                onChange={(e) => setDamageFeeInput(e.target.value)}
                placeholder="0"
              />
            </label>
            <button type="submit" className="warn" disabled={submitting}>
              Xác nhận trả máy
            </button>
            <button
              type="button"
              className="secondary"
              onClick={() => setReturningRental(null)}
            >
              Đóng
            </button>
          </form>
        </div>
      )}

      {(loadingHistory || historyState) && (
        <div className="card">
          <div className="card-header">
            <h3>
              Lịch sử gia hạn đơn #{historyState?.rental?.id} —{" "}
              {historyState?.rental?.device?.name}
            </h3>
            <button type="button" className="ghost" onClick={() => setHistoryState(null)}>
              Đóng
            </button>
          </div>
          {loadingHistory ? (
            <div className="empty-state">Đang tải lịch sử gia hạn...</div>
          ) : historyState.history.length === 0 ? (
            <div className="empty-state">Đơn này chưa có bản ghi gia hạn nào trong hệ thống.</div>
          ) : (
            <table>
              <thead>
                <tr>
                  <th>Lần</th>
                  <th>Ngày kết thúc cũ</th>
                  <th>Ngày kết thúc mới</th>
                  <th>Số ngày thêm</th>
                  <th>Phí gia hạn</th>
                  <th>Ngày thực hiện</th>
                </tr>
              </thead>
              <tbody>
                {historyState.history.map((item, idx) => (
                  <tr key={item.id}>
                    <td>{idx + 1}</td>
                    <td>{item.oldEndDate}</td>
                    <td>{item.newEndDate}</td>
                    <td>{item.addedDays} ngày</td>
                    <td>{money(item.fee)}</td>
                    <td>{item.createdAt}</td>
                  </tr>
                ))}
              </tbody>
            </table>
          )}
        </div>
      )}

      <div className="card">
        <h3>Báo cáo trả máy</h3>
        <form className="inline-form" onSubmit={handleReportSubmit}>
          <label>
            Từ ngày{" "}
            <input
              type="date"
              value={reportRange.from}
              onChange={(e) => setReportRange({ ...reportRange, from: e.target.value })}
            />
          </label>
          <label>
            Đến ngày{" "}
            <input
              type="date"
              value={reportRange.to}
              onChange={(e) => setReportRange({ ...reportRange, to: e.target.value })}
            />
          </label>
          <button type="submit" disabled={loadingReport}>
            Xem báo cáo
          </button>
        </form>

        {loadingReport ? (
          <div className="empty-state">Đang tải báo cáo...</div>
        ) : !reportData ? (
          <div className="empty-state">Chọn khoảng ngày hợp lệ để xem báo cáo.</div>
        ) : (
          <div className="report-grid">
            <div className="stat-box">
              <div className="stat-label">Số đơn đã trả</div>
              <div className="stat-value">{reportData.returnedCount}</div>
            </div>
            <div className="stat-box">
              <div className="stat-label">Số đơn trả trễ</div>
              <div className="stat-value">{reportData.lateCount}</div>
            </div>
            <div className="stat-box">
              <div className="stat-label">Tỷ lệ trả trễ</div>
              <div className="stat-value">{reportData.lateRate}%</div>
            </div>
            <div className="stat-box">
              <div className="stat-label">Tổng doanh thu</div>
              <div className="stat-value">{money(reportData.totalRevenue)}</div>
            </div>
          </div>
        )}
      </div>
    </div>
  );
}
