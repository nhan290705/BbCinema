import { useEffect, useState } from 'react'
import QRCode from 'qrcode'
import { AdmissionQr } from './admission-qr.jsx'
import { api } from '../api.js'
import { go, useCinema } from '../context.jsx'
import { combos } from '../data.js'
import { money, parseTime, readLocal, readSession, vietnamDate, writeLocal, writeSession } from '../lib.js'
import { CinemaLogo, AgeBadge, Button, Empty, Field, Icon, Image, Loading } from './ui.jsx'
import { CustomerProfile, LoginRequired, Pager } from './customer.jsx'
import { DemoNotice, PageHeading } from './layout.jsx'

function isExpired(order) {
  return order.status === 'EXPIRED'
}

function OrderBadge({ order }) {
  const confirmed = order.mode === 'demo' || order.status === 'PAID'
  const expired = isExpired(order)
  const refunded = order.status === 'REFUNDED'
  return <span className={`order-badge ${confirmed ? 'order-demo' : expired || refunded ? 'order-expired' : 'order-pending'}`}>
    {confirmed ? 'Vé mô phỏng' : refunded ? 'Đã hủy · hoàn tiền' : expired ? 'Đã hết hạn' : 'Chờ thanh toán'}
  </span>
}

const when = (iso) => iso ? vietnamDate(iso, { hour: '2-digit', minute: '2-digit' }) : ''
const refundKinds = { CUSTOMER_CANCEL: 'Bạn đã hủy vé', SHOWTIME_CANCELLED: 'Rạp hủy suất chiếu', MANAGER: 'Rạp hoàn tiền' }

/** Self-cancellation terms of a paid order, or what was given back once it was refunded. */
function RefundPanel({ order, busy, onCancel }) {
  const refund = order.refund
  if (!refund) return null
  if (order.status === 'REFUNDED') {
    const done = refund.refunded
    return <section className="refund-panel refund-done" aria-label="Hoàn tiền">
      <h2><Icon name="check" size={20}/>Đã hoàn {done ? money(done.amount) : 'tiền'}{done && ` (${done.percent}%)`}</h2>
      {done && <dl>
        <div><dt>Lý do</dt><dd>{refundKinds[done.kind] || done.kind}{done.kind === 'MANAGER' && done.reason ? ` · ${done.reason}` : ''}</dd></div>
        <div><dt>Thời điểm</dt><dd>{when(done.createdAt)}</dd></div>
        {Number(done.fee) > 0 && <div><dt>Phí hủy</dt><dd>{money(done.fee)}</dd></div>}
        <div><dt>Nhận lại</dt><dd>{done.paymentMethod === 'CASH_AT_COUNTER' ? 'Tiền mặt tại quầy vé' : 'Về phương thức thanh toán ban đầu'}</dd></div>
      </dl>}
      <p>Vé đã hủy và không còn giá trị vào rạp. Điểm đã dùng cho đơn được trả lại; điểm tích từ đơn bị thu hồi.</p>
    </section>
  }
  if (order.status !== 'PAID') return null
  return <section className="refund-panel" aria-label="Hủy vé">
    <h2>Hủy vé & hoàn tiền</h2>
    <ul>
      <li>Trước {when(refund.fullRefundUntil)}: hoàn 100%.</li>
      <li>Đến {when(refund.deadline)}: hoàn 70%.</li>
      <li>Sau đó không hủy online được. Vé đã soát hoặc bắp nước đã nhận cũng không hủy được.</li>
    </ul>
    {refund.allowed
      ? <><p>Nếu hủy bây giờ, bạn nhận lại <strong>{money(refund.amount)}</strong> ({refund.percent}%){Number(refund.fee) > 0 && <>, phí hủy {money(refund.fee)}</>}.</p>
        <Button variant="danger" busy={busy} onClick={onCancel}>Hủy vé và hoàn tiền</Button></>
      : <p className="refund-blocked">{refund.blockedReason}</p>}
  </section>
}

