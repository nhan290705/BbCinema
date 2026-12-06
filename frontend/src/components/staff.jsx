import { useEffect, useRef, useState } from 'react'
import { flushSync } from 'react-dom'
import QRCode from 'qrcode'
import { request } from '../api.js'
import { useCinema } from '../context.jsx'
import { dateKey, money } from '../lib.js'
import { CinemaLogo, Button, Empty, Field, Icon, Loading } from './ui.jsx'
import { AdmissionQr } from './admission-qr.jsx'
import './staff.css'

const staffBase = '/api/staff/operations'
const managerBase = '/api/manager/operations'
const get = (path, options = {}) => request(path, { cache: 'no-store', ...options })
const send = (path, body, method = 'POST') => get(path, { method, body })
const clock = (value) => value?.slice(11, 16) || '—'
const datetime = (value) => value ? `${value.slice(8, 10)}/${value.slice(5, 7)}/${value.slice(0, 4)} ${clock(value)}` : '—'
const renderError = (error) => error && <p className="form-alert" role="alert">{error}</p>
const labels = {
  OPEN_FOR_SALE: 'Đang bán', SCHEDULED: 'Đã lên lịch', CANCELLED: 'Đã hủy', COMPLETED: 'Đã kết thúc',
  EXPIRED: 'Hết hạn', PENDING: 'Chờ thanh toán', PAID: 'Đã thanh toán', FAILED: 'Thanh toán lỗi',
  NONE: 'Không có combo', UNCLAIMED: 'Chưa giao', SERVED: 'Đã giao',
  SEAT: 'Sự cố ghế', PAYMENT: 'Thanh toán', COMBO: 'Bắp và nước', OPERATIONS: 'Vận hành', HANDOFF: 'Bàn giao ca',
  IN_PROGRESS: 'Đang trong ca', AWAITING_CONFIRMATION: 'Chờ xác nhận ca', AWAITING_HANDOFF: 'Chờ bàn giao',
  MISSED_CONFIRMATION: 'Chưa xác nhận ca', ABSENT: 'Vắng mặt', CHECKED_IN: 'Đã kiểm vé', VALID: 'Chưa sử dụng',
  WRONG_DATE: 'Sai ngày',
}

export function useData(url) {
  const [result, setResult] = useState(null)
  const [revision, reload] = useState(0)
  useEffect(() => {
    if (!url) return
    const controller = new AbortController()
    get(url, { signal: controller.signal }).then((data) => { if (!controller.signal.aborted) setResult({ url, data }) })
      .catch((error) => { if (!controller.signal.aborted) setResult({ url, error: error.message }) })
    return () => controller.abort()
  }, [url, revision])
  return { ...(result?.url === url ? result : {}), reload: () => reload((value) => value + 1) }
}

function DayPicker({ date, onDate, label = 'Ngày chiếu' }) {
  return <Field label={label}><input type="date" required value={date} onChange={(event) => {
    if (event.target.value) onDate(event.target.value)
  }}/></Field>
}

function ShowtimeChoice({ times, value, onChange, required = false }) {
  return <Field label="Suất chiếu"><select required={required} value={value} onChange={(event) => onChange(event.target.value)}>
    <option value="">Chọn suất chiếu</option>
    {times.map((item) => <option key={item.id} value={item.id}>{clock(item.start)} · {item.film} · {item.room}</option>)}
  </select></Field>
}

function Schedule({ date, onDate, times, onTab, onSelect }) {
  const [room, setRoom] = useState('')
  const [period, setPeriod] = useState('')
  const rooms = [...new Set(times.map((item) => item.room))]
  const filtered = times.filter((item) => {
    const hour = Number(clock(item.start).slice(0, 2))
    return (!room || item.room === room) && (!period || (hour < 12 ? 'morning' : hour < 18 ? 'afternoon' : 'evening') === period)
  })
  return <section className="staff-card">
    <h2>Lịch chiếu tại rạp</h2>
    <div className="staff-fields">
      <DayPicker date={date} onDate={onDate}/>
      <Field label="Phòng"><select value={room} onChange={(event) => setRoom(event.target.value)}>
        <option value="">Tất cả phòng</option>{rooms.map((item) => <option key={item}>{item}</option>)}
      </select></Field>
      <Field label="Khung giờ"><select value={period} onChange={(event) => setPeriod(event.target.value)}>
        <option value="">Cả ngày</option><option value="morning">Trước 12:00</option>
        <option value="afternoon">12:00 – 18:00</option><option value="evening">Từ 18:00</option>
      </select></Field>
    </div>
    <div className="staff-list">
      {filtered.map((item) => <article key={item.id} className="staff-row">
        <div><strong>{clock(item.start)} · {item.film}</strong><p>{item.room} · {labels[item.status]}</p>
          <p>{item.sold} ghế đã bán · {item.checkedIn} vé đã kiểm</p></div>
        <div className="staff-actions">
          {item.status === 'OPEN_FOR_SALE' && <>
            <Button variant="secondary" onClick={() => onTab('scan')}>Kiểm vé</Button>
            <Button onClick={() => { onSelect(String(item.id)); onTab('pos') }}>Bán tại quầy</Button>
          </>}
        </div>
      </article>)}
      {!filtered.length && <p>Không có suất phù hợp.</p>}
    </div>
  </section>
}

function Camera({ onCode, onError }) {
  const video = useRef(null)
  const callback = useRef(onCode)
  const errorCallback = useRef(onError)
  useEffect(() => { callback.current = onCode; errorCallback.current = onError }, [onCode, onError])
  useEffect(() => {
    let active = true
    let controls
    const open = async () => {
      if (!navigator.mediaDevices?.getUserMedia) {
        errorCallback.current('Camera cần HTTPS hoặc localhost. Bạn có thể nhập mã vé thủ công.')
        return
      }
      try {
        const { BrowserQRCodeReader } = await import('@zxing/browser')
        if (!active) return
        const reader = new BrowserQRCodeReader()
        controls = await reader.decodeFromConstraints({ audio: false, video: { facingMode: { ideal: 'environment' } } },
          video.current, (result, _error, scanner) => {
            if (!active || !result) return
            active = false
            scanner.stop()
            callback.current(result.getText())
          })
        if (!active) controls.stop()
      } catch {
        if (active) errorCallback.current('Không mở được camera. Kiểm tra quyền camera hoặc nhập mã vé thủ công.')
      }
    }
    open()
    return () => { active = false; controls?.stop() }
  }, [])
  return <video className="staff-camera" ref={video} muted playsInline/>
}

