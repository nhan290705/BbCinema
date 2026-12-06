"use strict";

(async () => {
  const admin = await window.bbcinemaAdminReady;
  if (!admin) return;

  const $ = (id) => document.getElementById(id);
  const money = (amount) => new Intl.NumberFormat("vi-VN", { style: "currency", currency: "VND", maximumFractionDigits: 0 }).format(Number(amount) || 0);
  async function request(path, options = {}) {
    const response = await fetch(path, { cache: "no-store", credentials: "same-origin", ...options });
    const result = await response.json().catch(() => null);
    if (!response.ok) {
      const validation = Object.values(result?.errors || {}).filter(Boolean).join(". ");
      throw new Error(validation || result?.message || "Không thể hoàn thành yêu cầu.");
    }
    return result;
  }
  async function post(path, method, payload) {
    const csrf = await request("/api/auth/csrf");
    if (payload instanceof FormData) return request(path, { method, headers: { [csrf.headerName]: csrf.token }, body: payload });
    return request(path, { method, headers: { "Content-Type": "application/json", [csrf.headerName]: csrf.token }, body: JSON.stringify(payload) });
  }
  function message(id, text, isError = false) {
    const node = $(id); node.textContent = text; node.classList.toggle("error", isError); node.hidden = false;
  }
  function resetProduct() {
    $("product-form").reset(); $("product-form").elements.id.value = "";
    $("product-form-title").textContent = "Thêm combo hoặc dịch vụ"; $("product-submit").textContent = "Lưu sản phẩm";
    $("product-cancel").hidden = true;
  }
  function editProduct(product) {
    const form = $("product-form");
    for (const key of ["sku", "name", "category", "price", "imageUrl", "status"]) form.elements[key].value = product[key] ?? "";
    form.elements.id.value = product.id; form.elements.isCombo.checked = Boolean(product.isCombo);
    $("product-form-title").textContent = `Sửa ${product.isCombo ? "combo" : "sản phẩm"}`;
    $("product-submit").textContent = "Lưu thay đổi"; $("product-cancel").hidden = false;
    form.scrollIntoView({ behavior: "smooth", block: "start" });
  }
  function renderProducts(items) {
    const list = $("products-list"); list.replaceChildren();
    if (!items.length) { list.append(Object.assign(document.createElement("p"), { className: "admin-empty", textContent: "Chưa có combo hoặc dịch vụ." })); return; }
    const labels = { POPCORN: "Bắp", DRINK: "Nước uống", SNACK: "Đồ ăn nhẹ", COMBO: "Combo", SERVICE: "Dịch vụ" };
    for (const item of items) {
      const row = document.createElement("article"); row.className = "offer-row";
      const details = document.createElement("div"); const name = document.createElement("strong"); name.textContent = item.name;
      const meta = document.createElement("small"); meta.textContent = `${item.sku} · ${labels[item.category] || item.category} · ${item.status === "ACTIVE" ? "Đang bán" : item.status === "OUT_OF_STOCK" ? "Tạm hết hàng" : "Ngừng bán"}${item.isCombo ? " · Combo mặc định" : ""}`;
      details.append(name, meta);
      const price = document.createElement("div"); price.className = "offer-meta"; price.textContent = money(item.price);
      const actions = document.createElement("div"); actions.className = "offer-actions"; const edit = document.createElement("button"); edit.type = "button"; edit.className = "secondary"; edit.textContent = "Chỉnh sửa"; edit.addEventListener("click", () => editProduct(item)); actions.append(edit);
      row.append(details, price, actions); list.append(row);
    }
  }
  function renderVouchers(items) {
    const list = $("vouchers-list"); list.replaceChildren();
    if (!items.length) { list.append(Object.assign(document.createElement("p"), { className: "admin-empty", textContent: "Chưa có voucher nào." })); return; }
    for (const voucher of items) {
      const row = document.createElement("article"); row.className = "offer-row";
      const details = document.createElement("div"); const code = document.createElement("span"); code.className = "offer-code"; code.textContent = voucher.promoCode;
      const title = document.createElement("strong"); title.textContent = voucher.title;
      const used = voucher.usedCount || 0, limit = voucher.usageLimit;
      const until = new Date(voucher.endDate).toLocaleString("vi-VN", { hour: "2-digit", minute: "2-digit", day: "2-digit", month: "2-digit", year: "numeric" });
      const meta = document.createElement("small"); meta.className = "offer-status"; meta.textContent = `Đã dùng ${used} · ${limit ? `Còn ${Math.max(0, limit - used)} / ${limit} lượt` : "Không giới hạn lượt"} · Hết hạn ${until}`;
      if (limit && used >= limit) meta.classList.add("inactive");
      details.append(code, title, meta);
      const amount = document.createElement("div"); amount.className = "offer-meta"; amount.textContent = voucher.discountType === "PERCENTAGE" ? `${voucher.discountValue}%${voucher.maxDiscountAmount ? ` · tối đa ${money(voucher.maxDiscountAmount)}` : ""}` : money(voucher.discountValue);
      row.append(details, amount); list.append(row);
    }
  }
  async function loadProducts() { $("products-list").textContent = "Đang tải sản phẩm…"; renderProducts(await request("/api/admin/offers/products")); }
  async function loadVouchers() { $("vouchers-list").textContent = "Đang tải voucher…"; renderVouchers(await request("/api/admin/offers/vouchers")); }

  function showCurrentSection() {
    const section = location.hash === "#vouchers" ? "vouchers" : "products";
    document.querySelectorAll("[data-view]").forEach((view) => view.classList.toggle("active", view.dataset.view === section));
  }
  window.addEventListener("hashchange", showCurrentSection);
  showCurrentSection();
  $("product-cancel").addEventListener("click", resetProduct);
  $("products-refresh").addEventListener("click", () => loadProducts().catch((error) => message("product-message", error.message, true)));
  $("vouchers-refresh").addEventListener("click", () => loadVouchers().catch((error) => message("voucher-message", error.message, true)));
  $("product-form").addEventListener("submit", async (event) => {
    event.preventDefault(); const form = event.currentTarget; const data = new FormData(form); const id = data.get("id");
    const body = { sku: String(data.get("sku")).trim(), name: String(data.get("name")).trim(), category: data.get("category"), price: Number(data.get("price")), imageUrl: String(data.get("imageUrl") || "").trim() || null, isCombo: data.get("isCombo") === "on", status: data.get("status") };
    const button = $("product-submit"); button.disabled = true;
    try {
      // An image chosen from the computer is sent with the product (multipart); the server stores it and sets imageUrl.
      const file = form.elements.imageFile.files[0]; let payload = body;
      if (file) {
        if (!["image/jpeg", "image/png"].includes(file.type)) throw new Error("Ảnh chỉ nhận tệp JPG hoặc PNG.");
        if (file.size > 5 * 1024 * 1024) throw new Error("Ảnh tối đa 5 MB.");
        payload = new FormData();
        payload.append("product", new Blob([JSON.stringify(body)], { type: "application/json" }), "product.json");
        payload.append("image", file, file.name);
      }
      await post(`/api/admin/offers/products${id ? `/${encodeURIComponent(id)}` : ""}`, id ? "PUT" : "POST", payload); resetProduct(); message("product-message", id ? "Đã lưu thay đổi. Số lượng tồn tại rạp được giữ nguyên." : "Đã thêm sản phẩm."); await loadProducts(); }
    catch (error) { message("product-message", error.message, true); }
    finally { button.disabled = false; }
  });
  $("voucher-form").addEventListener("submit", async (event) => {
    event.preventDefault(); const form = event.currentTarget; const data = new FormData(form); const button = $("voucher-submit"); button.disabled = true;
    const body = { promoCode: String(data.get("promoCode")).trim().toUpperCase(), title: String(data.get("title")).trim(), discountType: data.get("discountType"), discountValue: Number(data.get("discountValue")), maxDiscountAmount: data.get("maxDiscountAmount") ? Number(data.get("maxDiscountAmount")) : null, usageLimit: data.get("usageLimit") ? Number(data.get("usageLimit")) : null, startDate: data.get("startDate"), endDate: data.get("endDate") };
    try { const voucher = await post("/api/admin/offers/vouchers", "POST", body); form.reset(); message("voucher-message", `Đã tạo voucher ${voucher.promoCode}. Khách hàng có thể nhập mã này khi đặt vé.`); await loadVouchers(); }
    catch (error) { message("voucher-message", error.message, true); }
    finally { button.disabled = false; }
  });
  try { await Promise.all([loadProducts(), loadVouchers()]); }
  catch (error) { message("product-message", error.message, true); message("voucher-message", error.message, true); }
})();