function DemoQr({ order }) {
  const initialOrigin = ['localhost', '127.0.0.1', '[::1]'].includes(location.hostname)
    ? order.demoPaymentOrigin || '' : location.origin
  const [override, setOverride] = useState(null)
  const origin = override ?? initialOrigin
  const [qr, setQr] = useState(null)
  let paymentUrl = ''
  try {
    const url = new URL(origin.trim())
    const privateHost = /^(?:10[.]|192[.]168[.]|172[.](?:1[6-9]|2[0-9]|3[01])[.])/.test(url.hostname)
      && /^[0-9.]+$/.test(url.hostname)
    if (['http:', 'https:'].includes(url.protocol) && (privateHost || url.origin === location.origin ||
        url.origin === order.demoPaymentOrigin) && !url.username && !url.password) {
      paymentUrl = new URL(`/pay/demo/${order.demoPaymentToken}`, url.origin).href
    }
  } catch { /* Wait for a complete address. */ }
  useEffect(() => {
    if (!paymentUrl) return
    let active = true
    QRCode.toString(paymentUrl, { type: 'svg', width: 250, margin: 4, errorCorrectionLevel: 'M' })
      .then((image) => { if (active) setQr({ url: paymentUrl, image: "data:image/svg+xml," + encodeURIComponent(image) }) })
      .catch(() => { if (active) setQr({ url: paymentUrl, image: null }) })
    return () => { active = false }
  }, [paymentUrl])
  return <section className="checkout-panel demo-qr-panel">
    <h2><Icon name="card"/>Thanh toán mô phỏng · Không trừ tiền</h2>
    <strong className="demo-qr-amount">{money(order.total)}</strong>
    <p>Mở camera điện thoại cùng Wi-Fi, quét mã rồi bấm xác nhận. Trang này sẽ tự cập nhật.</p>
    {paymentUrl && qr?.url === paymentUrl && qr.image && <img width="250" height="250" src={qr.image} alt="Mã QR mở trang thanh toán mô phỏng"/>}
    {paymentUrl && <a className="text-link" href={paymentUrl} target="_blank" rel="noreferrer">Mở trang thanh toán mô phỏng</a>}
    <details open={!paymentUrl || undefined}><summary>Đổi địa chỉ máy chủ cho điện thoại</summary>
      <Field label="Địa chỉ máy tính trên mạng Wi-Fi"><input type="url" value={origin}
        placeholder="http://192.168.1.10:8080" onChange={(event) => setOverride(event.target.value)}/></Field>
      {!paymentUrl && <p>Nhập địa chỉ IP nội bộ của máy tính và cổng Spring Boot.</p>}
    </details>
  </section>
}

export function Tickets() {
  const { orders, mode, user } = useCinema()
  const [tab, setTab] = useState('')
  const [page, setPage] = useState(0)
  const [result, setResult] = useState(null)
  const live = mode === 'live'
  useEffect(() => {
    if (!live || user?.role !== 'CUSTOMER') return
    let active = true
    api.orders(page, tab).then((data) => { if (active) setResult({ page, tab, data }) })
      .catch((error) => { if (active) setResult({ page, tab, error: error.message }) })
    return () => { active = false }
  }, [live, user?.id, user?.role, page, tab])
  if (live && user?.role !== 'CUSTOMER') return <LoginRequired path="/tickets"/>
  const current = result?.page === page && result?.tab === tab ? result : null
  const filtered = live ? (current?.data?.items || []) : orders.filter((order) => !tab || (tab === 'PAID' && order.mode === 'demo'))
  return <div className="container page-content"><PageHeading eyebrow="LƯU GIỮ NHỮNG CUỘC HẸN" title="Vé & đơn đặt của tôi.">{live ? 'Xem lại đơn và vé trên mọi thiết bị.' : 'Vé trải nghiệm được lưu trên trình duyệt này.'}</PageHeading>{mode === 'demo' && <DemoNotice/>}<div className="pill-tabs tickets-tabs">{[['', 'Tất cả'], ['PENDING', 'Chờ thanh toán'], ['PAID', 'Đã thanh toán'], ['REFUNDED', 'Đã hoàn tiền'], ['EXPIRED', 'Hết hạn']].map(([key, label]) => <button key={key} className={tab === key ? 'active' : ''} onClick={() => { setTab(key); setPage(0) }}>{label}</button>)}</div><div className="ticket-list">{filtered.map((order) => <article className="ticket-card" key={order.orderCode}><Image src={order.movie.posterUrl} alt=""/><div className="ticket-card-info"><OrderBadge order={order}/><h2>{order.movie.title}</h2><p><Icon name="pin" size={16}/>{order.cinema.cinemaName}</p><p><Icon name="calendar" size={16}/>{vietnamDate(order.showtime.startTime, { year: 'numeric' })} · {order.showtime.startTime.slice(11, 16)}</p><span className="ticket-card-seats">{order.showtime.auditoriumName} <span>·</span> Ghế {order.seats.map((seat) => seat.label).join(', ')}</span></div><div className="ticket-card-action"><span>{order.orderCode}</span><strong>{money(order.total)}</strong><a className="button button-secondary" href={`#/ticket/${order.orderCode}`}>Xem {order.mode === 'demo' || order.status === 'PAID' ? 'vé' : 'đơn'}</a></div></article>)}</div>{live && !current && <Loading/>}{current?.error && <p className="form-alert" role="alert">{current.error}</p>}{current?.data && <Pager page={page} total={current.data.totalPages} onPage={setPage}/>}
    {(!live || current?.data) && !filtered.length && <Empty icon="ticket" title="Chỗ này đang chờ một cuộc hẹn" action={<a href="#/movies" className="button button-primary"><Icon name="ticket"/>Khám phá phim đang chiếu</a>}>Khi bạn hoàn tất đặt vé, thông tin sẽ xuất hiện ở đây.</Empty>}</div>
}