function ScanDesk({ desk, date, onDate }) {
  const [code, setCode] = useState('')
  const [demo, setDemo] = useState(false)
  const [camera, setCamera] = useState(false)
  const [scan, setScan] = useState(null)
  const [error, setError] = useState('')
  const [busy, setBusy] = useState(false)

  useEffect(() => { setScan(null); setError('') }, [date])

  const run = async (value, confirm = false) => {
    const clean = value.trim()
    if (!clean || clean.length > 50) { setError('Nhập mã vé của ghế hợp lệ.'); return }
    setError('')
    setBusy(true)
    try {
      const result = await send(`${staffBase}/tickets/${confirm ? 'check-in' : 'preview'}`, {
        code: clean, scanDate: date, demo,
      })
      setScan(result)
    } catch (failure) { setScan(null); setError(failure.message) } finally { setBusy(false) }
  }

  return <section className="staff-card">
    <h2>Kiểm vé bằng mã ghế</h2>
    <div className="staff-fields staff-scan-date"><DayPicker date={date} onDate={onDate} label="Ngày cần kiểm vé"/></div>
    <form onSubmit={(event) => { event.preventDefault(); run(code) }}>
      <div className="staff-fields">
        <Field label="Mã vé của ghế"><input required maxLength={50} autoComplete="off" placeholder="Nhập hoặc quét mã trên vé" value={code} onChange={(event) => {
          setCode(event.target.value); setScan(null)
        }}/></Field>
      </div>
      {desk.demoCheckIn && <label className="checkbox-label"><input type="checkbox" checked={demo} onChange={(event) => {
        setDemo(event.target.checked); setScan(null)
      }}/>Chế độ kiểm vé mô phỏng</label>}
      <div className="staff-actions">
        <Button type="submit" busy={busy}>Tra cứu vé</Button>
        <Button variant="secondary" disabled={busy} onClick={() => setCamera(!camera)}>{camera ? 'Tắt camera' : 'Quét QR bằng camera'}</Button>
      </div>
    </form>
    {camera && <Camera onCode={(value) => { setCode(value); setCamera(false); run(value) }}
      onError={(message) => { setError(message); setCamera(false) }}/>}
    {renderError(error)}
    {scan && <article className="staff-result" role="status">
      <h3>{scan.message}</h3>
      {scan.film && <p>{scan.film} · {scan.cinema} · {scan.room} · {datetime(scan.start)} · Ghế <strong>{scan.seat}</strong></p>}
      {scan.demo && <p>Vé mô phỏng</p>}
      {!!scan.products?.length && <div className="staff-scan-products"><strong>Combo bắp nước trong đơn</strong><ul>{scan.products.map((item) => <li key={item.id}>{item.quantity} × {item.name} · {money(item.total)}</li>)}</ul></div>}
      {scan.status === 'VALID' && <Button icon="check" busy={busy} onClick={() => run(scan.code, true)}>Xác nhận cho khách vào</Button>}
    </article>}
  </section>
}

function Receipt({ order }) {
  return <section className="staff-receipt">
    <CinemaLogo ticket/>
    <h2>{order.film || 'Chi tiết đơn'}</h2>
    <p>{order.start ? `${order.cinema} · ${order.room} · ${datetime(order.start)}` : `${order.cinema} · Mua combo và dịch vụ tại quầy`}</p>
    <p>Mã đơn <strong>{order.code}</strong> · {labels[order.payment]} · {money(order.total)}</p>
    {order.tickets.length > 0 && <><p>Ghế {order.tickets.map((item) => item.seat).join(', ')}</p>
      <AdmissionQr code={order.code} demo={order.tickets.some((item) => item.demo)}/></>}
  </section>
}

// Ảnh vé PNG cùng mẫu với vé khách tải về và vé gửi email.
async function ticketImage(code) {
  const response = await fetch(`${staffBase}/orders/${encodeURIComponent(code)}/ticket.png`,
    { cache: 'no-store', credentials: 'same-origin' }).catch(() => null)
  if (!response?.ok) throw new Error((await response?.json().catch(() => null))?.message || 'Không tải được ảnh vé để in. Vui lòng thử lại.')
  const url = URL.createObjectURL(await response.blob())
  const image = new Image()
  image.src = url
  await image.decode()
  return url
}

