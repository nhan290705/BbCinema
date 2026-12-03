"use strict";

(async () => {
  const admin = await window.bbcinemaAdminReady;
  if (!admin) return;

  const form = document.getElementById("employee-form");
  const fields = document.getElementById("employee-fields");
  const submit = document.getElementById("employee-submit");
  const error = document.getElementById("employee-error");
  const success = document.getElementById("employee-success");
  const roleNames = { ADMIN: "Admin", MANAGER: "Quản lý", STAFF: "Nhân viên" };

  async function request(path, options) {
    const response = await fetch(path, { cache: "no-store", ...options });
    const result = await response.json().catch(() => null);
    if (!response.ok) {
      const validation = Object.values(result?.errors || {}).filter(Boolean).join(". ");
      throw new Error(validation || result?.message || "Không thể hoàn thành yêu cầu.");
    }
    return result;
  }

  try {
    const cinemas = await request("/api/cinemas");
    const select = form.elements.cinemaId;
    for (const cinema of cinemas.filter((item) => item.status === "ACTIVE")) {
      select.add(new Option(cinema.cinemaName, cinema.id));
    }
  } catch (failure) {
    document.getElementById("employee-cinema-note").textContent = "Chưa tải được danh sách rạp. Bạn vẫn có thể tạo tài khoản chưa gán rạp.";
  }

  function updateCinemaField() {
    const select = form.elements.cinemaId;
    select.disabled = form.elements.role.value === "ADMIN";
    if (select.disabled) select.value = "";
  }
  form.elements.role.addEventListener("change", updateCinemaField);
  updateCinemaField();
  fields.disabled = false;
  submit.disabled = false;

  form.addEventListener("submit", async (event) => {
    event.preventDefault();
    if (submit.disabled) return;
    error.hidden = true;
    success.hidden = true;
    const data = new FormData(form);
    const { role, cinemaId, ...account } = Object.fromEntries(data);
    if (account.password !== account.confirmPassword) {
      error.textContent = "Mật khẩu xác nhận không khớp.";
      error.hidden = false;
      form.elements.confirmPassword.focus();
      return;
    }
    if (new TextEncoder().encode(account.password).length > 72) {
      error.textContent = "Mật khẩu vượt quá 72 byte UTF-8.";
      error.hidden = false;
      form.elements.password.focus();
      return;
    }
    submit.disabled = true;
    fields.disabled = true;
    try {
      const csrf = await request("/api/auth/csrf");
      const user = await request("/api/admin/employees", {
        method: "POST",
        headers: { "Content-Type": "application/json", [csrf.headerName]: csrf.token },
        body: JSON.stringify({ role, cinemaId: cinemaId ? Number(cinemaId) : null, account })
      });
      form.reset();
      updateCinemaField();
      success.textContent = `Đã tạo tài khoản ${roleNames[user.role]} cho ${user.fullName} (${user.email}).`;
      success.hidden = false;
    } catch (failure) {
      error.textContent = failure.message;
      error.hidden = false;
    } finally {
      fields.disabled = false;
      submit.disabled = false;
    }
  });
})();
