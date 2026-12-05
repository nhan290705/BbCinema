"use strict";

/* Báo cáo doanh thu trên trang tổng quan Admin: dữ liệu từ GET /api/admin/reports/revenue, biểu đồ SVG tự vẽ (không thư viện). */
(() => {
  if (document.body.dataset.adminPage !== "dashboard") return;
  const $ = (id) => document.getElementById(id);
  const vnd = new Intl.NumberFormat("vi-VN", { style: "currency", currency: "VND", maximumFractionDigits: 0 });
  const count = new Intl.NumberFormat("vi-VN");
  const compact = new Intl.NumberFormat("vi-VN", { notation: "compact", maximumFractionDigits: 1 });
  const percent = new Intl.NumberFormat("vi-VN", { style: "percent", maximumFractionDigits: 1 });
  const SVG = "http://www.w3.org/2000/svg";
  const titles = { DAY: "theo ngày", WEEK: "theo tuần", MONTH: "theo tháng" };
  const state = { report: null, epoch: 0 };

  const make = (tag, className, text) => { const node = document.createElement(tag); if (className) node.className = className; if (text !== undefined) node.textContent = text; return node; };
  const svg = (tag, attrs = {}) => { const node = document.createElementNS(SVG, tag); for (const [key, value] of Object.entries(attrs)) node.setAttribute(key, value); return node; };
  const iso = (date) => `${date.getFullYear()}-${String(date.getMonth() + 1).padStart(2, "0")}-${String(date.getDate()).padStart(2, "0")}`;
  const dm = (value) => `${value.slice(8, 10)}/${value.slice(5, 7)}`;
  const dmy = (value) => `${dm(value)}/${value.slice(0, 4)}`;
  const pct = (value) => value == null ? "—" : percent.format(value);
  function today() { const parts = new Intl.DateTimeFormat("en-CA", { timeZone: "Asia/Ho_Chi_Minh" }).format(new Date()); return new Date(`${parts}T00:00:00`); }
  function periodLabel(bucket, groupBy) {
    if (groupBy === "MONTH") return `Tháng ${bucket.start.slice(5, 7)}/${bucket.start.slice(0, 4)}`;
    if (groupBy === "WEEK") return `${dm(bucket.start)} – ${dm(bucket.end)}`;
    return dmy(bucket.start);
  }
  function shortLabel(bucket, groupBy) { return groupBy === "MONTH" ? `${bucket.start.slice(5, 7)}/${bucket.start.slice(2, 4)}` : dm(bucket.start); }

  function applyPreset() {
    const preset = $("revenue-preset").value; if (preset === "custom") return;
    const end = today(), start = new Date(end);
    if (preset === "month") start.setDate(1); else start.setDate(start.getDate() - Number(preset) + 1);
    $("revenue-from").value = iso(start); $("revenue-to").value = iso(end);
    $("revenue-group").value = preset === "365" ? "MONTH" : preset === "90" ? "WEEK" : "DAY";
  }

  async function getJson(path) {
    const response = await fetch(path, { credentials: "same-origin", headers: { Accept: "application/json" } });
    if (response.status === 401) { location.replace("/login"); throw new Error("Phiên đăng nhập đã hết hạn."); }
    let body = null; try { body = await response.json(); } catch (_) { /* Thông báo chung bên dưới. */ }
    if (!response.ok) throw new Error(body?.message || `Không tải được báo cáo (mã ${response.status}). Vui lòng thử lại.`);
    return body;
  }

  async function load() {
    const from = $("revenue-from").value, to = $("revenue-to").value;
    if (!from || !to) return;
    if (from > to) { showMessage("Ngày bắt đầu phải trước hoặc bằng ngày kết thúc."); return; }
    const epoch = ++state.epoch;
    const query = new URLSearchParams({ from, to, groupBy: $("revenue-group").value });
    if ($("revenue-cinema").value) query.set("cinemaId", $("revenue-cinema").value);
    $("revenue-body").setAttribute("aria-busy", "true"); $("revenue-csv").disabled = true;
    try {
      const report = await getJson(`/api/admin/reports/revenue?${query}`);
      if (epoch !== state.epoch) return;
      state.report = report; $("revenue-message").hidden = true; render(report);
    } catch (error) {
      if (epoch !== state.epoch) return;
      showMessage(error.message || "Không thể kết nối máy chủ.");
      if (!state.report) $("revenue-chart").replaceChildren(make("p", "admin-empty", "Chưa có dữ liệu để hiển thị."));
    } finally {
      if (epoch === state.epoch) { $("revenue-body").setAttribute("aria-busy", "false"); $("revenue-csv").disabled = !state.report; }
    }
  }
  function showMessage(text) { $("revenue-message").textContent = text; $("revenue-message").classList.add("error"); $("revenue-message").hidden = false; }

  function render(report) {
    const t = report.totals;
    $("kpi-revenue").textContent = vnd.format(t.revenue);
    $("kpi-revenue-note").textContent = `${count.format(t.orders)} đơn đã thanh toán · ${dmy(report.from)} – ${dmy(report.to)}`;
    $("kpi-tickets").textContent = count.format(t.tickets);
    $("kpi-orders").textContent = `Tiền vé ${vnd.format(t.ticketRevenue)}`;
    $("kpi-occupancy").textContent = pct(t.occupancy);
    $("kpi-showtimes").textContent = t.capacity ? `${count.format(t.soldSeats)}/${count.format(t.capacity)} ghế · ${count.format(t.showtimes)} suất` : "Chưa có suất chiếu trong kỳ";
    $("kpi-occupancy-bar").style.width = `${Math.min(100, Math.round((t.occupancy || 0) * 100))}%`;
    $("kpi-products").textContent = vnd.format(t.productRevenue);
    $("kpi-discount").textContent = Number(t.discount) > 0 ? `Ưu đãi & điểm đã giảm ${vnd.format(t.discount)}` : "Không có ưu đãi trong kỳ";
    $("revenue-chart-title").textContent = `Doanh thu thực thu ${titles[report.groupBy] || ""}`;
    $("revenue-chart-range").textContent = `${dmy(report.from)} – ${dmy(report.to)}`;
    chart(report); table(report);
    ranking($("revenue-movies"), report.movies.slice(0, 8), (row) => Number(row.ticketRevenue), (row) => row.title,
      (row) => `${count.format(row.tickets)} vé · ${row.showtimes ? `${count.format(row.showtimes)} suất · lấp đầy ${pct(row.occupancy)}` : "không có suất trong kỳ"}`,
      "Chưa có vé nào được bán trong khoảng này.");
    ranking($("revenue-cinemas"), report.cinemas, (row) => Number(row.revenue), (row) => row.name,
      (row) => `${count.format(row.tickets)} vé · ${count.format(row.orders)} đơn · lấp đầy ${pct(row.occupancy)}`,
      "Chưa có rạp nào có doanh thu hoặc suất chiếu trong khoảng này.");
  }

  /* Biểu đồ cột một chuỗi: cột ≤ 24px, bo 4px ở đầu dữ liệu, vuông ở trục; lưới mảnh; chỉ ghi số ở cột cao nhất; tooltip khi rê/tab. */
  function chart(report) {
    const host = $("revenue-chart"), rows = report.series, groupBy = report.groupBy;
    const width = Math.max(320, host.clientWidth || 720), height = 260, m = { top: 24, right: 12, bottom: 30, left: 56 };
    const plotW = width - m.left - m.right, plotH = height - m.top - m.bottom;
    const values = rows.map((row) => Number(row.revenue));
    const max = Math.max(0, ...values), step = niceStep(max / 4 || 1), top = Math.max(step * 4, step * Math.ceil(max / step));
    const y = (value) => m.top + plotH - (value / top) * plotH, band = plotW / Math.max(1, rows.length);
    const barW = Math.max(2, Math.min(24, band * 0.62));
    const root = svg("svg", { viewBox: `0 0 ${width} ${height}`, width, height, role: "img", "aria-label": `Biểu đồ cột doanh thu ${titles[groupBy]}, cao nhất ${vnd.format(max)}` });
    for (let tick = 0; tick <= top + 1e-6; tick += step) {
      const yy = Math.round(y(tick)) + 0.5;
      root.append(svg("line", { x1: m.left, x2: width - m.right, y1: yy, y2: yy, class: tick === 0 ? "rv-axis" : "rv-grid" }));
      const label = svg("text", { x: m.left - 8, y: yy + 4, "text-anchor": "end", class: "rv-tick" }); label.textContent = tick === 0 ? "0" : compact.format(tick); root.append(label);
    }
    const every = Math.max(1, Math.ceil(rows.length / Math.max(1, Math.floor(plotW / 58))));
    const peak = values.indexOf(max);
    const tooltip = make("div", "rv-tooltip"); tooltip.hidden = true; tooltip.setAttribute("role", "status");
    rows.forEach((row, index) => {
      const value = values[index], cx = m.left + band * index + band / 2, x = cx - barW / 2;
      const group = svg("g", { class: "rv-bar", tabindex: "0", "aria-label": `${periodLabel(row, groupBy)}: ${vnd.format(value)}, ${row.tickets} vé, ${row.orders} đơn` });
      group.append(svg("rect", { x: m.left + band * index, y: m.top, width: band, height: plotH, class: "rv-hit" }));
      if (value > 0) {
        const h = Math.max(1, (value / top) * plotH), r = Math.min(4, h, barW / 2), base = m.top + plotH, yTop = base - h;
        group.append(svg("path", { class: "rv-mark", d: `M${x},${base}V${yTop + r}Q${x},${yTop} ${x + r},${yTop}H${x + barW - r}Q${x + barW},${yTop} ${x + barW},${yTop + r}V${base}Z` }));
      }
      if (index % every === 0 || index === rows.length - 1 && rows.length <= 12) {
        const label = svg("text", { x: cx, y: height - 10, "text-anchor": "middle", class: "rv-tick" }); label.textContent = shortLabel(row, groupBy); root.append(label);
      }
      if (index === peak && max > 0) {
        const label = svg("text", { x: Math.min(Math.max(cx, m.left + 30), width - m.right - 30), y: y(value) - 7, "text-anchor": "middle", class: "rv-value" });
        label.textContent = compact.format(value); root.append(label);
      }
      const show = (clientX) => {
        tooltip.replaceChildren(make("strong", "", vnd.format(value)), make("span", "rv-tip-title", periodLabel(row, groupBy)),
          make("span", "", `Tiền vé ${vnd.format(row.ticketRevenue)}`), make("span", "", `Bắp & nước ${vnd.format(row.productRevenue)}`),
          ...(Number(row.discount) > 0 ? [make("span", "", `Ưu đãi −${vnd.format(row.discount)}`)] : []),
          make("span", "", `${count.format(row.orders)} đơn · ${count.format(row.tickets)} vé`));
        tooltip.hidden = false;
        const box = host.getBoundingClientRect(), left = clientX == null ? cx : clientX - box.left;
        tooltip.style.left = `${Math.min(Math.max(8, left + 12), Math.max(8, box.width - tooltip.offsetWidth - 8))}px`;
        tooltip.style.top = `${Math.max(4, y(value) - 70)}px`;
        group.classList.add("active");
      };
      const hide = () => { tooltip.hidden = true; group.classList.remove("active"); };
      group.addEventListener("pointermove", (event) => show(event.clientX)); group.addEventListener("pointerleave", hide);
      group.addEventListener("focus", () => show(null)); group.addEventListener("blur", hide);
      root.append(group);
    });
    host.replaceChildren(root, tooltip);
    if (!report.totals.orders) host.append(make("p", "rv-empty-note", "Chưa có đơn thanh toán trong khoảng này. Thử chọn khoảng thời gian dài hơn."));
  }
  function niceStep(raw) {
    const power = 10 ** Math.floor(Math.log10(raw)), unit = raw / power;
    return (unit <= 1 ? 1 : unit <= 2 ? 2 : unit <= 2.5 ? 2.5 : unit <= 5 ? 5 : 10) * power;
  }
  function table(report) {
    const body = $("revenue-table"); body.replaceChildren();
    for (const row of report.series) {
      const tr = make("tr");
      for (const text of [periodLabel(row, report.groupBy), vnd.format(row.revenue), vnd.format(row.ticketRevenue), vnd.format(row.productRevenue), vnd.format(row.discount), count.format(row.orders), count.format(row.tickets)]) tr.append(make("td", "", text));
      body.append(tr);
    }
  }
  /* Xếp hạng bằng thanh ngang một màu, giá trị ghi ở đầu thanh; mọi số đều hiển thị nên không cần tooltip. */
  function ranking(list, rows, value, name, detail, empty) {
    list.replaceChildren();
    if (!rows.length) { list.append(make("li", "admin-empty", empty)); return; }
    const max = Math.max(1, ...rows.map(value));
    for (const row of rows) {
      const item = make("li"), head = make("div", "rv-rank-head");
      head.append(make("span", "rv-rank-name", name(row)), make("strong", "", vnd.format(value(row))));
      const track = make("span", "rv-rank-track"), fill = make("span", "rv-rank-fill"); fill.style.width = `${Math.max(value(row) > 0 ? 2 : 0, (value(row) / max) * 100)}%`; track.append(fill);
      item.append(head, track, make("small", "", detail(row))); list.append(item);
    }
  }

  function downloadCsv() {
    const report = state.report; if (!report) return;
    const cell = (value) => { const text = String(value ?? ""); return /[",\n;]/.test(text) ? `"${text.replaceAll('"', '""')}"` : text; };
    const lines = [];
    const push = (...values) => lines.push(values.map(cell).join(","));
    push("BÁO CÁO DOANH THU BB CINEMA", `${report.from} đến ${report.to}`, `Nhóm: ${titles[report.groupBy]}`, report.cinemaId ? `Rạp #${report.cinemaId}` : "Tất cả rạp");
    push(); push("Kỳ bắt đầu", "Kỳ kết thúc", "Doanh thu thực thu", "Tiền vé", "Bắp & nước", "Ưu đãi", "Số đơn", "Số vé");
    for (const row of report.series) push(row.start, row.end, row.revenue, row.ticketRevenue, row.productRevenue, row.discount, row.orders, row.tickets);
    push("Tổng", "", report.totals.revenue, report.totals.ticketRevenue, report.totals.productRevenue, report.totals.discount, report.totals.orders, report.totals.tickets);
    push(); push("Phim", "Tiền vé", "Số vé", "Số suất trong kỳ", "Tỷ lệ lấp đầy (%)");
    for (const row of report.movies) push(row.title, row.ticketRevenue, row.tickets, row.showtimes, row.occupancy == null ? "" : (row.occupancy * 100).toFixed(1));
    push(); push("Rạp", "Doanh thu thực thu", "Số đơn", "Số vé", "Số suất trong kỳ", "Tỷ lệ lấp đầy (%)");
    for (const row of report.cinemas) push(row.name, row.revenue, row.orders, row.tickets, row.showtimes, row.occupancy == null ? "" : (row.occupancy * 100).toFixed(1));
    const url = URL.createObjectURL(new Blob(["﻿" + lines.join("\r\n")], { type: "text/csv;charset=utf-8" }));
    const link = make("a"); link.href = url; link.download = `bbcinema-doanh-thu_${report.from}_${report.to}.csv`; document.body.append(link); link.click(); link.remove();
    setTimeout(() => URL.revokeObjectURL(url), 1000);
  }

  async function start() {
    const user = await window.bbcinemaAdminReady;
    if (!user || user.role !== "ADMIN") return;
    applyPreset();
    $("revenue-preset").addEventListener("change", () => { applyPreset(); void load(); });
    for (const id of ["revenue-from", "revenue-to"]) $(id).addEventListener("change", () => { $("revenue-preset").value = "custom"; void load(); });
    for (const id of ["revenue-group", "revenue-cinema"]) $(id).addEventListener("change", () => void load());
    $("revenue-filters").addEventListener("submit", (event) => { event.preventDefault(); void load(); });
    $("revenue-csv").addEventListener("click", downloadCsv);
    let width = 0; new ResizeObserver(() => { const next = $("revenue-chart").clientWidth; if (state.report && Math.abs(next - width) > 8) { width = next; chart(state.report); } }).observe($("revenue-chart"));
    try {
      const cinemas = await getJson("/api/cinemas");
      for (const cinema of cinemas) { const option = make("option", "", cinema.cinemaName); option.value = cinema.id; $("revenue-cinema").append(option); }
    } catch (_) { /* Bộ lọc rạp không bắt buộc; báo cáo vẫn xem được cho toàn hệ thống. */ }
    await load();
  }
  void start();
})();