function OrderDesk({ initialCode = '', printOnOpen = false, onPrintStarted }) {
  const [code, setCode] = useState(initialCode)
  const [order, setOrder] = useState(null)
  const [ticket, setTicket] = useState('')
  const [error, setError] = useState('')
  const [status, setStatus] = useState('')
  const [busy, setBusy] = useState(false)
  const printPending = useRef(printOnOpen)
  useEffect(() => () => { if (ticket) URL.revokeObjectURL(ticket) }, [ticket])
  const printTicket = async (orderCode) => {
    const url = await ticketImage(orderCode)
    flushSync(() => setTicket(url))
    document.body.classList.add('staff-printing')
    await new Promise((resolve) => requestAnimationFrame(resolve))
    try { window.print() } finally { document.body.classList.remove('staff-printing') }
  }
  // operation 'paid': vừa thanh toán tại quầy, in vé lần đầu (không ghi "In lại vé" vào nhật ký thao tác).
  const lookup = async (value, operation) => {
    const clean = value.trim()
    if (!clean) return
    const path = `${staffBase}/orders/${encodeURIComponent(clean)}`
    setError('')
    setStatus('')
    setBusy(true)
    try {
      const result = await (operation && operation !== 'paid' ? send(`${path}/${operation}`) : get(path))
      setOrder(result)
      if (operation === 'email') setStatus('Đã gửi vé đến email người nhận.')
      if (operation === 'deliver') setStatus('Đã ghi nhận bàn giao bắp và nước.')
      if ((operation === 'print' || operation === 'paid') && result.payment === 'PAID' && result.tickets.length) {
        await printTicket(result.code)
        if (operation === 'paid') setStatus('Đã thanh toán và mở hộp thoại in vé. Nếu chưa in được, bấm "In lại vé".')
      }
    } catch (failure) {
      if (!operation) setOrder(null)
      setError(failure.message)
    } finally { setBusy(false) }
  }
  useEffect(() => {
    if (!initialCode) return
    // Chỉ tự in một lần (StrictMode chạy effect hai lần; quay lại tab sau đó không in lại).
    const print = printPending.current
    printPending.current = false
    if (print) onPrintStarted?.()
    lookup(initialCode, print ? 'paid' : undefined)
  }, [initialCode])
  return <section className="staff-card">
    <h2>Tra cứu đơn và giao combo</h2>
    <form onSubmit={(event) => { event.preventDefault(); lookup(code) }} className="staff-search">
      <Field label="Mã đơn hoặc mã vé"><input value={code} maxLength={50} required onChange={(event) => setCode(event.target.value)}/></Field>
      <Button type="submit" busy={busy}>Tra cứu</Button>
    </form>
    {renderError(error)}
    {status && <p role="status">{status}</p>}
    {ticket && <figure className="staff-print"><img src={ticket} alt={`Vé đơn ${order?.code || ''}`}/></figure>}
    {order && <>
      <Receipt order={order}/>
      <h3>Bắp và nước · {labels[order.fnb]}</h3>
      <ul className="staff-lines">{order.products.map((line) => <li key={line.id}>{line.quantity} × {line.name} · {money(line.total)}</li>)}</ul>
      {order.servedAt && <p>Đã giao bởi {order.servedBy} lúc {datetime(order.servedAt)}.</p>}
      {order.payment === 'PAID' && <div className="staff-actions">
        {order.fnb === 'UNCLAIMED' && <Button disabled={busy} onClick={() => lookup(order.code, 'deliver')}>Xác nhận đã giao combo</Button>}
        {!!order.tickets.length && <>
          <Button variant="secondary" disabled={busy} onClick={() => lookup(order.code, 'print')}>In lại vé</Button>
          <Button variant="secondary" disabled={busy || !order.emailAvailable} onClick={() => lookup(order.code, 'email')}>Gửi lại qua email</Button>
        </>}
      </div>}
    </>}
  </section>
}

function CounterPaymentQr({ payment, onCancel, onRetry, busy = false }) {
  const [origin, setOrigin] = useState(() => ['localhost', '127.0.0.1', '[::1]'].includes(location.hostname)
    ? payment.paymentOrigin || '' : location.origin)
  const [qr, setQr] = useState(null)
  let paymentUrl = ''
  try {
    const url = new URL(origin.trim())
    const privateHost = /^(?:10[.]|192[.]168[.]|172[.](?:1[6-9]|2[0-9]|3[01])[.])/.test(url.hostname)
      && /^[0-9.]+$/.test(url.hostname)
    if (['http:', 'https:'].includes(url.protocol) && (privateHost || url.origin === location.origin ||
        url.origin === payment.paymentOrigin) && !url.username && !url.password) {
      paymentUrl = new URL(`/pay/demo/${payment.token}`, url.origin).href
    }
  } catch { /* Chờ nhập địa chỉ máy chủ hợp lệ. */ }
  useEffect(() => {
    if (!paymentUrl || payment.status === 'EXPIRED') return
    let active = true
    QRCode.toString(paymentUrl, { type: 'svg', width: 250, margin: 4, errorCorrectionLevel: 'M' })
      .then((image) => { if (active) setQr({ url: paymentUrl, image: `data:image/svg+xml,${encodeURIComponent(image)}` }) })
      .catch(() => { if (active) setQr({ url: paymentUrl, image: null }) })
    return () => { active = false }
  }, [paymentUrl, payment.status])
  const expired = payment.status === 'EXPIRED' || payment.paymentStatus === 'EXPIRED'
  return <section className="staff-result staff-payment-qr">
    <div><h3>{expired ? 'Mã QR đã hết hạn' : 'Quét QR để thanh toán'}</h3>
      <p>Mã đơn <strong>{payment.orderCode}</strong> · {money(payment.amount ?? payment.finalAmount)}</p>
      <p>{expired ? 'Đơn đã hết hạn, doanh thu chưa được ghi nhận.' : 'Dùng điện thoại cùng mạng Wi-Fi, quét mã và xác nhận đơn trên trang thanh toán thử nghiệm.'}</p>
    </div>
    {!expired && paymentUrl && qr?.url === paymentUrl && qr.image && <img width="250" height="250" src={qr.image} alt="Mã QR thanh toán tại quầy"/>}
    {!expired && paymentUrl && <a className="text-link" href={paymentUrl} target="_blank" rel="noreferrer">Mở trang thanh toán</a>}
    {!expired && <details open={!paymentUrl || undefined}><summary>Đổi địa chỉ máy chủ cho điện thoại</summary>
      <Field label="Địa chỉ máy tính trong mạng Wi-Fi"><input type="url" value={origin}
        placeholder="http://192.168.1.10:8080" onChange={(event) => setOrigin(event.target.value)}/></Field>
      {!paymentUrl && <p>Nhập IP nội bộ của máy tính đang chạy ứng dụng và cổng Spring Boot.</p>}
    </details>}
    <div className="staff-actions">
      {expired && onRetry && <Button disabled={busy} onClick={onRetry}>Tạo QR mới</Button>}
      <Button variant="secondary" disabled={busy} onClick={onCancel}>{expired ? 'Quay lại đơn hàng' : 'Hủy đơn QR'}</Button>
    </div>
  </section>
}

