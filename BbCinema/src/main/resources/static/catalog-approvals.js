"use strict";

(() => {
  const manager = document.body.dataset.catalogRole === "manager";
  const endpoint = `/api/${manager ? "manager" : "admin"}/catalog-approvals`;
  const items = document.getElementById("catalog-items");
  const feedback = document.getElementById("catalog-feedback");
  const filter = document.getElementById("catalog-status");
  const titles = { MOVIE: "Phim mới", SHOWTIME: "Suất chiếu mới", ROOM: "Phòng chiếu mới", ROOM_COPY: "Bản sao phòng chiếu" };
  const statuses = { PENDING_APPROVAL: "Chờ Admin duyệt", APPROVED: "Đã duyệt · đã áp dụng", REJECTED: "Từ chối" };
  // DRAFT is how proposals were filed before Admin became the only approver; it still waits for the Admin.
  const stateOf = row => row.status === "DRAFT" ? "PENDING_APPROVAL" : row.status;
  const fields = {
    title: "Tên phim", description: "Mô tả", durationMinutes: "Thời lượng (phút)", ageRating: "Độ tuổi",
    director: "Đạo diễn", castList: "Diễn viên", releaseDate: "Ngày phát hành", genreIds: "Mã thể loại",
    posterUrl: "Poster", trailerUrl: "Trailer", movieId: "Mã phim", auditoriumId: "Mã phòng",
    startTime: "Giờ chiếu (giờ Việt Nam)", basePrice: "Giá cơ sở (đ)", prices: "Giá theo loại ghế",
    name: "Tên phòng", totalRows: "Số hàng", totalCols: "Số cột", status: "Trạng thái sau duyệt"
  };
  const stateLabels = { COMING_SOON: "Sắp chiếu", NOW_SHOWING: "Đang chiếu", ENDED: "Đã kết thúc", HIDDEN: "Ẩn",
    ACTIVE: "Hoạt động", INACTIVE: "Ngừng hoạt động", MAINTENANCE: "Bảo trì" };
  let rows = [];

  function node(tag, text, className) {
    const element = document.createElement(tag);
    if (text !== undefined) element.textContent = text;
    if (className) element.className = className;
    return element;
  }

  function announce(text, error = false) {
    feedback.classList.toggle("error", error);
    feedback.textContent = text;
    feedback.hidden = false;
  }

  async function request(path, body) {
    const options = { cache: "no-store" };
    if (body) {
      const csrf = await request("/api/auth/csrf");
      options.method = "POST";
      options.headers = { "Content-Type": "application/json", [csrf.headerName]: csrf.token };
      options.body = JSON.stringify(body);
    }
    const response = await fetch(path, options);
    const data = await response.json().catch(() => null);
    if (!response.ok) throw new Error(data?.message || "Không thể xử lý yêu cầu.");
    return data;
  }

  function detailsOf(details) {
    const list = node("dl", undefined, "catalog-details");
    for (const [key, value] of Object.entries(details)) {
      if (!fields[key] || value == null || value === "") continue;
      const content = key === "prices"
        ? value.map(item => `Loại ${item.seatTypeId} · ${Number(item.price).toLocaleString("vi-VN")} đ`).join(", ")
        : key === "startTime" ? String(value).replace("T", " ") : stateLabels[value] || String(value);
      list.append(node("dt", fields[key]), node("dd", content));
    }
    return list;
  }

  function prepareLink(row) {
    const href = { MOVIE: "/movie-management.html", ROOM: "/cinema-management.html", SHOWTIME: "/showtime-management.html" }[row.kind];
    const link = node("a", "Hoàn thiện và duyệt", "catalog-button");
    const query = new URLSearchParams({ proposal: row.id });
    if (row.cinemaId) query.set("cinema", row.cinemaId);
    link.href = `${href}?${query}${row.kind === "ROOM" ? "#auditoriums" : ""}`;
    return link;
  }

  function reviewForm(row) {
    const form = node("form", undefined, "catalog-review");
    const label = node("label", "Lý do từ chối");
    const input = node("textarea");
    input.name = "note"; input.required = true; input.maxLength = 1000; input.rows = 2;
    label.append(input); form.append(label);
    const reject = node("button", "Từ chối", "catalog-button secondary");
    reject.type = "submit"; reject.value = "reject"; form.append(reject);
    form.addEventListener("submit", async event => {
      event.preventDefault();
      const buttons = [...form.querySelectorAll("button")];
      buttons.forEach(button => { button.disabled = true; });
      try {
        await request(`${endpoint}/${row.id}/reject`, { note: input.value.trim() });
        await load();
        announce("Đã từ chối đề xuất.");
      } catch (error) { announce(error.message, true); }
      finally { buttons.forEach(button => { button.disabled = false; }); }
    });
    return form;
  }

  function render() {
    items.replaceChildren();
    const visible = rows.filter(row => !filter.value || stateOf(row) === filter.value);
    if (!visible.length) items.append(node("p", "Chưa có yêu cầu trong mục này."));
    for (const row of visible) {
      const card = node("article", undefined, "catalog-card");
      const heading = row.details?.title || row.details?.name || titles[row.kind];
      card.append(node("h2", `${heading} · #${row.id}`),
        node("p", `${titles[row.kind]} · ${row.cinema} · ${statuses[stateOf(row)] || row.status}`, "catalog-meta"),
        node("p", row.proposal ? `Quản lý đề xuất: ${row.requestedBy}` : `Admin tạo trực tiếp: ${row.requestedBy}`, "catalog-meta"));
      if (row.proposal) card.append(node("p", row.proposal, "catalog-proposal-text"));
      if (row.details) card.append(detailsOf(row.details));
      const waiting = stateOf(row) === "PENDING_APPROVAL";
      if (row.kind === "SHOWTIME" && waiting) card.append(node("p", "Suất chiếu mở bán ngay khi Admin duyệt."));
      if (row.targetId) card.append(node("p", `Mã bản ghi đã tạo #${row.targetId}`));
      if (row.reviewNote) card.append(node("p", `${row.reviewedBy} · ${row.reviewNote}`, "catalog-proposal-text"));
      if (!manager && waiting) card.append(prepareLink(row), reviewForm(row));
      items.append(card);
    }
  }

  async function load() {
    rows = await request(endpoint);
    render();
  }

  filter.addEventListener("change", render);
  const proposal = document.getElementById("catalog-propose");
  proposal?.addEventListener("submit", async event => {
    event.preventDefault();
    const submit = proposal.querySelector("button");
    submit.disabled = true;
    try {
      const { kind, proposal: description } = Object.fromEntries(new FormData(proposal));
      await request(endpoint, { kind, proposal: description });
      proposal.reset();
      filter.value = "PENDING_APPROVAL";
      await load();
      announce("Đã gửi đề xuất. Nội dung chỉ được áp dụng khi Admin duyệt.");
    } catch (error) { announce(error.message, true); }
    finally { submit.disabled = false; }
  });
  void load().catch(error => announce(error.message, true));
})();