export function TicketDetail({ code }) {
  const { orders, mode, user, setBooking, notify, confirm } = useCinema()
  const [remote, setRemote] = useState(null)
  const [pollError, setPollError] = useState('')
  const [busy, setBusy] = useState(false)
  const [now, setNow] = useState(() => Date.now())
  const live = mode === 'live'
  const order = live ? remote : orders.find((item) => item.orderCode === code)
  const pending = order?.status === 'PENDING'
  useEffect(() => {
    if (!live || user?.role !== 'CUSTOMER') return
    const controller = new AbortController()
    let timer
    const poll = async () => {
      try {
        const update = await api.order(code, controller.signal)
        if (controller.signal.aborted) return
        const receivedAt = Date.now()
        setNow(receivedAt)
        setRemote({ ...update, mode: 'live', receivedAt })
        setPollError('')
        if (update.status !== 'PENDING') {
          setBooking((current) => current?.sessionId === update.sessionId ? null : current)
          return
        }
      } catch (failure) {
        if (controller.signal.aborted) return
        setPollError(failure.message)
        if ([401, 403, 404].includes(failure.status)) return
      }
      timer = setTimeout(poll, 2000)
    }
    poll()
    return () => { controller.abort(); clearTimeout(timer) }
  }, [code, live, user?.id, user?.role, setBooking])
  useEffect(() => {
    if (!pending) return
    const timer = setInterval(() => setNow(Date.now()), 1000)
    return () => clearInterval(timer)
  }, [pending])
  if (live && user?.role !== 'CUSTOMER') return <LoginRequired path={`/ticket/${code}`}/>
  if (live && !order && !pollError) return <Loading/>
  if (!order) return <div className="container page-content"><Empty icon="ticket" title="Chưa tìm thấy vé này"
    action={<a href="#/tickets" className="button button-primary">Về vé của tôi</a>}>{pollError}</Empty></div>
  const remaining = pending && order.expiresAt
    ? Math.max(0, Math.ceil((parseTime(order.expiresAt).getTime() - parseTime(order.serverTime).getTime()
        - (now - order.receivedAt)) / 1000)) : 0
  const cancel = async () => {
    if (!await confirm({ title: 'Hủy đơn đang chờ?', text: 'Ghế và combo được trả lại ngay khi hủy.', label: 'Hủy đơn', danger: true })) return
    setBusy(true)
    try {
      await api.cancel(order.sessionId)
      const update = await api.order(code)
      setRemote({ ...update, mode: 'live', receivedAt: Date.now() })
      setBooking((current) => current?.sessionId === update.sessionId ? null : current)
      notify(update.status === 'PAID' ? 'Đơn đã thanh toán và vé đã được phát.' : 'Đã hủy đơn.')
    } catch (failure) { notify(failure.message, 'error') } finally { setBusy(false) }
  }
  const cancelPaid = async () => {
    const refund = order.refund
    if (!await confirm({ title: 'Hủy vé này?', danger: true, label: 'Hủy vé',
      text: `Bạn nhận lại ${money(refund.amount)} (${refund.percent}%)${Number(refund.fee) > 0 ? `, phí hủy ${money(refund.fee)}` : ''}. Ghế được mở bán lại và không thể khôi phục vé.` })) return
    setBusy(true)
    try {
      const update = await api.cancelOrder(code)
      setRemote({ ...update, mode: 'live', receivedAt: Date.now() })
      notify(`Đã hủy vé. Hoàn ${money(update.refund?.refunded?.amount ?? refund.amount)}.`)
    } catch (failure) { notify(failure.message, 'error') } finally { setBusy(false) }
  }
  const resend = async () => {
    setBusy(true)
    try { await api.resendTicket(code); notify('Đã gửi lại vé đến email người nhận.') }
    catch (failure) { notify(failure.message, 'error') } finally { setBusy(false) }
  }
  const productLines = live ? order.products : combos.filter((product) => order.quantities?.[product.id] > 0)
    .map((product) => ({ ...product, quantity: order.quantities[product.id] }))
  const demo = order.mode === 'demo' || order.status === 'PAID'
  const refunded = order.status === 'REFUNDED'
  return <div className="container page-content ticket-detail-page"><div className={`order-success-icon ${demo ? '' : 'pending'}`}><Icon name={demo ? 'check' : 'clock'} size={34}/></div><div className="order-success-title"><span className="eyebrow">{demo ? 'CUỘC HẸN ĐÃ SẴN SÀNG' : 'ĐƠN ĐẶT ĐƯỢC GHI NHẬN'}</span><h1>{demo ? 'Thanh toán mô phỏng thành công!' : refunded ? 'Vé đã được hủy và hoàn tiền.' : isExpired(order) ? 'Đơn đặt đã hết thời hạn.' : 'Đơn đang chờ thanh toán.'}</h1><p>{demo ? 'Bạn đã hoàn tất hành trình đặt vé trải nghiệm cùng BB Cinema.' : refunded ? 'Ghế của đơn này đã được mở bán lại.' : 'Đơn chưa được thanh toán và chưa có vé vào rạp.'}</p></div>{live && <RefundPanel order={order} busy={busy} onCancel={cancelPaid}/>}{pending && <section className="container">
      <p role="status">Thời gian thanh toán còn {Math.floor(remaining / 60)}:{String(remaining % 60).padStart(2, '0')}</p>
      <Button variant="danger" onClick={cancel} busy={busy}>Hủy đơn đang chờ</Button>
    </section>}
    {pending && remaining > 0 && order.demoPaymentToken && <DemoQr order={order}/>}
    {pollError && pending && <p className="form-alert" role="status">{pollError}</p>}
    <div className="e-ticket"><div className="e-ticket-main"><div className="e-ticket-top"><CinemaLogo ticket/><OrderBadge order={order}/></div><div className="e-ticket-film"><Image src={order.movie.posterUrl} alt=""/><div><AgeBadge age={order.movie.ageRating}/><h2>{order.movie.title}</h2><p>{order.showtime?.format || '2D'} DIGITAL · {order.movie.durationMinutes} PHÚT</p></div></div><dl className="e-ticket-details"><div><dt>RẠP CHIẾU</dt><dd>{order.cinema.cinemaName}</dd></div><div><dt>PHÒNG CHIẾU</dt><dd>{order.showtime.auditoriumName}</dd></div><div><dt>NGÀY CHIẾU</dt><dd>{vietnamDate(order.showtime.startTime, { year: 'numeric' })}</dd></div><div><dt>GIỜ CHIẾU</dt><dd>{order.showtime.startTime.slice(11, 16)}</dd></div><div><dt>GHẾ NGỒI</dt><dd className="e-ticket-seat">{order.seats.map((seat) => seat.label).join(', ')}</dd></div><div><dt>NGƯỜI NHẬN</dt><dd>{order.contact.fullName}</dd></div></dl>{productLines?.length > 0 && <div className="e-ticket-combos"><Icon name="popcorn" size={18}/><span>{productLines.map((product) => `${product.quantity} × ${product.name}`).join(' · ')}</span></div>}<div className="e-ticket-total"><span>Tổng {demo ? 'thanh toán mô phỏng' : 'giá trị đơn'}</span><strong>{money(order.total)}</strong></div></div><div className="e-ticket-stub"><span className="eyebrow">{demo ? 'VÉ ĐIỆN TỬ MẪU' : 'THÔNG TIN ĐƠN ĐẶT'}</span>{demo ? <AdmissionQr code={order.orderCode} demo/> : <><Icon name="clock" size={66}/><span className="order-code">{order.orderCode}</span></>}<p>{demo ? 'Vé trải nghiệm không có giá trị vào rạp.' : refunded ? 'Vé đã hủy, không còn giá trị vào rạp.' : isExpired(order) ? 'Thời gian giữ ghế đã kết thúc.' : `Giữ ghế đến ${order.expiresAt ? vietnamDate(order.expiresAt, { hour: '2-digit', minute: '2-digit' }) : 'hết thời hạn phiên'}.`}</p></div></div><div className="ticket-actions">{live && order.status === 'PAID' && <Button icon="ticket" onClick={resend} busy={busy} variant="secondary">Gửi lại vé qua email</Button>}{live && order.status === 'PAID' && <a className="button button-secondary" href={`/api/customer/orders/${encodeURIComponent(order.orderCode)}/ticket.png`} download><Icon name="download"/>Tải ảnh vé</a>}<Button icon="ticket" variant="secondary" onClick={() => window.print()}>In {demo ? 'vé mẫu' : 'đơn'}</Button><a href="#/movies" className="button button-primary">Khám phá phim khác</a></div><div className="ticket-note"><Icon name="info"/><p>{demo ? 'Vé mô phỏng không có giá trị vào rạp. Không có giao dịch tiền thật.' : 'Ghế được giữ đến hạn của đơn. Xác nhận trên điện thoại để phát vé mô phỏng.'}</p></div><a href="#/tickets" className="text-link">Xem tất cả vé & đơn đặt</a></div>
}