function Counter({ times, selected, onSelect, onOrder }) {
  const [session, setSession] = useState(null)
  const [seats, setSeats] = useState([])
  const [quantities, setQuantities] = useState({})
  const [quote, setQuote] = useState(null)
  const [payment, setPayment] = useState(null)
  const [recipient, setRecipient] = useState({ fullName: '', email: '', phone: '' })
  const [withEmail, setWithEmail] = useState(false)
  const [busy, setBusy] = useState(false)
  const [error, setError] = useState('')
  const menu = useData(`${staffBase}/menu`)
  const { confirm } = useCinema()

  const act = async (handler) => {
    if (busy) return
    setBusy(true)
    setError('')
    try { await handler() } catch (failure) { setError(failure.message) } finally { setBusy(false) }
  }
  const base = session ? `${staffBase}/pos/${session.sessionId}` : ''
  const cart = { quantities }
  const begin = () => act(async () => {
    const next = await send(`${staffBase}/pos/showtimes/${selected}`)
    setSession(next)
    setSeats(next.selectedSeatIds)
    setQuantities({})
    setQuote(null)
    setPayment(next.order?.paymentStatus === 'PENDING' && next.order?.demoPaymentToken ? next.order : null)
  })
  const hold = () => act(async () => {
    const updated = await send(`${base}/seats`, { seatIds: seats }, 'PUT')
    setSession(updated)
    setQuote(await send(`${base}/quote`, cart))
  })
  const reopen = () => act(async () => {
    const next = await get(base)
    setSession(next)
    setPayment(next.order?.paymentStatus === 'PENDING' && next.order?.demoPaymentToken ? next.order : null)
    setQuote(null)
  })
  const release = () => act(async () => {
    await send(base, undefined, 'DELETE')
    setSession(null); setSeats([]); setQuote(null); setPayment(null)
  })
  const createQr = () => act(async () => {
    const next = await send(`${base}/qr`, { amount: quote.total, recipient: withEmail ? recipient : null, cart })
    setSession(next)
    setPayment(next.order)
  })
  const finish = async (event) => {
    event.preventDefault()
    if (!quote || !await confirm({ title: 'Ghi nhận đã thu tiền mặt?', text: `Xác nhận đã nhận đủ ${money(quote.total)} để phát vé.`, label: 'Đã nhận đủ tiền' })) return
    act(async () => {
      const result = await send(`${base}/cash`, { amount: quote.total, recipient: withEmail ? recipient : null, cart })
      onOrder(result.order.orderCode, true)
    })
  }
  useEffect(() => {
    if (!payment || !session?.sessionId) return
    let active = true
    const poll = async () => {
      try {
        const next = await get(`${staffBase}/pos/${session.sessionId}`)
        if (!active) return
        setSession(next)
        if (next.order?.paymentStatus === 'PAID') {
          setPayment(null)
          setQuote(null)
          onOrder(next.order.orderCode, true)
        } else if (next.order?.paymentStatus === 'EXPIRED') {
          setPayment(next.order)
        }
      } catch { /* Lần kiểm tra tiếp theo sẽ thử lại. */ }
    }
    poll()
    const timer = window.setInterval(poll, 1800)
    return () => { active = false; window.clearInterval(timer) }
  }, [payment?.orderCode, session?.sessionId])

  return <section className="staff-card">
    <h2>Bán vé tại quầy</h2>
    {!session ? <form className="staff-search" onSubmit={(event) => { event.preventDefault(); begin() }}>
      <ShowtimeChoice required times={times.filter((item) => item.status === 'OPEN_FOR_SALE')} value={selected} onChange={onSelect}/>
      <Button type="submit" busy={busy}>Mở sơ đồ ghế</Button>
    </form> : <>
      <p>{session.seatMap.showtime.movieTitle} · {session.seatMap.showtime.auditoriumName} · {clock(session.seatMap.showtime.startTime)}</p>
      {session.status === 'EXPIRED' || session.status === 'CANCELLED' ? <Button onClick={release} busy={busy}>Chọn lại suất</Button> : <>
        {!quote && <>
          <p className="staff-screen">MÀN HÌNH</p>
          <div className="staff-seat-scroll"><div className="staff-seat-grid" style={{ gridTemplateColumns: `repeat(${session.seatMap.totalCols}, 42px)` }}>
            {session.seatMap.seats.filter((seat) => seat.availability !== 'AISLE').map((seat) => <button key={seat.seatId}
              type="button" className="staff-seat" aria-pressed={seats.includes(seat.seatId)} aria-label={`Ghế ${seat.label} · ${money(seat.price)}`}
              disabled={!seat.selectable || busy} style={{ gridColumn: `${seat.gridX + 1} / span ${seat.widthUnits || 1}`, gridRow: seat.gridY + 1 }}
              onClick={() => setSeats((items) => items.includes(seat.seatId) ? items.filter((id) => id !== seat.seatId) : [...items, seat.seatId])}>{seat.label}</button>)}
          </div></div>
          <p>{seats.length} ghế đã chọn. Ghế đã bán hoặc đang được khách khác giữ sẽ bị khóa.</p>
          <h3>Combo và dịch vụ</h3>
          <div className="staff-fields">{menu.data?.map((item) => <Field key={item.id} label={`${item.name} · ${money(item.price)} · Còn ${item.stock}`}>
            <input type="number" min="0" max={Math.min(10, item.stock)} value={quantities[item.id] || 0}
              onChange={(event) => setQuantities({ ...quantities, [item.id]: Math.max(0, Math.min(10, item.stock, Math.floor(Number(event.target.value) || 0))) })}/>
          </Field>)}</div>
          {renderError(menu.error)}
          <Button disabled={!seats.length} busy={busy} onClick={hold}>Giữ ghế và tính tiền</Button>
        </>}
        {quote && !payment && <form onSubmit={finish}>
          <dl className="staff-totals"><dt>Tiền vé</dt><dd>{money(quote.ticketSubtotal)}</dd>
            <dt>Combo và dịch vụ</dt><dd>{money(quote.comboSubtotal)}</dd><dt>Tổng thanh toán</dt><dd><strong>{money(quote.total)}</strong></dd></dl>
          <p>Giữ ghế đến {datetime(session.holdExpiresAt)}.</p>
          <label className="checkbox-label"><input type="checkbox" checked={withEmail} onChange={(event) => setWithEmail(event.target.checked)}/>Thêm thông tin nhận vé</label>
          {withEmail && <div className="staff-fields">
            {[['fullName', 'Họ tên'], ['email', 'Email'], ['phone', 'Số điện thoại']].map(([name, label]) =>
              <Field key={name} label={label}><input required type={name === 'email' ? 'email' : name === 'phone' ? 'tel' : 'text'}
                pattern={name === 'phone' ? '0[0-9]{9}' : undefined} maxLength={name === 'phone' ? 10 : name === 'email' ? 120 : 100}
                value={recipient[name]} onChange={(event) => setRecipient({ ...recipient, [name]: event.target.value })}/></Field>)}
          </div>}
          <div className="staff-actions"><Button type="button" busy={busy} onClick={createQr}>Tạo QR thanh toán</Button>
            <Button type="submit" variant="secondary" busy={busy}>Ghi nhận tiền mặt</Button>
            <Button variant="secondary" disabled={busy} onClick={reopen}>Sửa ghế hoặc combo</Button></div>
        </form>}
        {payment && <CounterPaymentQr payment={{ orderCode: payment.orderCode, amount: payment.finalAmount,
          status: payment.paymentStatus, token: payment.demoPaymentToken, paymentOrigin: payment.demoPaymentOrigin }}
          busy={busy} onCancel={release}/>} 
        {!payment && <div className="staff-actions"><Button variant="secondary" disabled={busy} onClick={release}>Bỏ lượt giữ ghế</Button></div>}
      </>}
    </>}
    {renderError(error)}
  </section>
}

