"use strict";

(() => {
  const form = document.getElementById("auth-form");
  if (!form) return;

  const register = document.body.dataset.authPage === "register";
  const message = document.getElementById("form-message");
  const submit = document.getElementById("submit-button");
  const buttonLabel = submit.querySelector("[data-button-label]");
  const defaultLabel = buttonLabel?.textContent || (register ? "Tạo tài khoản" : "Đăng nhập");
  const fieldNames = register ? ["fullName", "email", "phone", "password", "confirmPassword"] : ["email", "password"];
  const allowedDestinations = new Set(["/home", "/staff", "/admin.html", "/manager/operations", "/movie-management.html", "/cinema-management.html", "/showtime-management.html"]);
  let busy = false;

  function input(name) { return form.elements.namedItem(name); }

  function fieldError(name, text = "") {
    const control = input(name);
    const error = document.getElementById(`${name}-error`);
    const wrapper = control?.closest("[data-field]");
    if (!control || !error) return;
    control.setAttribute("aria-invalid", text ? "true" : "false");
    error.textContent = text;
    error.hidden = !text;
    wrapper?.classList.toggle("has-error", !!text);
    if (wrapper) wrapper.dataset.invalid = String(!!text);
  }

  function showMessage(text, kind = "error") {
    if (!message) return;
    message.textContent = text;
    message.dataset.kind = kind;
    message.classList.toggle("is-error", kind === "error");
    message.classList.toggle("is-success", kind === "success");
    message.setAttribute("role", kind === "error" ? "alert" : "status");
    message.setAttribute("aria-live", kind === "error" ? "assertive" : "polite");
    message.hidden = false;
  }

  function clearMessage() {
    if (!message) return;
    message.hidden = true;
    message.textContent = "";
  }

  function setBusy(value) {
    busy = value;
    submit.disabled = value;
    submit.classList.toggle("is-loading", value);
    form.setAttribute("aria-busy", String(value));
    if (buttonLabel) buttonLabel.textContent = value ? (register ? "Đang tạo tài khoản…" : "Đang đăng nhập…") : defaultLabel;
  }

  function passwordBytes(value) { return new TextEncoder().encode(value).length; }

  function updatePasswordHints() {
    if (!register) return;
    const password = input("password")?.value || "";
    const confirm = input("confirmPassword")?.value || "";
    const states = {
      length: password.length >= 8 && passwordBytes(password) <= 72 && !!password.trim(),
      match: !!password && !!confirm && password === confirm
    };
    document.querySelectorAll("[data-password-rule]").forEach((rule) => {
      const valid = states[rule.dataset.passwordRule] === true;
      rule.dataset.valid = String(valid);
      rule.classList.toggle("is-valid", valid);
    });
    const strength = document.getElementById("password-strength");
    if (strength) {
      strength.textContent = !password ? "" : states.length ? "Mật khẩu đáp ứng yêu cầu" : "Mật khẩu cần ít nhất 8 ký tự";
      strength.dataset.strength = states.length ? "ready" : password ? "short" : "empty";
      if (passwordBytes(password) > 72) strength.textContent = "Mật khẩu quá dài. Hãy dùng tối đa 72 byte UTF-8.";
    }
  }

  function validate() {
    const data = {};
    const errors = {};
    for (const name of fieldNames) {
      const value = input(name)?.value || "";
      data[name] = ["password", "confirmPassword"].includes(name) ? value : value.trim();
      fieldError(name);
    }
    data.email = data.email.toLowerCase();
    if (!data.email) errors.email = "Bạn chưa nhập email.";
    else if (data.email.length > 120 || !/^[^\s@]+@[^\s@]+\.[^\s@]+$/.test(data.email)) errors.email = "Vui lòng nhập địa chỉ email hợp lệ.";
    if (register) {
      if (!data.fullName) errors.fullName = "Bạn chưa nhập họ và tên.";
      else if (data.fullName.length > 100) errors.fullName = "Họ và tên tối đa 100 ký tự.";
      if (!/^0[0-9]{9}$/.test(data.phone)) errors.phone = "Nhập 10 chữ số, bắt đầu bằng 0.";
    }
    if (!data.password.trim()) errors.password = "Bạn chưa nhập mật khẩu.";
    else if (register && data.password.length < 8) errors.password = "Mật khẩu cần ít nhất 8 ký tự.";
    else if (passwordBytes(data.password) > 72) errors.password = "Mật khẩu quá dài. Hãy dùng tối đa 72 byte UTF-8.";
    if (register) {
      if (!data.confirmPassword.trim()) errors.confirmPassword = "Nhập lại mật khẩu để xác nhận.";
      else if (data.confirmPassword !== data.password) errors.confirmPassword = "Mật khẩu xác nhận chưa khớp.";
    }
    for (const [name, text] of Object.entries(errors)) fieldError(name, text);
    const first = fieldNames.find((name) => errors[name]);
    if (first) input(first)?.focus();
    return first ? null : data;
  }

  async function request(path, options = {}) {
    const controller = new AbortController();
    const timeout = setTimeout(() => controller.abort(), 20000);
    try {
      const response = await fetch(path, { ...options, credentials: "same-origin", signal: controller.signal,
        headers: { Accept: "application/json", ...options.headers } });
      let result = null;
      try { result = await response.json(); } catch (_) { /* Preserve a readable HTTP error if a proxy returns HTML. */ }
      if (!response.ok) {
        const error = new Error(result?.message || "Không thể hoàn tất yêu cầu. Vui lòng thử lại.");
        error.status = response.status;
        error.fields = result?.errors;
        throw error;
      }
      return result;
    } catch (error) {
      if (error.name === "AbortError") throw new Error("Kết nối mất nhiều thời gian. Vui lòng thử lại.");
      if (typeof error.status !== "number") throw new Error("Không thể kết nối Bbcinema. Vui lòng kiểm tra kết nối và thử lại.");
      throw error;
    } finally { clearTimeout(timeout); }
  }

  async function post(path, body) {
    const csrf = await request("/api/auth/csrf");
    if (!csrf?.headerName || !csrf?.token) throw new Error("Không lấy được phiên làm việc. Vui lòng tải lại trang.");
    return request(path, { method: "POST", headers: { "Content-Type": "application/json", [csrf.headerName]: csrf.token }, body: JSON.stringify(body) });
  }

  function safeDestination(value) {
    if (typeof value !== "string" || !value) return null;
    try {
      const destination = new URL(value, window.location.origin);
      if (destination.origin === window.location.origin && allowedDestinations.has(destination.pathname)
          && !destination.username && !destination.password) return destination.pathname;
    } catch (_) { /* Stay on the form if the server supplied an unexpected path. */ }
    return null;
  }

  // Khách bị yêu cầu đăng nhập giữa chừng (?next=/home#/movie/5) được đưa về đúng trang đó; chỉ nhận đường dẫn trong /home.
  function customerReturn() {
    const next = new URLSearchParams(window.location.search).get("next");
    if (!next) return null;
    try {
      const url = new URL(next, window.location.origin);
      if (url.origin === window.location.origin && url.pathname === "/home" && !url.search && /^#\/[A-Za-z0-9/_-]*$/.test(url.hash)) return `/home${url.hash}`;
    } catch (_) { /* Bỏ qua tham số không hợp lệ. */ }
    return null;
  }

  function handleError(error) {
    let first = null;
    if (error.fields && typeof error.fields === "object") {
      for (const name of fieldNames) {
        const text = error.fields[name];
        if (typeof text === "string") {
          fieldError(name, text);
          if (!first) first = name;
        }
      }
      if (error.fields.passwordWithinByteLimit && !error.fields.password) {
        fieldError("password", "Mật khẩu quá dài. Hãy dùng tối đa 72 byte UTF-8.");
        first ||= "password";
      }
    }
    let text = error.message;
    if (error.status === 401) text = "Email hoặc mật khẩu chưa đúng, hoặc tài khoản đang bị khóa. Bạn thử lại nhé.";
    if (error.status === 403) text = "Phiên làm việc đã thay đổi. Vui lòng thử lại để lấy phiên mới.";
    if (error.status >= 500) text = "Bbcinema đang bận một chút. Vui lòng thử lại sau.";
    showMessage(text);
    if (first) input(first)?.focus();
  }

  for (const name of fieldNames) {
    input(name)?.addEventListener("input", () => {
      fieldError(name);
      if (name === "password" && register) fieldError("confirmPassword");
      if (message?.dataset.kind === "error") clearMessage();
      updatePasswordHints();
    });
  }

  document.querySelectorAll("[data-toggle-password]").forEach((button) => {
    button.addEventListener("click", (event) => {
      event.preventDefault();
      const control = document.getElementById(button.dataset.togglePassword);
      if (!control) return;
      const visible = control.type === "password";
      control.type = visible ? "text" : "password";
      button.setAttribute("aria-pressed", String(visible));
      button.setAttribute("aria-label", visible ? "Ẩn mật khẩu" : "Hiện mật khẩu");
      const open = button.querySelector("[data-eye-open]");
      const closed = button.querySelector("[data-eye-closed]");
      if (open) { open.hidden = visible; open.toggleAttribute?.("hidden", visible); }
      if (closed) { closed.hidden = !visible; closed.toggleAttribute?.("hidden", !visible); }
    });
  });

  form.addEventListener("submit", async (event) => {
    event.preventDefault();
    if (busy) return;
    clearMessage();
    const body = validate();
    if (!body) return;
    setBusy(true);
    try {
      const result = await post(register ? "/api/auth/register" : "/api/auth/login", body);
      // Passwords remain in memory only for this submission; never write them to browser storage.
      input("password").value = "";
      if (register) {
        input("confirmPassword").value = "";
        try { window.sessionStorage.setItem("bbcinema.registeredEmail", body.email); } catch (_) { /* Registration also works when browser storage is unavailable. */ }
        window.location.assign("/login?registered=1");
      } else {
        const destination = safeDestination(result?.redirectUrl);
        if (destination) window.location.assign(destination === "/home" ? customerReturn() || "/home?chooseCinema=1" : destination);
        else showMessage("Đăng nhập thành công. Giao diện cho vai trò này chưa được thiết lập.", "success");
      }
    } catch (error) { handleError(error); }
    finally { setBusy(false); }
  });

  if (!register && new URLSearchParams(window.location.search).get("registered") === "1") {
    showMessage("Tài khoản đã sẵn sàng. Đăng nhập để bắt đầu trải nghiệm cùng Bbcinema.", "success");
    try {
      const email = window.sessionStorage.getItem("bbcinema.registeredEmail");
      if (email) input("email").value = email;
      window.sessionStorage.removeItem("bbcinema.registeredEmail");
    } catch (_) { /* A success message does not depend on browser storage. */ }
  }
  if (!register) initializeRecovery();

  function initializeRecovery() {
    const login = document.getElementById("login-content");
    const recovery = document.getElementById("recovery-content");
    const title = document.getElementById("auth-title");
    const intro = document.getElementById("recovery-intro");
    const feedback = document.getElementById("recovery-message");
    const forms = Object.fromEntries([...recovery.querySelectorAll("[data-recovery-step]")]
      .map((item) => [item.dataset.recoveryStep, item]));
    const otpSlots = [...forms.code.querySelectorAll(".otp-slots input")];
    const resend = document.getElementById("recovery-resend");
    const restart = document.getElementById("recovery-start-over");
    const back = document.getElementById("recovery-back");
    const changeEmail = document.getElementById("recovery-change-email");
    let email = "";
    let token = "";
    let pending = false;
    let resendAt = 0;
    let timer;

    function show(step) {
      const descriptions = {
        email: ["Quên mật khẩu?", "Nhập email của tài khoản để nhận mã OTP."],
        code: ["Xác minh email", `Nếu email ${email} đã đăng ký, bạn sẽ nhận được mã OTP. Mã có hiệu lực trong 10 phút.`],
        password: ["Đặt mật khẩu mới", "Mật khẩu cần ít nhất 8 ký tự. Hãy nhập lại để xác nhận."]
      };
      [title.textContent, intro.textContent] = descriptions[step];
      for (const [key, stepForm] of Object.entries(forms)) stepForm.hidden = key !== step;
      feedback.hidden = true;
      forms[step].querySelector("input")?.focus();
    }

    function updateResend() {
      clearTimeout(timer);
      const seconds = Math.max(0, Math.ceil((resendAt - Date.now()) / 1000));
      resend.disabled = pending || seconds > 0;
      resend.textContent = seconds ? `Gửi lại mã sau ${seconds}s` : "Gửi lại mã";
      if (seconds) timer = setTimeout(updateResend, 1000);
    }

    function changeView(showRecovery) {
      const url = new URL(location.href);
      if (showRecovery) url.searchParams.set("forgot", "1");
      else url.searchParams.delete("forgot");
      history.replaceState(null, "", url);
      login.hidden = showRecovery;
      recovery.hidden = !showRecovery;
      document.title = showRecovery ? "Quên mật khẩu · Bbcinema" : "Đăng nhập · Bbcinema";
      if (showRecovery) {
        forms.email.elements.email.value = input("email").value.trim();
        input("password").value = "";
        show("email");
      } else {
        clearTimeout(timer);
        token = "";
        Object.values(forms).forEach((stepForm) => stepForm.reset());
        title.textContent = "Đăng nhập.";
        input("email").value = email || input("email").value;
        input("password").focus();
      }
    }

    async function perform(callback) {
      if (pending) return;
      pending = true;
      feedback.hidden = true;
      const buttons = [...recovery.querySelectorAll("button")];
      buttons.forEach((button) => { button.disabled = true; });
      try { await callback(); }
      catch (error) {
        feedback.textContent = error.message;
        feedback.hidden = false;
      } finally {
        pending = false;
        buttons.forEach((button) => { button.disabled = false; });
        if (!recovery.hidden) updateResend();
      }
    }

    const demoBox = document.getElementById("demo-otp");
    const demoText = document.getElementById("demo-otp-text");
    let demoCode = "";
    document.getElementById("demo-otp-fill").addEventListener("click", () => { if (demoCode) fillOtp(0, demoCode); });

    async function sendCode() {
      const result = await post("/api/auth/password-reset", { email });
      resendAt = Date.now() + 60_000;
      forms.code.reset();
      show("code");
      // Without SMTP the server runs in demo mode and returns the OTP so the flow can be demonstrated.
      demoCode = result?.demoMode && /^[0-9]{6}$/.test(result.demoCode || "") ? result.demoCode : "";
      demoBox.hidden = !result?.demoMode;
      document.getElementById("demo-otp-fill").hidden = !demoCode;
      demoText.textContent = demoCode
        ? `Mã OTP của bạn: ${demoCode} (cũng được ghi ra console máy chủ, hiệu lực ${result.validMinutes || 10} phút).`
        : "Không tạo mã mới: email chưa đăng ký, tài khoản bị khóa, hoặc bạn vừa yêu cầu trong 60 giây qua.";
    }

    document.getElementById("forgot-password").addEventListener("click", () => {
      if (!busy) changeView(true);
    });
    back.addEventListener("click", () => changeView(false));
    changeEmail.addEventListener("click", () => show("email"));
    restart.addEventListener("click", () => {
      token = "";
      forms.password.reset();
      restart.hidden = true;
      show("email");
    });
    forms.email.addEventListener("submit", (event) => {
      event.preventDefault();
      email = forms.email.elements.email.value.trim().toLowerCase();
      perform(sendCode);
    });
    resend.addEventListener("click", () => perform(sendCode));
    function fillOtp(index, value) {
      const digits = value.replace(/[^0-9]/g, "");
      const start = digits.length >= otpSlots.length ? 0 : index;
      const available = digits.slice(0, otpSlots.length - start);
      if (!available) return;
      for (const [offset, digit] of Array.from(available).entries()) {
        otpSlots[start + offset].value = digit;
      }
      otpSlots[Math.min(start + available.length, otpSlots.length - 1)].focus();
    }

    otpSlots.forEach((slot, index) => {
      slot.addEventListener("focus", () => slot.select());
      slot.addEventListener("input", () => {
        const value = slot.value;
        slot.value = "";
        fillOtp(index, value);
      });
      slot.addEventListener("paste", (event) => {
        event.preventDefault();
        fillOtp(index, event.clipboardData?.getData("text") || "");
      });
      slot.addEventListener("keydown", (event) => {
        if (event.key === "Backspace" && !slot.value && index > 0) {
          event.preventDefault();
          otpSlots[index - 1].value = "";
          otpSlots[index - 1].focus();
        } else if (event.key === "ArrowLeft" || event.key === "ArrowRight") {
          event.preventDefault();
          const offset = event.key === "ArrowLeft" ? -1 : 1;
          otpSlots[index + offset]?.focus();
        }
      });
    });

    forms.code.addEventListener("submit", (event) => {
      event.preventDefault();
      perform(async () => {
        const result = await post("/api/auth/password-reset/verify", { email, code: otpSlots.map((slot) => slot.value).join("") });
        if (!result?.token) throw new Error("Không thể xác nhận mã. Vui lòng thử lại.");
        token = result.token;
        forms.code.reset();
        restart.hidden = true;
        show("password");
      });
    });
    forms.password.addEventListener("submit", (event) => {
      event.preventDefault();
      perform(async () => {
        const { password, confirmPassword } = forms.password.elements;
        const value = password.value;
        if (!value.trim() || value.length < 8 || passwordBytes(value) > 72) {
          throw new Error("Mật khẩu cần ít nhất 8 ký tự và tối đa 72 byte UTF-8.");
        }
        if (value !== confirmPassword.value) throw new Error("Mật khẩu xác nhận chưa khớp.");
        try { await post("/api/auth/password-reset/confirm", { token, next: value }); }
        catch (error) {
          if (error.status === 400) restart.hidden = false;
          throw error;
        }
        changeView(false);
        showMessage("Đã đổi mật khẩu. Đăng nhập lại bằng mật khẩu mới.", "success");
      });
    });

    if (new URLSearchParams(location.search).get("forgot") === "1") changeView(true);
  }

  updatePasswordHints();
})();
