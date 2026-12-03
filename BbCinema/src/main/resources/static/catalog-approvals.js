"use strict";

(() => {
  const manager = document.body.dataset.catalogRole === "manager";
  const endpoint = `/api/${manager ? "manager" : "admin"}/catalog-approvals`;
  const items = document.getElementById("catalog-items");
  const feedback = document.getElementById("catalog-feedback");
  const filter = document.getElementById("catalog-status");
  const titles = { MOVIE: "Phim mới", SHOWTIME: "Suất chiếu mới", ROOM: "Phòng chiếu mới", ROOM_COPY: "Bản sao phòng chiếu" };
  const statuses = { DRAFT: "Chờ Admin chuẩn bị", PENDING_APPROVAL: "Chờ quản lý rạp duyệt", APPROVED: "Đã duyệt", REJECTED: "Từ chối" };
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
    const link = node("a", "Chuẩn bị nội dung", "catalog-button");
    const query = new URLSearchParams({ proposal: row.id, cinema: row.cinemaId });
    link.href = `${href}?${query}${row.kind === "ROOM" ? "#auditoriums" : ""}`;
    return link;
  }

  function reviewForm(row) {
    const form = node("form", undefined, "catalog-review");
    const label = node("label", "Ghi chú xử lý");
    const input = node("textarea");
    input.name = "note"; input.required = true; input.maxLength = 1000; input.rows = 2;
    label.append(input); form.append(label);
    if (manager) {
      const approve = node("button", "Duyệt và áp dụng", "catalog-button");
      approve.type = "submit"; approve.value = "approve"; form.append(approve);
    }
    const reject = node("button", "Từ chối", "catalog-button secondary");
    reject.type = "submit"; reject.value = "reject"; form.append(reject);
    form.addEventListener("submit", async event => {
      event.preventDefault();
      const approved = event.submitter?.value === "approve";
      const buttons = [...form.querySelectorAll("button")];
      buttons.forEach(button => { button.disabled = true; });
      try {
        await request(`${endpoint}/${row.id}/${manager ? "review" : "reject"}`, { approved, note: input.value.trim() });
        await load();
        announce(approved ? "Đã duyệt và áp dụng nội dung." : "Đã từ chối yêu cầu.");
      } catch (error) { announce(error.message, true); }
      finally { buttons.forEach(button => { button.disabled = false; }); }
    });
    return form;
  }

  function render() {
    items.replaceChildren();
    const visible = rows.filter(row => !filter.value || row.status === filter.value);
    if (!visible.length) items.append(node("p", "Chưa có yêu cầu trong mục này."));
    for (const row of visible) {
      const card = node("article", undefined, "catalog-card");
      const heading = row.details?.title || row.details?.name || titles[row.kind];
      card.append(node("h2", `${heading} · #${row.id}`),
        node("p", `${titles[row.kind]} · ${row.cinema} · ${statuses[row.status] || row.status}`, "catalog-meta"),
        node("p", `Người gửi ${row.requestedBy}${row.preparedBy ? ` · Admin chuẩn bị ${row.preparedBy}` : ""}`, "catalog-meta"));
      if (row.proposal) card.append(node("p", row.proposal, "catalog-proposal-text"));
      if (row.details) card.append(detailsOf(row.details));
      if (row.kind === "SHOWTIME" && row.status === "PENDING_APPROVAL") {
        card.append(node("p", "Suất chiếu sẽ mở bán ngay sau khi được duyệt."));
      }
      if (row.targetId) card.append(node("p", `Mã bản ghi đã tạo #${row.targetId}`));
      if (row.reviewNote) card.append(node("p", `${row.reviewedBy} · ${row.reviewNote}`, "catalog-proposal-text"));
      if (!manager && row.status === "DRAFT") card.append(prepareLink(row), reviewForm(row));
      if (manager && row.status === "PENDING_APPROVAL") card.append(reviewForm(row));
      items.append(card);
    }
  }

  async function load() {
    rows = await request(endpoint);
    render();
  }

  filter.addEventListener("change", render);
  const proposal = document.getElementById("catalog-propose");
  if (proposal) {
    const slot = document.getElementById("catalog-slot");
    let loaded = false;
    const showFields = async () => {
      const showtime = proposal.elements.kind.value === "SHOWTIME";
      slot.hidden = !showtime;
      slot.disabled = !showtime;
      if (!showtime || loaded) return;
      try {
        const [rooms, nowShowing, comingSoon] = await Promise.all([
          request("/api/manager/management/rooms"), request("/api/movies/now-showing"), request("/api/movies/coming-soon")
        ]);
        proposal.elements.auditoriumId.length = 1;
        proposal.elements.movieId.length = 1;
        for (const room of rooms.filter(item => item.status === "ACTIVE")) {
          proposal.elements.auditoriumId.add(new Option(room.name, room.id));
        }
        for (const movie of [...nowShowing, ...comingSoon]) {
          proposal.elements.movieId.add(new Option(movie.title, movie.id));
        }
        loaded = true;
      } catch (error) { announce(error.message, true); }
    };
    proposal.elements.kind.addEventListener("change", () => void showFields());
    proposal.addEventListener("reset", () => queueMicrotask(showFields));
    void showFields();
  }
  proposal?.addEventListener("submit", async event => {
    event.preventDefault();
    const submit = proposal.querySelector("button");
    submit.disabled = true;
    try {
      const { kind, proposal: description, movieId, auditoriumId, startTime } = Object.fromEntries(new FormData(proposal));
      const body = { kind, proposal: description };
      if (kind === "SHOWTIME") body.slot = { movieId: Number(movieId), auditoriumId: Number(auditoriumId), startTime };
      await request(endpoint, body);
      proposal.reset();
      filter.value = "DRAFT";
      await load();
      announce("Đã gửi đề xuất cho Admin.");
    } catch (error) { announce(error.message, true); }
    finally { submit.disabled = false; }
  });
  void load().catch(error => announce(error.message, true));
})();