function ProductSale({ onOrder }) {
  const menu = useData(`${staffBase}/menu`)
  const { confirm } = useCinema()
  const [quantities, setQuantities] = useState({})
  const [promo, setPromo] = useState('')
  const [quote, setQuote] = useState(null)
  const [payment, setPayment] = useState(null)
  const [busy, setBusy] = useState(false)
  const [error, setError] = useState('')
  const cart = { quantities, promo: promo.trim() || null }
  const selectedCount = Object.values(quantities).reduce((sum, value) => sum + (Number(value) || 0), 0)

  const calculate = async () => {
    if (!selectedCount) { setError('Chọn ít nhất một combo hoặc dịch vụ.'); return }
    setBusy(true); setError('')
    try { setQuote(await send(`${staffBase}/pos/products/quote`, cart)) }
    catch (failure) { setQuote(null); setError(failure.message) }
    finally { setBusy(false) }
  }

  const checkout = async () => {
    if (!quote || !await confirm({ title: 'Ghi nhận bán combo và dịch vụ?', text: `Xác nhận đã nhận đủ ${money(quote.total)} tiền mặt.`, label: 'Đã nhận đủ tiền' })) return
    setBusy(true); setError('')
    try {
      const order = await send(`${staffBase}/pos/products/cash`, { amount: quote.total, cart })
      onOrder(order.code)
    } catch (failure) { setQuote(null); setError(failure.message) }
    finally { setBusy(false) }
  }

  const createQr = async () => {
    if (!quote) return
    setBusy(true); setError('')
    try {
      if (payment?.status === 'EXPIRED') {
        await send(`${staffBase}/pos/products/${encodeURIComponent(payment.orderCode)}`, undefined, 'DELETE')
      }
      setPayment(await send(`${staffBase}/pos/products/qr`, { amount: quote.total, cart }))
    } catch (failure) { setError(failure.message) }
    finally { setBusy(false) }
  }

  const cancelQr = async () => {
    if (!payment) return
    setBusy(true); setError('')
    try {
      await send(`${staffBase}/pos/products/${encodeURIComponent(payment.orderCode)}`, undefined, 'DELETE')
      setPayment(null); setQuote(null)
    } catch (failure) { setError(failure.message) }
    finally { setBusy(false) }
  }

  useEffect(() => {
    if (!payment || payment.status !== 'PENDING') return
    let active = true
    const poll = async () => {
      try {
        const order = await get(`${staffBase}/orders/${encodeURIComponent(payment.orderCode)}`)
        if (!active) return
        if (order.payment === 'PAID') {
          setPayment(null)
          onOrder(order.code)
        } else if (order.payment === 'EXPIRED') {
          setPayment((current) => current ? { ...current, status: 'EXPIRED' } : current)
        }
      } catch { /* Lần kiểm tra tiếp theo sẽ thử lại. */ }
    }
    poll()
    const timer = window.setInterval(poll, 1800)
    return () => { active = false; window.clearInterval(timer) }
  }, [payment?.orderCode, payment?.status])

  return <section className="staff-card">
    <div><h2>Bán combo và dịch vụ</h2><p>Bán riêng tại quầy, không cần tạo vé xem phim. Danh sách lấy từ các dịch vụ Admin đang mở bán.</p></div>
    {menu.error && renderError(menu.error)}
    {menu.data?.length ? <div className="staff-product-grid">{menu.data.map((item) => <article className="staff-product" key={item.id}>
      <div><strong>{item.name}</strong><span>{item.category} · {money(item.price)}</span><small>Còn {item.stock}</small></div>
      <Field label="Số lượng"><input type="number" min="0" max={Math.min(10, item.stock)} disabled={!item.stock || busy || !!payment}
        value={quantities[item.id] || 0} onChange={(event) => {
          setQuantities({ ...quantities, [item.id]: Math.max(0, Math.min(10, item.stock, Math.floor(Number(event.target.value) || 0))) }); setQuote(null)
        }}/></Field>
    </article>)}</div> : menu.data ? <p>Hiện chưa có combo hoặc dịch vụ đang mở bán tại rạp này.</p> : !menu.error && <Loading/>}
    <div className="staff-product-promo"><Field label="Mã voucher (nếu có)"><input maxLength={50} value={promo} disabled={busy || !!payment}
      onChange={(event) => { setPromo(event.target.value); setQuote(null) }} placeholder="Nhập mã ưu đãi"/></Field></div>
    {quote && <div className="staff-result">
      <strong>Chi tiết đơn dự kiến</strong>
      <ul className="staff-lines">{quote.products.map((line) => <li key={line.id}>{line.quantity} × {line.name} · {money(line.total)}</li>)}</ul>
      <dl className="staff-totals"><dt>Combo và dịch vụ</dt><dd>{money(quote.comboSubtotal)}</dd>
        {Number(quote.discount) > 0 && <><dt>Giảm giá</dt><dd>−{money(quote.discount)}</dd></>}
        <dt>Tổng cần thu</dt><dd><strong>{money(quote.total)}</strong></dd></dl>
    </div>}
    {payment && <CounterPaymentQr payment={payment} busy={busy} onCancel={cancelQr}
      onRetry={payment.status === 'EXPIRED' ? createQr : undefined}/>} 
    {renderError(error)}
    <div className="staff-actions">
      {!payment && (!quote ? <Button disabled={!selectedCount || !menu.data?.length} busy={busy} onClick={calculate}>Tính tiền</Button> : <>
        <Button busy={busy} onClick={createQr}>Tạo QR thanh toán</Button>
        <Button busy={busy} onClick={checkout}>Xác nhận đã thu tiền</Button>
        <Button variant="secondary" disabled={busy} onClick={() => setQuote(null)}>Sửa đơn</Button>
      </>)}
    </div>
  </section>
}

