'use strict';

const token = location.pathname.split('/').at(-1);
const details = document.getElementById('payment-details');
const message = document.getElementById('payment-status');
const confirmPayment = document.getElementById('payment-confirm');
const validToken = /^[0-9a-f]{8}(?:-[0-9a-f]{4}){3}-[0-9a-f]{12}$/i.test(token);
const endpoint = '/api/pay/demo/' + encodeURIComponent(token);
const currency = new Intl.NumberFormat('vi-VN', { style: 'currency', currency: 'VND' });

async function request(url, options) {
  const response = await fetch(url, { cache: 'no-store', ...options });
  const body = await response.json();
  if (!response.ok) {
    const error = new Error(body.message || 'Chưa thể kết nối. Vui lòng thử lại.');
    error.status = response.status;
    throw error;
  }
  return body;
}

function render(order) {
  details.hidden = false;
  document.getElementById('payment-code').textContent = order.orderCode;
  document.getElementById('payment-amount').textContent = currency.format(order.amount);
  confirmPayment.hidden = order.status !== 'PENDING';
  if (order.status === 'PAID') {
    message.textContent = 'Đã xác nhận thanh toán mô phỏng. Bạn có thể quay lại màn hình trước đó.';
  } else if (order.status === 'PENDING') {
    message.textContent = 'Kiểm tra mã đơn và số tiền rồi xác nhận để hoàn tất đơn hàng mẫu.';
  } else {
    message.textContent = 'Đơn này đã hết hạn hoặc đã bị hủy.';
  }
}

confirmPayment.addEventListener('click', async () => {
  confirmPayment.disabled = true;
  try {
    const csrf = await request('/api/auth/csrf');
    render(await request(endpoint, { method: 'POST', headers: { [csrf.headerName]: csrf.token } }));
  } catch (error) {
    message.textContent = error.message;
    if ([404, 410].includes(error.status)) confirmPayment.hidden = true;
  } finally {
    confirmPayment.disabled = false;
  }
});

if (validToken) request(endpoint).then(render).catch((error) => { message.textContent = error.message; });
else message.textContent = 'Mã thanh toán không hợp lệ.';
