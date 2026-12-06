"use strict";

// Manager page: the admin seat-layout editor (seat-layout-editor.js) for rooms of the manager's own cinema.
(async () => {
  const $ = (id) => document.getElementById(id);
  const base = "/api/manager/management/rooms";
  const editor = window.BbcinemaSeatEditor;
  let types = [], current = "";

  async function get(path) {
    const response = await fetch(path, { cache: "no-store", credentials: "same-origin", headers: { Accept: "application/json" } });
    if (response.status === 401) { location.replace("/login"); throw new Error("Phiên đăng nhập đã hết hạn."); }
    const data = await response.json().catch(() => null);
    if (!response.ok) throw new Error(data?.message || `Không tải được dữ liệu (${response.status}).`);
    return data;
  }
  function failed(error) { $("message").textContent = error.message; $("message").hidden = false; }

  async function loadRooms(selected) {
    const rooms = await get(base);
    const select = $("room-select");
    select.replaceChildren(new Option("Chọn phòng chiếu", ""), ...rooms.map((room) => new Option(`${room.name} · ${room.rows} × ${room.cols}`, String(room.id))));
    select.value = rooms.some((room) => String(room.id) === String(selected)) ? String(selected) : "";
    return select.value;
  }
  async function open(roomId) {
    current = roomId;
    history.replaceState(null, "", roomId ? `?room=${encodeURIComponent(roomId)}` : location.pathname);
    if (!roomId) { editor.clear(); $("seat-layout-editor").hidden = true; return; }
    await editor.load(roomId, { user: { role: "MANAGER" }, types, base,
      bridge: { selectRoom: async (id) => { await open(await loadRooms(id)); } } });
  }

  $("room-select").addEventListener("change", (event) => {
    if (!editor.canLeave()) { event.target.value = current; return; }
    void open(event.target.value).catch(failed);
  });
  try {
    const [desk, seatTypes] = await Promise.all([get("/api/manager/operations"), get("/api/seat-types")]);
    types = seatTypes;
    $("account-label").textContent = `${desk.employee} · ${desk.cinemaName}`;
    await open(await loadRooms(new URLSearchParams(location.search).get("room")));
  } catch (error) { failed(error); }
})();