export function IncidentList({ items, manager, onResolved }) {
  const [notes, setNotes] = useState({})
  const [error, setError] = useState('')
  const [busy, setBusy] = useState(null)
  const resolve = async (event, item) => {
    event.preventDefault()
    setBusy(item.id)
    setError('')
    try { await send(`${managerBase}/incidents/${item.id}/resolve`, { note: notes[item.id].trim() }); onResolved() }
    catch (failure) { setError(failure.message) } finally { setBusy(null) }
  }
  return <div className="staff-list">
    {renderError(error)}
    {items.map((item) => <article className="staff-row" key={item.id}>
      <div><h3>{labels[item.kind]} · {item.resolvedAt ? 'Đã xử lý' : 'Đang mở'}</h3>
        <p>{item.description}</p><small>{item.reporter} · {datetime(item.createdAt)}{item.orderCode ? ` · Đơn ${item.orderCode}` : ''}{item.showtimeId ? ` · Suất #${item.showtimeId}` : ''}</small>
        {item.resolution && <p>Phản hồi Quản lý: {item.resolution}</p>}
        {manager && !item.resolvedAt && <form onSubmit={(event) => resolve(event, item)}>
          <Field label="Ghi chú xử lý"><input required maxLength={1000} value={notes[item.id] || ''}
            onChange={(event) => setNotes({ ...notes, [item.id]: event.target.value })}/></Field>
          <Button type="submit" busy={busy === item.id} disabled={!!busy}>Đánh dấu đã xử lý</Button>
        </form>}
      </div>
    </article>)}
    {!items.length && <p>Chưa có báo cáo trong danh sách này.</p>}
  </div>
}

function ReportDesk({ times }) {
  const list = useData(`${staffBase}/incidents`)
  const [kind, setKind] = useState('SEAT')
  const [description, setDescription] = useState('')
  const [showtime, setShowtime] = useState('')
  const [orderCode, setOrderCode] = useState('')
  const [error, setError] = useState('')
  const [busy, setBusy] = useState(false)
  const submit = async (event) => {
    event.preventDefault()
    setBusy(true)
    setError('')
    try {
      await send(`${staffBase}/incidents`, { kind, description: description.trim(), showtimeId: showtime ? Number(showtime) : null, orderCode: orderCode.trim() })
      setDescription(''); setOrderCode(''); list.reload()
    } catch (failure) { setError(failure.message) } finally { setBusy(false) }
  }
  return <section className="staff-card">
    <h2>Báo sự cố và bàn giao cho Quản lý</h2>
    <form onSubmit={submit}>
      <div className="staff-fields">
        <Field label="Loại báo cáo"><select value={kind} onChange={(event) => setKind(event.target.value)}>
          {['SEAT', 'PAYMENT', 'COMBO', 'OPERATIONS', 'HANDOFF'].map((id) => <option key={id} value={id}>{labels[id]}</option>)}
        </select></Field>
        <ShowtimeChoice times={times} value={showtime} onChange={setShowtime}/>
        <Field label="Mã đơn liên quan (nếu có)"><input maxLength={50} value={orderCode} onChange={(event) => setOrderCode(event.target.value)}/></Field>
      </div>
      <Field label="Mô tả"><textarea required maxLength={1000} value={description} onChange={(event) => setDescription(event.target.value)}/></Field>
      <Button type="submit" busy={busy}>Gửi cho Quản lý</Button>
    </form>
    {renderError(error || list.error)}
    <IncidentList items={list.data || []}/>
  </section>
}

