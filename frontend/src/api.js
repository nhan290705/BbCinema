export class ApiError extends Error {
  constructor(message, status = 0, fields = {}) { super(message); this.status = status; this.fields = fields }
}

export async function request(path, { method = 'GET', body, signal, ...options } = {}) {
  const controller = new AbortController()
  const timeout = setTimeout(() => controller.abort(), 12000)
  const headers = { Accept: 'application/json', ...options.headers }
  const multipart = typeof FormData !== 'undefined' && body instanceof FormData
  try {
    if (method !== 'GET' && method !== 'HEAD') {
      const csrf = await request('/api/auth/csrf', { signal })
      if (!csrf?.headerName || !csrf?.token) throw new ApiError('Không lấy được phiên bảo mật. Vui lòng thử lại.')
      headers[csrf.headerName] = csrf.token
      if (body !== undefined && !multipart) headers['Content-Type'] = 'application/json'
    }
    const response = await fetch(path, { ...options, method, body: body === undefined ? undefined : multipart ? body : JSON.stringify(body), headers, credentials: 'same-origin', signal: signal ? AbortSignal.any([signal, controller.signal]) : controller.signal })
    const result = response.status === 204 ? null : await response.json().catch(() => null)
    // Khách chưa đăng nhập vẫn xem được /home: câu hỏi "tôi là ai" (/api/users/me) trả 401 là bình thường.
    // Các API khác trả 401 nghĩa là cần đăng nhập (hoặc phiên đã hết): về trang đăng nhập rồi quay lại đúng chỗ.
    if (response.status === 401 && typeof window !== 'undefined' &&
      window.location.pathname === '/home' && !path.startsWith('/api/auth/') && path !== '/api/users/me') {
      window.location.replace(`/login?${new URLSearchParams({ next: `/home${window.location.hash}` })}`)
    }
    if (!response.ok) throw new ApiError(result?.message || (response.status === 401 ? 'Vui lòng đăng nhập để tiếp tục.' : 'Không thể hoàn tất yêu cầu. Vui lòng thử lại.'), response.status, result?.errors)
    return result
  } catch (error) {
    if (error instanceof ApiError) throw error
    throw new ApiError(error.name === 'AbortError' ? 'Kết nối quá thời gian. Vui lòng thử lại.' : 'Chưa kết nối được máy chủ BB Cinema.')
  } finally { clearTimeout(timeout) }
}

export const api = {
  banners: (admin = false) => request(admin ? '/api/admin/banners' : '/api/banners'),
  createBanner: (body) => request('/api/admin/banners', { method: 'POST', body }),
  updateBanner: (id, body) => request(`/api/admin/banners/${encodeURIComponent(id)}`, { method: 'PUT', body }),
  deleteBanner: (id, version) => request(`/api/admin/banners/${encodeURIComponent(id)}?${new URLSearchParams({ version })}`, { method: 'DELETE' }),
  orderBanners: (banners) => request('/api/admin/banners/order', { method: 'PUT', body: { banners } }),
  movies: (type = 'now-showing') => request(`/api/movies/${type}`),
  cinemas: () => request('/api/movies/list-cinemahomepage'),
  me: () => request('/api/users/me'),
  login: (body) => request('/api/auth/login', { method: 'POST', body }),
  register: (body) => request('/api/auth/register', { method: 'POST', body }),
  logout: () => request('/api/auth/logout', { method: 'POST' }),
  onSaleMovieIds: (cinemaId, signal) => request(`/api/showtimes/on-sale-movies?${new URLSearchParams({ cinemaId })}`, { signal, cache: 'no-store' }),
  schedule: (cinemaId, movieId) => request(`/api/showtimes?${new URLSearchParams({ cinemaId, movieId })}`),
  start: (showtimeId) => request(`/api/showtimes/${encodeURIComponent(showtimeId)}/booking-sessions`, { method: 'POST' }),
  session: (id, signal) => request(`/api/booking-sessions/${encodeURIComponent(id)}`, { signal }),
  seats: (id, seatIds) => request(`/api/booking-sessions/${encodeURIComponent(id)}/seats`, { method: seatIds.length ? 'PUT' : 'DELETE', ...(seatIds.length ? { body: { seatIds } } : {}) }),
  checkout: (id, body) => request(`/api/booking-sessions/${encodeURIComponent(id)}/checkout`, { method: 'POST', body }),
  quote: (id, body) => request(`/api/customer/booking-sessions/${encodeURIComponent(id)}/quote`, { method: 'POST', body }),
  menu: (cinemaId) => request(`/api/customer/cinemas/${encodeURIComponent(cinemaId)}/menu`),
  orders: (page, status) => request(`/api/customer/orders?${new URLSearchParams({ page, ...(status ? { status } : {}) })}`),
  order: (code, signal) => request(`/api/customer/orders/${encodeURIComponent(code)}`, { signal }),
  resendTicket: (code) => request(`/api/customer/orders/${encodeURIComponent(code)}/email`, { method: 'POST' }),
  cancelOrder: (code) => request(`/api/customer/orders/${encodeURIComponent(code)}/cancel`, { method: 'POST' }),
  profile: () => request('/api/customer/profile'),
  loyalty: () => request('/api/customer/loyalty'),
  loyaltyHistory: (page) => request(`/api/customer/loyalty/history?${new URLSearchParams({ page })}`),
  saveProfile: (body) => request('/api/customer/profile', { method: 'PUT', body }),
  changePassword: (body) => request('/api/customer/password', { method: 'PUT', body }),
  resetPassword: (body) => request('/api/auth/password-reset/confirm', { method: 'POST', body }),
  notifications: (page) => request(`/api/customer/notifications?page=${page}`),
  readNotification: (id) => request(`/api/customer/notifications/${id}`, { method: 'PATCH' }),
  cancel: (id) => request(`/api/booking-sessions/${encodeURIComponent(id)}`, { method: 'DELETE' }),
}