export function Auth({ register = false }) {
  const { setConnection, notify, mode } = useCinema()
  const [form, setForm] = useState({ fullName: '', email: readSession('registeredEmail', ''), phone: '', password: '', confirmPassword: '' })
  const [errors, setErrors] = useState({})
  const [message, setMessage] = useState('')
  const [show, setShow] = useState(false)
  const [busy, setBusy] = useState(false)
  const field = (key) => ({ name: key, value: form[key], onChange: (event) => { setForm({ ...form, [key]: event.target.value }); setErrors({ ...errors, [key]: '' }); setMessage('') }, 'aria-invalid': !!errors[key], required: true })
  const submit = async (event) => {
    event.preventDefault()
    if (busy) return
    const nextErrors = {}
    if (!/^[^\s@]+@[^\s@]+\.[^\s@]+$/.test(form.email.trim())) nextErrors.email = 'Email chưa hợp lệ.'
    if (!form.password.trim()) nextErrors.password = 'Vui lòng nhập mật khẩu.'
    if (new TextEncoder().encode(form.password).length > 72) nextErrors.password = 'Mật khẩu vượt quá 72 byte UTF-8.'
    if (register) {
      if (form.fullName.trim().length < 2) nextErrors.fullName = 'Vui lòng nhập họ và tên.'
      if (!/^0\d{9}$/.test(form.phone)) nextErrors.phone = 'Số điện thoại gồm 10 chữ số, bắt đầu bằng 0.'
      if (form.password.length < 8) nextErrors.password = 'Mật khẩu cần ít nhất 8 ký tự.'
      if (form.password !== form.confirmPassword) nextErrors.confirmPassword = 'Mật khẩu xác nhận chưa khớp.'
    }
    setErrors(nextErrors)
    if (Object.keys(nextErrors).length) { document.querySelector(`[name="${Object.keys(nextErrors)[0]}"]`)?.focus(); return }
    setBusy(true); setMessage('')
    try {
      if (register) {
        await api.register({ ...form, fullName: form.fullName.trim(), email: form.email.trim().toLowerCase(), phone: form.phone.trim() })
        writeSession('registeredEmail', form.email.trim())
        notify('Đăng ký thành công. Bạn có thể đăng nhập ngay.'); go('/login')
      } else {
        const account = await api.login({ email: form.email.trim().toLowerCase(), password: form.password })
        const destination = readSession('returnTo', '/')
        writeSession('returnTo', '/')
        if (['/admin.html', '/manager/operations', '/staff'].includes(account?.redirectUrl)) {
          window.location.assign(account.redirectUrl)
          return
        }
        setForm({ ...form, password: '', confirmPassword: '' })
        // Rời trang đăng nhập TRƯỚC khi nạp lại phiên: nếu không, App thấy "đã đăng nhập mà vẫn ở /login" và đưa về trang chủ,
        // làm mất trang khách đang xem dở (ví dụ phim vừa chọn suất).
        go(typeof destination === 'string' && /^\/(?:movie\/[^/?#]+|showtimes|cinemas|tickets|account|notifications|ticket\/[^/?#]+)?$/.test(destination) ? destination : '/')
        await setConnection('live')
        notify('Chào mừng bạn trở lại BB Cinema!')
      }
    } catch (error) {
      setMessage(error.status === 401 ? 'Email hoặc mật khẩu chưa đúng. Bạn thử lại nhé.' : error.message)
      if (error.fields) setErrors(error.fields)
    } finally { setBusy(false) }
  }
  return <div className="container auth-page"><section className="auth-art"><Image src="/images/dune-hero.jpg" alt="Khung cảnh điện ảnh trên hành tinh cát"/><div className="auth-art-shade"/><span className="auth-art-kicker">YOUR NEXT GREAT STORY STARTS HERE.</span><div><Icon name="sparkles" size={30}/><h2>Phim hay.<br/>Bạn đồng hành tốt.<br/><em>Cảm xúc trọn vẹn.</em></h2><p>Một tài khoản, thật nhiều cuộc hẹn điện ảnh.</p></div><span className="auth-art-footer">BB CINEMA · THE BIG SCREEN EXPERIENCE</span></section><section className="auth-form-panel"><span className="eyebrow">BB CINEMA CLUB</span><h1>{register ? 'Rất vui được biết bạn.' : 'Mừng bạn trở lại.'}</h1><p>{register ? 'Tạo tài khoản để bắt đầu những cuộc hẹn đáng nhớ.' : 'Đăng nhập và tiếp tục câu chuyện điện ảnh của bạn.'}</p><form onSubmit={submit} noValidate>{register && <Field label="Họ và tên" error={errors.fullName}><input autoComplete="name" maxLength={100} placeholder="Tên của bạn" {...field('fullName')}/></Field>}<Field label="Email" error={errors.email}><input autoComplete="email" type="email" maxLength={120} placeholder="ban@example.com" {...field('email')}/></Field>{register && <Field label="Số điện thoại" error={errors.phone}><input autoComplete="tel" type="tel" maxLength={10} placeholder="09xxxxxxxx" {...field('phone')}/></Field>}<Field label="Mật khẩu" error={errors.password} hint={register ? 'Tối thiểu 8 ký tự, tối đa 72 byte UTF-8.' : undefined}><span className="password-input"><input type={show ? 'text' : 'password'} autoComplete={register ? 'new-password' : 'current-password'} placeholder={register ? 'Tạo mật khẩu của bạn' : 'Nhập mật khẩu'} {...field('password')}/><button type="button" aria-label={show ? 'Ẩn mật khẩu' : 'Hiện mật khẩu'} aria-pressed={show} onClick={() => setShow(!show)}><Icon name="eye" size={18}/></button></span></Field>{register && <Field label="Xác nhận mật khẩu" error={errors.confirmPassword}><input type={show ? 'text' : 'password'} autoComplete="new-password" placeholder="Nhập lại mật khẩu" {...field('confirmPassword')}/></Field>}{message && <div className="form-alert" role="alert">{message}</div>}<Button className="button-full" type="submit" busy={busy} icon={register ? 'user' : 'lock'}>{register ? 'Tạo tài khoản' : 'Đăng nhập'}</Button><span className="auth-security"><Icon name="shield" size={14}/>Mật khẩu không được lưu trên trình duyệt</span></form><div className="auth-switch">{register ? 'Bạn đã có tài khoản?' : 'Chưa có tài khoản?'} <a href={register ? '#/login' : '#/register'}>{register ? 'Đăng nhập' : 'Đăng ký miễn phí'}</a></div>{!register && <a className="text-link" href="/login?forgot=1">Quên mật khẩu?</a>}{mode === 'demo' && <div className="auth-demo"><p>Đăng nhập và đăng ký cần kết nối máy chủ.</p><a href="#/movies">Tiếp tục trải nghiệm không cần tài khoản</a></div>}</section></div>
}

export function Account() {
  const { mode, user } = useCinema()
  if (mode !== 'live' || (user && user.role !== 'CUSTOMER')) return <LegacyAccount/>
  return user ? <CustomerProfile key={user.id}/> : <LoginRequired path="/account"/>
}

function LegacyAccount() {
  const { user, mode, logout, notify } = useCinema()
  const [profile, setProfile] = useState(() => readLocal('profile', { fullName: '', email: '', phone: '' }))
  if (mode === 'live' && !user) return <div className="container page-content"><Empty icon="user" title="Đăng nhập vào tài khoản của bạn" action={<a href="#/login" className="button button-primary">Đăng nhập</a>}>Thông tin và những cuộc hẹn điện ảnh của bạn ở cùng một nơi.</Empty></div>
  const save = (event) => { event.preventDefault(); if (writeLocal('profile', profile)) notify('Đã lưu thông tin trải nghiệm trên trình duyệt.'); else notify('Không lưu được thông tin. Vui lòng kiểm tra quyền lưu trữ.', 'error') }
  return <div className="container page-content"><PageHeading eyebrow="GÓC NHỎ CỦA NGƯỜI YÊU PHIM" title={`Xin chào, ${user?.fullName?.split(' ').at(-1) || profile.fullName?.split(' ').at(-1) || 'bạn'}!`}>Thông tin cá nhân và những cuộc hẹn với màn ảnh lớn.</PageHeading>{mode === 'demo' && <DemoNotice/>}<div className="account-layout"><aside className="account-nav"><span className="account-avatar">{(user?.fullName || profile.fullName || 'BB').slice(0, 1)}</span><strong>{user?.fullName || profile.fullName || 'Người yêu điện ảnh'}</strong><span>{user?.email || profile.email || 'Khách trải nghiệm'}</span><a href="#/account" className="active"><Icon name="user" size={18}/>Thông tin cá nhân</a><a href="#/tickets"><Icon name="ticket" size={18}/>Vé & đơn đặt</a>{mode === 'demo' && <a href="#/admin/banners"><Icon name="image" size={18}/>Quản lý banner mẫu</a>}{user?.role === 'ADMIN' && <a href="/admin.html"><Icon name="image" size={18}/>Về trang quản trị</a>}{user && <button onClick={() => logout().catch((error) => notify(error.message, 'error'))}><Icon name="logout" size={18}/>Đăng xuất</button>}</aside><form className="account-form panel" onSubmit={save}><h2>Thông tin cá nhân</h2><p className="muted">{mode === 'demo' ? 'Thông tin này chỉ dùng để điền nhanh khi trải nghiệm đặt vé.' : 'Thông tin được lấy từ tài khoản trên máy chủ.'}</p>{['fullName', 'email', 'phone'].filter((key) => mode === 'demo' || key !== 'phone').map((key) => <Field key={key} label={key === 'fullName' ? 'Họ và tên' : key === 'email' ? 'Email' : 'Số điện thoại'}><input type={key === 'email' ? 'email' : key === 'phone' ? 'tel' : 'text'} value={mode === 'demo' ? profile[key] : user[key] || ''} onChange={(event) => setProfile({ ...profile, [key]: event.target.value })} disabled={mode !== 'demo'} maxLength={key === 'phone' ? 10 : 120}/></Field>)}{mode === 'demo' && <Button type="submit" icon="check">Lưu thông tin trải nghiệm</Button>}</form></div></div>
}