function HandoffDesk({ onTab }) {
  const [shift, setShift] = useState('')
  const data = useData(`${staffBase}/handoff${shift ? `?shiftId=${shift}` : ''}`)
  const [opening, setOpening] = useState('0')
  const [actualCash, setActualCash] = useState('')
  const [nextShift, setNextShift] = useState('')
  const [note, setNote] = useState('')
  const [busy, setBusy] = useState(false)
  const [error, setError] = useState('')
  const current = data.data?.selectedShift
  const incoming = data.data?.incomingShift
  useEffect(() => {
    if (current && ['IN_PROGRESS', 'AWAITING_HANDOFF'].includes(current.status)) {
      setActualCash(String(Number(current.openingCash || 0) + Number(data.data?.cashSales || 0)))
    }
  }, [current?.id, current?.status, data.data?.cashSales])
  const confirmShift = async () => {
    if (!current) return
    setBusy(true); setError('')
    try {
      await send(`${staffBase}/shifts/${current.id}/confirm`, { openingCash: Number(opening) })
      data.reload()
    } catch (failure) { setError(failure.message) } finally { setBusy(false) }
  }
  const completeShift = async (event) => {
    event.preventDefault()
    if (!current) return
    setBusy(true); setError('')
    try {
      await send(`${staffBase}/shifts/${current.id}/handoff`, {
        actualCash: Number(actualCash), nextShiftId: nextShift ? Number(nextShift) : null, note: note.trim() || null,
      })
      data.reload()
    } catch (failure) { setError(failure.message) } finally { setBusy(false) }
  }
  const expectedCash = Number(current?.openingCash || 0) + Number(data.data?.cashSales || 0)
  const minutesWorked = current?.actualStart
    ? Math.max(0, Math.round(((current.actualEnd ? new Date(current.actualEnd) : new Date()) - new Date(current.actualStart)) / 60000)) : 0
  return <section className="staff-card"><h2>Ca làm và bàn giao</h2>
    {renderError(data.error)}
    {data.data ? <>
      <Field label="Ca cần xem"><select value={shift} onChange={(event) => setShift(event.target.value)}>
        <option value="">Ca hiện tại hoặc tổng hôm nay</option>
        {data.data.shifts.map((item) => <option key={item.id} value={item.id}>{datetime(item.start)} – {datetime(item.end)} · {labels[item.status]}</option>)}
      </select></Field>
      {!data.data.shifts.length && <p>Chưa có ca được phân.</p>}
      {current && <section className="staff-result staff-shift-panel">
        <h3>Ca của bạn · {labels[current.status] || current.status}</h3>
        <p>Ca dự kiến {datetime(current.start)} – {datetime(current.end)}</p>
        {incoming && <div className="staff-notice"><strong>Bàn giao từ {incoming.employee}</strong>
          <p>Tiền quỹ chuyển sang ca này: {money(incoming.closingCash)}{incoming.handoffNote ? ` · ${incoming.handoffNote}` : ''}</p></div>}
        {current.status === 'MISSED_CONFIRMATION' && <p className="staff-notice" role="alert">Ca đã hết giờ mà chưa được xác nhận. Vui lòng liên hệ Quản lý để cập nhật tình trạng.</p>}
        <dl className="staff-totals">
          <dt>Bắt đầu thực tế</dt><dd>{datetime(current.actualStart)}</dd><dt>Thời gian đã làm</dt><dd>{Math.floor(minutesWorked / 60)} giờ {minutesWorked % 60} phút</dd>
          <dt>Doanh thu đơn tại quầy</dt><dd>{money(data.data.countedRevenue)}</dd><dt>Tiền mặt đã bán</dt><dd>{money(data.data.cashSales)}</dd>
          <dt>Tiền quỹ dự kiến</dt><dd>{money(expectedCash)}</dd><dt>Kết thúc thực tế</dt><dd>{datetime(current.actualEnd)}</dd>
          <dt>Bàn giao cho</dt><dd>{current.handoffToEmployee || '—'}</dd>
        </dl>
        {(current.status === 'SCHEDULED' || current.status === 'AWAITING_CONFIRMATION') && <div className="staff-result">
          <h4>Xác nhận bắt đầu ca</h4>
          {incoming ? <p>Tiền quỹ đầu ca sẽ nhận từ ca trước: <strong>{money(incoming.closingCash)}</strong>.</p> :
            <Field label="Tiền quỹ đầu ca"><input type="number" min="0" step="1000" value={opening} onChange={(event) => setOpening(event.target.value)}/></Field>}
          <Button disabled={busy || new Date(current.start).getTime() - Date.now() > 30 * 60 * 1000} onClick={confirmShift}>Xác nhận ca làm</Button>
        </div>}
        {(current.status === 'IN_PROGRESS' || current.status === 'AWAITING_HANDOFF') && <form className="staff-result" onSubmit={completeShift}>
          <h4>Kết thúc ca và bàn giao</h4>
          <div className="staff-fields">
            <Field label="Tiền mặt thực nhận trong quỹ"><input type="number" min="0" step="1000" required value={actualCash}
              onChange={(event) => setActualCash(event.target.value)}/></Field>
            <Field label="Bàn giao cho ca tiếp theo"><select value={nextShift} onChange={(event) => setNextShift(event.target.value)}>
              <option value="">Chưa chọn nhân viên ca sau</option>{data.data.nextShifts.map((item) => <option key={item.id} value={item.id}>
                {item.employee} · {datetime(item.start)} – {datetime(item.end)}</option>)}
            </select></Field>
          </div>
          <p>Tiền mặt dự kiến trong quỹ: {money(expectedCash)} · Chênh lệch: {actualCash === '' ? '—' : money(Number(actualCash) - expectedCash)}.</p>
          <Field label="Ghi chú bàn giao hoặc giải trình chênh lệch"><textarea maxLength={1000} value={note} onChange={(event) => setNote(event.target.value)}/></Field>
          {renderError(error)}
          <Button type="submit" busy={busy}>Chốt ca và bàn giao</Button>
        </form>}
        {current.status === 'COMPLETED' && <p>Đã bàn giao bởi {current.closedBy || '—'} lúc {datetime(current.actualEnd)}.
          {current.handoffNote ? ` Ghi chú: ${current.handoffNote}` : ''}</p>}
      </section>}
      {renderError(error)}
      <dl className="staff-totals"><dt>Vé đã kiểm</dt><dd>{data.data.checkedIn}</dd><dt>Đơn đã bán tại quầy trong ca</dt><dd>{data.data.counterOrders}</dd>
        <dt>Đơn combo chưa giao tại rạp</dt><dd>{data.data.combosPending}</dd><dt>Sự cố còn mở tại rạp</dt><dd>{data.data.openIncidents}</dd></dl>
      <div className="staff-actions"><Button onClick={() => onTab('reports')}>Mở báo cáo và ghi chú bàn giao</Button>
        <Button variant="secondary" onClick={data.reload}>Làm mới</Button></div>
    </> : !data.error && <Loading/>}
  </section>
}

function StaffHome({ date, onDate, times, onTab, onSelect }) {
  const sold = times.reduce((sum, item) => sum + Number(item.sold || 0), 0)
  const checked = times.reduce((sum, item) => sum + Number(item.checkedIn || 0), 0)
  return <div className="staff-home">
    <section className="staff-home-heading">
      <div><span className="staff-eyebrow">TỔNG QUAN HOẠT ĐỘNG</span><h2>Chào mừng trở lại</h2>
        <p>Theo dõi lịch chiếu, kiểm vé và bán dịch vụ tại rạp.</p></div>
      <DayPicker date={date} onDate={onDate} label="Ngày làm việc"/>
    </section>
    <div className="staff-metric-grid">
      <article className="staff-metric"><span className="staff-metric-icon"><Icon name="film"/></span><div><strong>{times.length}</strong><span>Suất chiếu trong ngày</span></div></article>
      <article className="staff-metric"><span className="staff-metric-icon"><Icon name="ticket"/></span><div><strong>{sold}</strong><span>Vé đã bán</span></div></article>
      <article className="staff-metric"><span className="staff-metric-icon"><Icon name="check"/></span><div><strong>{checked}</strong><span>Vé đã kiểm</span></div></article>
      <article className="staff-metric staff-metric-action"><span className="staff-metric-icon"><Icon name="popcorn"/></span><div><strong>Bán dịch vụ</strong><span>Combo và bắp nước</span></div>
        <Button onClick={() => onTab('service')}>Mở quầy</Button></article>
    </div>
    <div className="staff-home-columns">
      <section className="staff-card staff-home-schedule">
        <div className="staff-section-heading"><div><h2>Lịch chiếu trong ngày</h2><p>{date.split('-').reverse().join('/')}</p></div>
          <Button variant="secondary" onClick={() => onTab('schedule')}>Xem lịch</Button></div>
        <div className="staff-list">{times.slice(0, 7).map((item) => <article className="staff-row" key={item.id}>
          <div><strong>{clock(item.start)} · {item.film}</strong><p>{item.room} · {labels[item.status]}</p>
            <small>{item.sold} vé đã bán · {item.checkedIn} đã kiểm</small></div>
          <div className="staff-actions"><Button variant="secondary" onClick={() => onTab('scan')}>Kiểm vé</Button>
            {item.status === 'OPEN_FOR_SALE' && <Button onClick={() => { onSelect(String(item.id)); onTab('pos') }}>Bán vé</Button>}</div>
        </article>)}{!times.length && <p>Không có suất chiếu trong ngày đã chọn.</p>}</div>
      </section>
      <section className="staff-card staff-home-quick">
        <h2>Thao tác nhanh</h2>
        <button className="staff-quick-link" onClick={() => onTab('scan')}><span><Icon name="ticket"/></span><span><strong>Kiểm vé</strong><small>Tra cứu bằng mã ghế và xác nhận vào rạp</small></span><Icon name="chevron"/></button>
        <button className="staff-quick-link" onClick={() => onTab('service')}><span><Icon name="popcorn"/></span><span><strong>Bán combo và dịch vụ</strong><small>Bán thêm hoặc bán riêng tại quầy</small></span><Icon name="chevron"/></button>
        <button className="staff-quick-link" onClick={() => onTab('orders')}><span><Icon name="search"/></span><span><strong>Tra cứu đơn</strong><small>Xem vé và trạng thái giao combo</small></span><Icon name="chevron"/></button>
      </section>
    </div>
  </div>
}

