import test from 'node:test'
import assert from 'node:assert/strict'
import { calculateTotal, createDemoSchedule, createDemoSeatMap, dateKey, parseTime, remainingSeconds, validateSeatGroup } from '../src/lib.js'
import { api, ApiError } from '../src/api.js'

const seat = (gridX, overrides = {}) => ({ seatId: gridX, gridX, gridY: 0, rowLabel: 'A', widthUnits: 1, price: 85000, ...overrides })

test('Ghế liền nhau trong từng hàng và mỗi hàng có ít nhất hai ghế nếu chọn nhiều hàng', () => {
  assert.equal(validateSeatGroup([seat(2), seat(1)]), null)
  assert.match(validateSeatGroup([seat(1), seat(3)]), /liền nhau/)
  const rowB = (x) => seat(x, { seatId: 10 + x, gridY: 1, rowLabel: 'B' })
  assert.equal(validateSeatGroup([seat(1)]), null)
  assert.equal(validateSeatGroup([rowB(2), seat(1), rowB(1), seat(2)]), null)
  assert.match(validateSeatGroup([seat(1), seat(2), rowB(1)]), /ít nhất 2 ghế/)
  assert.match(validateSeatGroup([seat(1), seat(2), rowB(1), rowB(3)]), /liền nhau/)
  assert.match(validateSeatGroup([]), /ít nhất/)
  assert.match(validateSeatGroup(Array.from({ length: 9 }, (_, i) => seat(i))), /tối đa 8/)
})

test('Ghế đôi được tính theo widthUnits, không cộng giá hai lần', () => {
  assert.equal(validateSeatGroup([seat(0, { widthUnits: 2, price: 190000 }), seat(2)]), null)
  assert.equal(calculateTotal([seat(0, { widthUnits: 2, price: 190000 })]).total, 190000)
  assert.match(validateSeatGroup([seat(0, { widthUnits: 2 }), seat(3)]), /liền nhau/)
})

test('Tổng vé, combo và giới hạn mã giảm được tính đúng', () => {
  const products = [{ id: 'couple', price: 109000 }]
  assert.deepEqual(calculateTotal([seat(0), seat(1)], { couple: 1 }, products, 'BBCINEMA10'), { ticketSubtotal: 170000, comboSubtotal: 109000, subtotal: 279000, discount: 27900, total: 251100 })
  assert.equal(calculateTotal([seat(0)], {}, products, 'BBCINEMA10').discount, 0)
  assert.equal(calculateTotal([seat(0, { price: 500000 })], {}, products, 'BBCINEMA10').discount, 30000)
  assert.equal(calculateTotal([seat(0, { price: 150000 })], {}, products, 'OTHER').discount, 0)
})

test('Đồng hồ dùng giờ máy chủ và hạn giữ ghế, không tự gia hạn', () => {
  const now = Date.parse('2026-11-23T10:00:00+07:00')
  assert.equal(remainingSeconds({ sessionExpiresAt: new Date(now + 600000).toISOString(), serverOffset: 30000 }, now), 570)
  assert.equal(remainingSeconds({ sessionExpiresAt: new Date(now + 600000).toISOString(), holdExpiresAt: new Date(now + 120000).toISOString() }, now), 120)
  assert.equal(remainingSeconds({ sessionExpiresAt: new Date(now - 1).toISOString() }, now), 0)
})

test('Lịch chiếu mẫu dùng giờ Việt Nam và không cho đặt suất đã qua', () => {
  const now = new Date('2026-11-23T13:00:00+07:00')
  const schedule = createDemoSchedule('movie', 'cinema', now)
  assert.equal(dateKey(now), '2026-11-23')
  assert.equal(parseTime('2026-11-23T14:00:00').toISOString(), '2026-11-23T07:00:00.000Z')
  assert.equal(schedule.dates.length, 7)
  assert.equal(schedule.dates[0].groups[0].showtimes[0].startTime, '2026-11-23T14:10:00+07:00')
  assert.ok(schedule.dates.flatMap((day) => day.groups.flatMap((group) => group.showtimes)).every((showtime) => parseTime(showtime.startTime) > now))
})

test('Sơ đồ mẫu giữ lối đi, ghế đôi và trạng thái bán cố định', () => {
  const map = createDemoSeatMap({ showtimeId: 'demo' })
  assert.equal(map.seats.length, 75)
  assert.equal(new Set(map.seats.map((item) => item.seatId)).size, map.seats.length)
  assert.equal(map.seats.find((item) => item.label === 'A6').gridX, 6)
  assert.equal(map.seats.find((item) => item.label === 'H1').widthUnits, 2)
  assert.deepEqual(map, createDemoSeatMap({ showtimeId: 'demo' }))
  assert.ok(map.seats.filter((item) => item.availability === 'BOOKED').every((item) => !item.selectable))
})

test('API gửi cookie, CSRF và giữ nguyên ID ghế của máy chủ', async (t) => {
  const calls = []
  t.mock.method(globalThis, 'fetch', async (path, options) => {
    calls.push({ path, options })
    return new Response(JSON.stringify(path === '/api/auth/csrf' ? { headerName: 'X-CSRF-TOKEN', token: 'test-token' } : { sessionId: 'session', selectedSeatIds: [101, 102] }), { status: 200, headers: { 'Content-Type': 'application/json' } })
  })
  const result = await api.seats('session', [101, 102])
  assert.deepEqual(result.selectedSeatIds, [101, 102])
  assert.equal(calls[1].options.credentials, 'same-origin')
  assert.equal(calls[1].options.headers['X-CSRF-TOKEN'], 'test-token')
  assert.equal(calls[1].options.method, 'PUT')
  assert.deepEqual(JSON.parse(calls[1].options.body), { seatIds: [101, 102] })
})

test('Ghế bị trùng từ máy chủ trả lỗi 409, không biến thành đặt vé mẫu', async (t) => {
  t.mock.method(globalThis, 'fetch', async (path) => new Response(JSON.stringify(path === '/api/auth/csrf' ? { headerName: 'X-CSRF-TOKEN', token: 'test-token' } : { message: 'Ghế đã được giữ bởi khách khác' }), { status: path === '/api/auth/csrf' ? 200 : 409, headers: { 'Content-Type': 'application/json' } }))
  await assert.rejects(api.seats('session', [101]), (error) => error instanceof ApiError && error.status === 409 && /khách khác/.test(error.message))
})
