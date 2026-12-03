export class ApiError extends Error {
  constructor(message, status = 0, fields = {}) { super(message); this.status = status; this.fields = fields }
}

export async function request(path, { method = 'GET', body, signal, ...options } = {}) {
  const controller = new AbortController()
  const timeout = setTimeout(() => controller.abort(), 12000)
  const headers = { Accept: 'application/json', ...options.headers }
  try {
    if (method !== 'GET' && method !== 'HEAD') {
      const csrf = await request('/api/auth/csrf', { signal })
      if (!csrf?.headerName || !csrf?.token) throw new ApiError('Không lấy được phiên bảo mật. Vui lòng thử lại.')
      headers[csrf.headerName] = csrf.token
      if (body !== undefined) headers['Content-Type'] = 'application/json'
    }
    const response = await fetch(path, { ...options, method, body: body === undefined ? undefined : JSON.stringify(body), headers, credentials: 'same-origin', signal: signal || controller.signal })
    const result = response.status === 204 ? null : await response.json().catch(() => null)
    if (!response.ok) throw new ApiError(result?.message || (response.status === 401 ? 'Vui lòng đăng nhập để tiếp tục.' : 'Không thể hoàn tất yêu cầu. Vui lòng thử lại.'), response.status, result?.errors)
    return result
  } catch (error) {
    if (error instanceof ApiError) throw error
    throw new ApiError(error.name === 'AbortError' ? 'Kết nối quá thời gian. Vui lòng thử lại.' : 'Chưa kết nối được máy chủ BB Cinema.')
  } finally { clearTimeout(timeout) }
}

export const api = {
  movies: (type = 'now-showing') => request(`/api/movies/${type}`),
  cinemas: () => request('/api/movies/list-cinemahomepage'),
  me: () => request('/api/users/me'),
  login: (body) => request('/api/auth/login', { method: 'POST', body }),
  register: (body) => request('/api/auth/register', { method: 'POST', body }),
  logout: () => request('/api/auth/logout', { method: 'POST' }),
  schedule: (cinemaId, movieId) => request(`/api/showtimes?${new URLSearchParams({ cinemaId, movieId })}`),
  start: (showtimeId) => request(`/api/showtimes/${encodeURIComponent(showtimeId)}/booking-sessions`, { method: 'POST' }),
  session: (id) => request(`/api/booking-sessions/${encodeURIComponent(id)}`),
  seats: (id, seatIds) => request(`/api/booking-sessions/${encodeURIComponent(id)}/seats`, { method: seatIds.length ? 'PUT' : 'DELETE', ...(seatIds.length ? { body: { seatIds } } : {}) }),
  checkout: (id, body) => request(`/api/booking-sessions/${encodeURIComponent(id)}/checkout`, { method: 'POST', ...(body ? { body } : {}) }),
  combos: () => request('/api/offers/catalog'),
  menu: (cinemaId) => request(`/api/customer/cinemas/${encodeURIComponent(cinemaId)}/menu`),
  validatePromotion: (code, subtotal, cinemaId) => request(`/api/offers/validate?${new URLSearchParams({ code, subtotal: String(subtotal), ...(cinemaId ? { cinemaId: String(cinemaId) } : {}) })}`),
  cancel: (id) => request(`/api/booking-sessions/${encodeURIComponent(id)}`, { method: 'DELETE' }),
}