export function StaffWorkspace() {
  const desk = useData(staffBase)
  const [tab, setTab] = useState('overview')
  const [date, setDate] = useState(() => dateKey())
  const [selected, setSelected] = useState('')
  const [orderCode, setOrderCode] = useState('')
  const [printCode, setPrintCode] = useState('')
  const schedule = useData(desk.data && `${staffBase}/showtimes?date=${date}`)
  const tabs = [
    ['overview', 'Tổng quan', 'film'], ['schedule', 'Lịch chiếu', 'calendar'], ['scan', 'Kiểm vé', 'ticket'],
    ['orders', 'Đơn & combo', 'search'], ['pos', 'Bán vé tại quầy', 'seat'], ['service', 'Bán combo & dịch vụ', 'popcorn'],
    ['reports', 'Sự cố', 'shield'], ['handoff', 'Ca làm', 'clock'],
  ]
  const onTab = (next) => { setTab(next); if (next === 'schedule') schedule.reload() }
  const changeDate = (next) => { setDate(next); setSelected('') }
  const times = schedule.data || []
  // Bán vé tại quầy xong (print = true): mở đơn và in vé ngay.
  const onOrder = (code, print = false) => { setOrderCode(code); setPrintCode(print ? code : ''); onTab('orders') }
  return <OperationsShell title="Nhân viên" desk={desk} navigation={tabs} activeTab={tab} onNavigate={(id) => {
    if (id === 'orders') setOrderCode('')
    onTab(id)
  }}>
    {renderError(schedule.error)}
    {tab === 'overview' && <StaffHome date={date} onDate={changeDate} times={times} onTab={onTab} onSelect={setSelected}/>}
    {tab === 'schedule' && <Schedule date={date} onDate={changeDate} times={times} onSelect={setSelected} onTab={onTab}/>}
    {tab === 'scan' && <ScanDesk desk={desk.data} date={date} onDate={changeDate}/>}
    {tab === 'orders' && <OrderDesk key={orderCode} initialCode={orderCode} printOnOpen={!!orderCode && printCode === orderCode}
      onPrintStarted={() => setPrintCode('')}/>}
    {tab === 'pos' && <Counter times={times} selected={selected} onSelect={setSelected} onOrder={onOrder}/>}
    {tab === 'service' && <ProductSale onOrder={onOrder}/>}
    {tab === 'reports' && <ReportDesk times={times}/>}
    {tab === 'handoff' && <HandoffDesk onTab={onTab}/>}
  </OperationsShell>
}

export function OperationsShell({ title, desk, children, back, navigation = [], activeTab, onNavigate }) {
  const { notify } = useCinema()
  const logout = async () => {
    try { await send('/api/auth/logout'); location.assign('/login') }
    catch (failure) { notify(failure.message, 'error') }
  }
  const active = navigation.find(([id]) => id === activeTab)
  return <main className="staff-workspace staff-desk">
    <aside className="staff-sidebar">
      <div className="staff-sidebar-brand"><CinemaLogo/><div><strong>BB CINEMA</strong><small>STAFF DESK</small></div></div>
      <div className="staff-sidebar-profile"><span>{desk.data?.employee?.slice(0, 1)?.toUpperCase() || 'N'}</span><div><strong>{desk.data?.employee || 'Nhân viên'}</strong><small>{desk.data?.cinemaName || 'Rạp chiếu phim'}</small></div></div>
      <span className="staff-nav-caption">MENU NHÂN VIÊN</span>
      <nav className="staff-sidebar-nav" aria-label="Nghiệp vụ nhân viên">
        {navigation.map(([id, label, icon]) => <button key={id} className={id === activeTab ? 'active' : ''}
          aria-current={id === activeTab ? 'page' : undefined} onClick={() => onNavigate?.(id)}>
          <Icon name={icon}/><span>{label}</span>{id === activeTab && <i/>}
        </button>)}
      </nav>
      <div className="staff-sidebar-bottom">
        {back && <a className="staff-sidebar-back" href={back}><Icon name="chevron"/>Về quản lý rạp</a>}
        <Button variant="secondary" icon="logout" onClick={logout}>Đăng xuất</Button>
      </div>
    </aside>
    <section className="staff-main">
      <header className="staff-topbar"><div><span className="staff-eyebrow">{title.toUpperCase()} · BB CINEMA</span><h1>{active?.[1] || title}</h1>
        <p>{desk.data && `${desk.data.cinemaName} · ${desk.data.employee}`}</p></div>
        <div className="staff-topbar-actions">{back && <a className="button button-secondary" href={back}>Về quản lý rạp</a>}
          <button className="staff-topbar-date" type="button"><Icon name="calendar"/><span>{dateKey().split('-').reverse().join('/')}</span></button>
        </div>
      </header>
      <div className="staff-content">
        {desk.error ? <Empty icon="lock" title={desk.error}><p>Liên hệ Admin để được gán rạp phụ trách.</p></Empty> : desk.data ? children : <Loading/>}
      </div>
    </section>
  </main>
}
