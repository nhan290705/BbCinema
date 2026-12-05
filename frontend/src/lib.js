/** Tên loại ghế tiếng Việt; mã trong dữ liệu (STANDARD/VIP/COUPLE) giữ nguyên. */
export const seatTypeLabel = (name) => ({ STANDARD: 'Ghế thường', VIP: 'Ghế VIP', COUPLE: 'Ghế đôi' })[name] || name
export const money = (amount = 0) => new Intl.NumberFormat('vi-VN', { style: 'currency', currency: 'VND', maximumFractionDigits: 0 }).format(amount)
export const dateKey = (date = new Date()) => new Intl.DateTimeFormat('en-CA', { timeZone: 'Asia/Ho_Chi_Minh', year: 'numeric', month: '2-digit', day: '2-digit' }).format(date)
export const vietnamDate = (value, options = {}) => new Intl.DateTimeFormat('vi-VN', { timeZone: 'Asia/Ho_Chi_Minh', day: '2-digit', month: '2-digit', ...options }).format(parseTime(value))
export function parseTime(value) {
  if (value instanceof Date) return value
  if (typeof value === 'number') return new Date(value)
  return new Date(/^\d{4}-\d\d-\d\dT\d\d:\d\d(?::\d\d(?:\.\d+)?)?$/.test(value) ? `${value}+07:00` : /^\d{4}-\d\d-\d\d$/.test(value) ? `${value}T12:00:00+07:00` : value)
}
export const timeLabel = (value) => vietnamDate(value, { hour: '2-digit', minute: '2-digit' }).split(' ').at(0)
export const clockLabel = (seconds) => `${String(Math.floor(Math.max(0, seconds) / 60)).padStart(2, '0')}:${String(Math.max(0, seconds) % 60).padStart(2, '0')}`
export const normalize = (value = '') => value.normalize('NFD').replace(/[\u0300-\u036f]/g, '').replace(/đ/g, 'd').toLowerCase()
export function readLocal(key, fallback) {
  try { return JSON.parse(localStorage.getItem(`bbcinema:${key}`)) ?? fallback } catch { return fallback }
}
export function writeLocal(key, value) {
  try { localStorage.setItem(`bbcinema:${key}`, JSON.stringify(value)); return true } catch { return false }
}
export function readSession(key, fallback) {
  try { return JSON.parse(sessionStorage.getItem(`bbcinema:${key}`)) ?? fallback } catch { return fallback }
}
export function writeSession(key, value) {
  try { sessionStorage.setItem(`bbcinema:${key}`, JSON.stringify(value)); return true } catch { return false }
}
export const uuid = () => globalThis.crypto?.randomUUID?.() ?? `${Date.now()}-${Math.random().toString(36).slice(2)}`

export function calculateTotal(seats = [], quantities = {}, products = [], promo = '') {
  const ticketSubtotal = seats.reduce((total, seat) => total + Number(seat.price || 0), 0)
  const comboSubtotal = products.reduce((total, product) => total + product.price * (quantities[product.id] || 0), 0)
  const subtotal = ticketSubtotal + comboSubtotal
  const discount = promo === 'BBCINEMA10' && subtotal >= 100000 ? Math.min(30000, Math.round(subtotal * 0.1)) : 0
  return { ticketSubtotal, comboSubtotal, subtotal, discount, total: subtotal - discount }
}

export function validateSeatGroup(seats) {
  if (!seats.length) return 'Vui lòng chọn ít nhất một ghế.'
  if (seats.length > 8) return 'Bạn có thể chọn tối đa 8 ghế trong một lần đặt.'
  const rows = new Map()
  for (const seat of seats) {
    const row = rows.get(seat.gridY) || []
    row.push(seat)
    rows.set(seat.gridY, row)
  }
  for (const row of rows.values()) {
    if (rows.size > 1 && row.length < 2) return 'Khi chọn nhiều hàng, mỗi hàng cần ít nhất 2 ghế liền nhau.'
    row.sort((a, b) => a.gridX - b.gridX)
    for (let i = 1; i < row.length; i++) {
      const previous = row[i - 1]
      if (row[i].rowLabel !== previous.rowLabel || row[i].gridX !== previous.gridX + (previous.widthUnits || 1)) {
        return 'Vui lòng chọn các ghế liền nhau trong từng hàng, không đi qua lối đi.'
      }
    }
  }
  return null
}

export function remainingSeconds(booking, now = Date.now()) {
  if (!booking) return 0
  const deadline = booking.holdExpiresAt || booking.sessionExpiresAt
  return Math.max(0, Math.ceil((parseTime(deadline).getTime() - now - (booking.serverOffset || 0)) / 1000))
}

export function createDemoSchedule(movieId, cinemaId, now = new Date()) {
  const today = dateKey(now)
  const dates = Array.from({ length: 7 }, (_, day) => {
    const date = dateKey(new Date(parseTime(today).getTime() + day * 86400000))
    const showtimes = ['09:15', '11:45', '14:10', '16:40', '19:20', '21:45'].map((time, index) => ({
      showtimeId: `demo-${movieId}-${cinemaId}-${date}-${index}`, auditoriumId: `room-${index % 3 + 1}`, auditoriumName: `Phòng ${index % 3 + 1}`, startTime: `${date}T${time}:00+07:00`, availableSeats: 54 - index * 5, lateNight: false,
    })).filter((showtime) => parseTime(showtime.startTime) > now)
    return { date, groups: [{ format: '2D', languageType: 'PHỤ ĐỀ VIỆT', showtimes }] }
  }).filter((day) => day.groups.some((group) => group.showtimes.length))
  return { movieId, cinemaId, dates }
}

export function createDemoSeatMap(showtime) {
  const seats = []
  for (let row = 0; row < 8; row++) {
    const couple = row === 7
    for (let col = 0; col < (couple ? 5 : 10); col++) {
      const gridX = couple ? col * 2 + (col >= 3 ? 1 : 0) : col + (col >= 5 ? 1 : 0)
      // Bố trí minh hoạ cố định, tránh đổi ghế đã bán mỗi lần render.
      const booked = !couple && ((row * 7 + col * 3) % 17 === 0 || (row === 3 && col > 5 && col < 9))
      seats.push({ seatId: `${String.fromCharCode(65 + row)}${col + 1}`, label: `${String.fromCharCode(65 + row)}${col + 1}`, rowLabel: String.fromCharCode(65 + row), colNumber: col + 1, gridX, gridY: row, widthUnits: couple ? 2 : 1, seatSpan: couple ? 2 : 1, seatTypeName: couple ? 'COUPLE' : row >= 3 ? 'VIP' : 'STANDARD', selectable: !booked, availability: booked ? 'BOOKED' : 'AVAILABLE', price: couple ? 190000 : row >= 3 ? 110000 : 85000 })
    }
  }
  return { showtime, totalRows: 8, totalCols: 11, seats, settings: { screenPosition: 'TOP' } }
}
