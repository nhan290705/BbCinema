import { useEffect, useState } from 'react'
import { api } from '../api.js'
import { go, useCinema } from '../context.jsx'
import { combos } from '../data.js'
import { calculateTotal, clockLabel, money, parseTime, readLocal, remainingSeconds, seatTypeLabel, uuid, validateSeatGroup, vietnamDate } from '../lib.js'
import { AgeBadge, Button, Empty, Field, Icon, Image, Modal, SnackArt } from './ui.jsx'
import { BookingTerms } from './info.jsx'
import { DemoNotice } from './layout.jsx'

const steps = [['seats', 'Chọn ghế', 'seat'], ['combos', 'Bắp & nước', 'popcorn'], ['payment', 'Thanh toán', 'card']]

export function BookingPage({ step }) {
  const { booking, refreshBooking, notify } = useCinema()
  const [now, setNow] = useState(Date.now())
  useEffect(() => {
    const timer = setInterval(() => setNow(Date.now()), 1000)
    return () => clearInterval(timer)
  }, [])
  useEffect(() => {
    if (booking?.mode !== 'live') return
    let refreshing = false
    const timer = setInterval(async () => {
      if (refreshing || document.hidden) return
      refreshing = true
      try { await refreshBooking() } catch (error) { notify(error.message, 'error') } finally { refreshing = false }
    }, 15000)
    return () => clearInterval(timer)
  }, [booking?.sessionId, booking?.mode, refreshBooking, notify])
  const selected = booking?.seatMap?.seats.filter((seat) => booking.selectedSeatIds.includes(seat.seatId)) || []
  const remaining = remainingSeconds(booking, now)
  if (!booking) return <div className="container page-content"><Empty icon="ticket" title="Một bộ phim hay đang chờ bạn" action={<a href="#/movies" className="button button-primary">Chọn phim để đặt vé</a>}>Chọn bộ phim, suất chiếu và ghế ngồi để bắt đầu.</Empty></div>
  if (!remaining || ['EXPIRED', 'CANCELLED'].includes(booking.status)) return <div className="container page-content"><Empty icon="clock" title="Phiên đặt vé đã hết hạn" action={<a href={`#/movie/${booking.movie.id}`} className="button button-primary">Chọn lại suất chiếu</a>}>Thời gian giữ ghế đã kết thúc. Các ghế được trả lại để mọi người có thể đặt vé.</Empty></div>
  if (step !== 'seats' && !selected.length) return <div className="container page-content"><Empty icon="seat" title="Bạn chưa chọn ghế" action={<a href="#/booking/seats" className="button button-primary">Chọn ghế ngồi</a>}>Xác nhận các ghế trước khi tiếp tục đặt vé.</Empty></div>
  return <div className="booking-page"><div className="booking-progress"><div className="container progress-inner"><a className="booking-back" href={`#/movie/${booking.movie.id}`}><Icon name="film" size={18}/><span>Thông tin phim</span></a><ol>{steps.map(([key, title, icon], index) => { const current = steps.findIndex(([item]) => item === step); return <li key={key} className={index === current ? 'active' : index < current ? 'done' : ''}><span><Icon name={index < current ? 'check' : icon} size={17}/></span>{index < current && !booking.order ? <a href={`#/booking/${key}`}>{title}</a> : <strong>{title}</strong>}</li> })}</ol><div className={`hold-timer ${remaining < 60 ? 'urgent' : ''}`}><Icon name="clock" size={17}/><span>{booking.holdExpiresAt ? 'Giữ ghế' : 'Phiên đặt'}</span><strong>{clockLabel(remaining)}</strong></div></div></div><div className="container booking-content">{booking.mode === 'demo' && <DemoNotice/>}{step === 'seats' ? <Seats key={booking.sessionId}/> : step === 'combos' ? <ComboStep/> : <PaymentStep/>}</div></div>
}

function BookingSummary({ seats, children, showCombos = true, products }) {
  const { booking } = useCinema()
  const selected = seats || booking.seatMap.seats.filter((seat) => booking.selectedSeatIds.includes(seat.seatId))
  // Bước chọn ghế: tính tạm từ giá từng ghế trên sơ đồ (chưa có báo giá máy chủ). Bước bắp nước khi chưa báo giá lại:
  // cộng tạm theo thực đơn để tóm tắt không hiện 0 ₫; số tiền cuối cùng luôn là báo giá của máy chủ ở bước thanh toán.
  const estimate = (items = []) => { const sum = calculateTotal(selected, booking.quantities, items); return { ...sum, products: items.filter((item) => booking.quantities?.[item.id] > 0).map((item) => ({ ...item, quantity: booking.quantities[item.id] })) } }
  const totals = booking.mode === 'demo' ? calculateTotal(selected, booking.quantities, combos, booking.promo)
    : seats ? estimate([]) : booking.quote || (products ? estimate(products) : { comboSubtotal: 0, discount: 0, products: [] })
  const liveTicketTotal = Number(booking.order?.ticketSubtotal ?? booking.ticketSubtotal ?? totals.ticketSubtotal ?? 0)
  return <aside className="booking-summary"><span className="eyebrow">CUỘC HẸN CỦA BẠN</span><div className="summary-movie"><Image src={booking.movie.posterUrl} alt=""/><div><AgeBadge age={booking.movie.ageRating}/><h3>{booking.movie.title}</h3><span>{booking.showtime.format || '2D'} · Phụ đề / Lồng tiếng</span></div></div><dl className="summary-details"><dt>Rạp chiếu</dt><dd>{booking.cinema.cinemaName}<small>{booking.showtime.auditoriumName}</small></dd><dt>Suất chiếu</dt><dd>{booking.showtime.startTime.slice(11, 16)} <span>·</span> {vietnamDate(booking.showtime.startTime, { year: 'numeric' })}</dd><dt>Ghế ngồi</dt><dd className="selected-seat-labels">{selected.length ? selected.map((seat) => <span key={seat.seatId}>{seat.label}</span>) : <span className="no-seat">Chưa chọn ghế</span>}</dd>{showCombos && Object.entries(booking.quantities || {}).some(([, count]) => count > 0) && <><dt>Bắp & nước</dt><dd>{(booking.mode === 'live' ? (totals.products || []) : combos.filter((product) => booking.quantities[product.id] > 0)
  .map((product) => ({ ...product, quantity: booking.quantities[product.id] }))).map((product) => <small key={product.id}>{product.quantity} × {product.name}</small>)}</dd></>}</dl><div className="summary-prices"><div><span>Tiền vé{selected.length ? ` (${selected.length} ghế)` : ''}</span><strong>{money(seats || booking.mode === 'demo' ? totals.ticketSubtotal : liveTicketTotal)}</strong></div>{showCombos && totals.comboSubtotal > 0 && <div><span>Bắp & nước</span><strong>{money(totals.comboSubtotal)}</strong></div>}{totals.discount > 0 && <div className="discount-line"><span>Ưu đãi</span><strong>−{money(totals.discount)}</strong></div>}{booking.mode === 'live' && Number(totals.pointsDiscount) > 0 && <div className="discount-line"><span>Điểm thành viên ({totals.pointsUsed} điểm)</span><strong>−{money(totals.pointsDiscount)}</strong></div>}</div><div className="summary-total"><span>Tổng cộng<small>Đã bao gồm thuế GTGT</small></span><strong>{money(booking.mode === 'demo' || seats ? totals.total : Number(booking.order?.finalAmount ?? (booking.quote ? totals.total : liveTicketTotal + Number(totals.comboSubtotal || 0))))}</strong></div>{children}<p className="summary-help"><Icon name="shield" size={15}/>Thông tin đặt vé được bảo vệ</p></aside>
}

function Seats() {
  const { booking, holdSeats, notify, cancelBooking, refreshBooking } = useCinema()
  const [ids, setIds] = useState(booking.selectedSeatIds || [])
  const [busy, setBusy] = useState(false)
  const seats = booking.seatMap.seats
  const selected = seats.filter((seat) => ids.includes(seat.seatId))
  const totalCols = Math.max(booking.seatMap.totalCols, ...seats.map((seat) => seat.gridX + (seat.widthUnits || 1)))
  const totalRows = Math.max(booking.seatMap.totalRows, ...seats.map((seat) => seat.gridY + 1))
  const rows = [...new Map(seats.map((seat) => [seat.gridY, seat.rowLabel])).entries()]
  const blocked = ['BOOKED', 'HELD', 'UNAVAILABLE', 'AISLE']
  const toggle = (seat) => {
    if (busy || booking.order || blocked.includes(seat.availability)) return
    if (ids.includes(seat.seatId)) setIds(ids.filter((id) => id !== seat.seatId))
    else if (ids.length >= 8) notify('Bạn có thể chọn tối đa 8 ghế cho mỗi lần đặt.', 'error')
    else setIds([...ids, seat.seatId])
  }
  const next = async () => {
    const error = validateSeatGroup(selected)
    if (error) { notify(error, 'error'); return }
    setBusy(true)
    try { await holdSeats(ids); go('/booking/combos') } catch (failure) { notify(failure.message, 'error'); if ([409, 410].includes(failure.status)) { try { const latest = await refreshBooking(); setIds(latest.selectedSeatIds || []) } catch { /* Lỗi gốc được hiển thị phía trên. */ } } } finally { setBusy(false) }
  }
  const screen = <div className="cinema-screen"><span>MÀN HÌNH</span><div/></div>
  return <div className="booking-layout"><section className="booking-main"><div className="booking-step-heading"><div><span className="eyebrow">CHỌN GÓC NHÌN YÊU THÍCH</span><h1>Ghế đẹp, phim hay.</h1><p>Bạn có thể chọn một ghế. Nếu chọn nhiều hàng, mỗi hàng cần ít nhất 2 ghế liền nhau.</p></div><span className="room-chip"><Icon name="seat" size={16}/>{booking.showtime.auditoriumName}</span></div><div className="seat-map-wrap">{booking.seatMap.settings?.screenPosition !== 'BOTTOM' && screen}<div className="seat-map-scroll"><div className="seat-grid" style={{ '--cols': totalCols, '--rows': totalRows }}>{rows.map(([row, label]) => <span key={row} className="seat-row-label" style={{ gridColumn: 1, gridRow: row + 1 }}>{label}</span>)}{seats.map((seat) => seat.availability === 'AISLE' ? null : <button key={seat.seatId} className={`seat ${seat.seatTypeName?.toUpperCase().includes('VIP') ? 'seat-vip' : ''} ${(seat.seatSpan || 1) > 1 ? 'seat-couple' : ''} ${ids.includes(seat.seatId) ? 'seat-selected' : ''} ${blocked.includes(seat.availability) ? 'seat-unavailable' : ''}`} style={{ gridColumn: `${seat.gridX + 2} / span ${seat.widthUnits || 1}`, gridRow: seat.gridY + 1 }} onClick={() => toggle(seat)} disabled={blocked.includes(seat.availability) || !seat.selectable || busy || !!booking.order} aria-label={`Ghế ${seat.label}, ${seatTypeLabel(seat.seatTypeName)}, ${money(seat.price)}, ${ids.includes(seat.seatId) ? 'đã chọn' : blocked.includes(seat.availability) ? 'không còn trống' : 'còn trống'}`} aria-pressed={ids.includes(seat.seatId)} title={`${seat.label} · ${money(seat.price)}`}><span>{seat.label}</span></button>)}</div></div>{booking.seatMap.settings?.screenPosition === 'BOTTOM' && screen}<div className="seat-legend"><span><i className="legend-standard"/>Ghế thường</span><span><i className="legend-vip"/>Ghế VIP</span><span><i className="legend-couple"/>Ghế đôi</span><span><i className="legend-selected"/>Đang chọn</span><span><i className="legend-unavailable"/>Đã đặt / đang giữ</span></div></div><div className="seat-tip"><Icon name="info" size={20}/><p>Ghế được giữ khi bạn bấm <strong>Xác nhận ghế</strong>. Thời gian giữ tối đa 5 phút và không gia hạn khi thay đổi ghế.</p></div><button className="text-button muted" onClick={() => cancelBooking().catch((error) => notify(error.message, 'error'))}>Hủy lượt đặt vé</button></section><BookingSummary seats={selected} showCombos={false}>{booking.order ? <a href="#/booking/payment" className="button button-primary button-full">Xem đơn chờ thanh toán</a> : <Button className="button-full" icon="check" busy={busy} onClick={next}>Xác nhận ghế</Button>}</BookingSummary></div>
}

function ComboStep() {
  const { booking, setBooking, notify } = useCinema()
  const live = booking.mode === 'live'
  const cinemaId = booking.cinema.id
  const [menu, setMenu] = useState(live ? null : combos)
  const [error, setError] = useState('')
  const [busy, setBusy] = useState(false)
  useEffect(() => {
    if (!live) return
    let active = true
    api.menu(cinemaId).then((items) => { if (active) setMenu(items) })
      .catch((failure) => { if (active) { setError(failure.message); setMenu([]) } })
    return () => { active = false }
  }, [live, cinemaId])
  const change = (product, delta) => setBooking((current) => ({
    ...current, quote: null,
    quantities: { ...current.quantities, [product.id]: Math.max(0, Math.min(product.stock ?? 10,
      (current.quantities[product.id] || 0) + delta, 10)) },
  }))
  const next = async () => {
    if (!live || booking.order) { go('/booking/payment'); return }
    setBusy(true)
    try {
      const quote = await api.quote(booking.sessionId, { quantities: booking.quantities, promo: booking.promo })
      setBooking((current) => current?.sessionId === booking.sessionId ? { ...current, quote, points: 0 } : current)
      go('/booking/payment')
    } catch (failure) { notify(failure.message, 'error') } finally { setBusy(false) }
  }
  return <div className="booking-layout">
    <section className="booking-main">
      <div className="booking-step-heading"><div><h1>Bắp & nước</h1>
        <p>Chọn món cho suất chiếu tại {booking.cinema.cinemaName}. Bạn có thể bỏ qua bước này.</p></div><Icon name="popcorn" size={40}/></div>
      {error && <p className="form-alert" role="alert">{error}</p>}
      {menu === null && <p role="status">Đang tải thực đơn…</p>}
      {menu?.length === 0 && <Empty icon="popcorn" title="Chưa có bắp nước bán trực tuyến tại rạp này"/>}
      <div className="combo-list">{menu?.map((product) => {
        const quantity = booking.quantities[product.id] || 0
        const limit = Math.min(10, product.stock ?? 10)
        return <article className="combo-card" key={product.id}>
          {product.imageUrl
            ? <div className="combo-art combo-photo"><Image src={product.imageUrl} alt={product.name}/></div>
            : <div className={`combo-art combo-art-${product.kind || 'couple'}`}><SnackArt kind={product.kind || 'couple'}/></div>}
          <div className="combo-info"><h2>{product.name}</h2><p>{live ? `Còn ${product.stock} phần` : product.description}</p>
            <div className="combo-price"><strong>{money(product.price)}</strong></div>
            <div className="quantity-control">
              <button aria-label={`Bớt ${product.name}`} disabled={!quantity || busy || !!booking.order} onClick={() => change(product, -1)}><Icon name="minus" size={16}/></button>
              <output aria-label={`Số lượng ${product.name}`}>{quantity}</output>
              <button aria-label={`Thêm ${product.name}`} disabled={quantity >= limit || busy || !!booking.order} onClick={() => change(product, 1)}><Icon name="plus" size={16}/></button>
            </div>
          </div>
        </article>
      })}</div>
      <a href="#/booking/seats" className="text-link back-link">Quay lại chọn ghế</a>
    </section>
    <BookingSummary products={menu || undefined}><Button className="button-full" icon="card" busy={busy} onClick={next}>Tiếp tục thanh toán</Button></BookingSummary>
  </div>
}

function PointsPanel() {
  const { booking, setBooking, notify } = useCinema()
  const [summary, setSummary] = useState(null)
  const [input, setInput] = useState(booking.points ? String(booking.points) : '')
  const [busy, setBusy] = useState(false)
  useEffect(() => {
    let alive = true
    api.loyalty().then((value) => { if (alive) setSummary(value) }).catch(() => { if (alive) setSummary(false) })
    return () => { alive = false }
  }, [])
  if (!summary) return null
  const used = booking.points || 0
  const base = Number(booking.quote?.total ?? 0) + Number(booking.quote?.pointsDiscount ?? 0)
  const max = Math.min(summary.points, Math.floor(base * summary.maxRedeemPercent / 100 / summary.pointValueVnd))
  const apply = async (points) => {
    setBusy(true)
    try {
      const quote = await api.quote(booking.sessionId, { quantities: booking.quantities, promo: booking.promo, points })
      setBooking((current) => current?.sessionId === booking.sessionId ? { ...current, quote, points } : current)
      if (!points) setInput('')
      notify(points ? `Đã dùng ${points} điểm, giảm ${money(quote.pointsDiscount)}.` : 'Đã bỏ dùng điểm.')
    } catch (failure) { notify(failure.message, 'error') } finally { setBusy(false) }
  }
  const submit = () => {
    const points = Number(input)
    if (!Number.isInteger(points) || points < summary.minRedeemPoints) { notify(`Nhập số điểm nguyên, tối thiểu ${summary.minRedeemPoints}.`, 'error'); return }
    apply(points)
  }
  return <section className="checkout-panel points-panel"><h2><Icon name="sparkles"/>Dùng điểm thành viên</h2>
    <p className="muted">Bạn có <strong>{summary.points.toLocaleString('vi-VN')}</strong> điểm · 1 điểm = {money(summary.pointValueVnd)} · dùng tối thiểu {summary.minRedeemPoints} điểm, tối đa {summary.maxRedeemPercent}% giá trị đơn.</p>
    {max < summary.minRedeemPoints && !used ? <p className="muted">{summary.points < summary.minRedeemPoints ? 'Chưa đủ điểm để đổi cho đơn này.' : 'Đơn này chưa đủ giá trị để dùng điểm.'}</p>
      : <div className="promo-form"><input type="number" inputMode="numeric" min={summary.minRedeemPoints} max={max} step={1} value={input}
          onChange={(event) => setInput(event.target.value)} placeholder={`Tối đa ${max} điểm`} aria-label="Số điểm muốn dùng" disabled={busy}/>
        <Button type="button" variant="secondary" busy={busy} onClick={() => { setInput(String(max)); apply(max) }} disabled={busy || max < summary.minRedeemPoints}>Dùng tối đa</Button>
        <Button type="button" busy={busy} onClick={submit} disabled={busy || !input}>Áp dụng</Button>
        {used > 0 && <Button type="button" variant="secondary" onClick={() => apply(0)} disabled={busy}>Bỏ dùng điểm</Button>}</div>}
  </section>
}

function PaymentStep() {
  const { booking, setBooking, user, rememberOrder, notify, applySession } = useCinema()
  const profile = readLocal('profile', {})
  const [contact, setContact] = useState({ fullName: user?.fullName || profile.fullName || '', email: user?.email || profile.email || '', phone: profile.phone || '' })
  const [promoBusy, setPromoBusy] = useState(false)
  useEffect(() => {
    if (booking.mode !== 'live') return
    let alive = true
    api.profile().then((profile) => {
      if (alive) setContact((current) => ({
        fullName: current.fullName || profile.fullName, email: current.email || profile.email, phone: current.phone || profile.phone,
      }))
    }).catch(() => {})
    return () => { alive = false }
  }, [booking.mode])
  const [method, setMethod] = useState('vietqr')
  const [agree, setAgree] = useState(false)
  const [termsOpen, setTermsOpen] = useState(false)
  const [promoInput, setPromoInput] = useState(booking.promo || '')
  const [errors, setErrors] = useState({})
  const [busy, setBusy] = useState(false)
  const selected = booking.seatMap.seats.filter((seat) => booking.selectedSeatIds.includes(seat.seatId))
  const totals = calculateTotal(selected, booking.quantities, combos, booking.promo)
  const field = (key) => ({ value: contact[key], onChange: (event) => { setContact({ ...contact, [key]: event.target.value }); setErrors({ ...errors, [key]: '' }) }, 'aria-invalid': !!errors[key], required: true })
  const applyPromo = async (remove = false) => {
    const code = remove ? '' : promoInput.trim().toUpperCase()
    if (booking.mode === 'live') {
      setPromoBusy(true)
      try {
        const quote = await api.quote(booking.sessionId, { quantities: booking.quantities, promo: code, points: booking.points || 0 })
        setBooking((current) => current?.sessionId === booking.sessionId ? { ...current, promo: code, quote } : current)
        if (remove) setPromoInput('')
        notify(remove ? 'Đã gỡ mã ưu đãi.' : 'Đã cập nhật giá đơn hàng.')
      } catch (failure) { notify(failure.message, 'error') } finally { setPromoBusy(false) }
      return
    }
    if (remove) { setBooking({ ...booking, promo: '' }); setPromoInput(''); return }
    if (code !== 'BBCINEMA10') { notify('Mã ưu đãi chưa đúng. Thử BBCINEMA10 nhé.', 'error'); return }
    if (totals.subtotal < 100000) { notify('Mã áp dụng cho đơn từ 100.000đ.', 'error'); return }
    setBooking({ ...booking, promo: code }); notify('Đã áp dụng ưu đãi giảm 10%, tối đa 30.000đ.')
  }
  const pay = async (event) => {
    event.preventDefault()
    if (busy || promoBusy) return
    if (booking.mode === 'live' && booking.order) { go(`/ticket/${booking.order.orderCode}`); return }
    const nextErrors = {}
    if (contact.fullName.trim().length < 2 || contact.fullName.trim().length > 100) nextErrors.fullName = 'Họ tên cần từ 2 đến 100 ký tự.'
    if (!/^[^\s@]+@[^\s@]+\.[^\s@]+$/.test(contact.email.trim())) nextErrors.email = 'Vui lòng nhập email hợp lệ.'
    if (!/^0\d{9}$/.test(contact.phone.trim())) nextErrors.phone = 'Số điện thoại gồm 10 chữ số, bắt đầu bằng 0.'
    if (!agree) nextErrors.agree = 'Vui lòng đọc và đồng ý điều khoản đặt vé.'
    setErrors(nextErrors)
    if (Object.keys(nextErrors).length) { document.getElementById(`checkout-${Object.keys(nextErrors)[0]}`)?.focus(); return }
    if (remainingSeconds(booking) <= 0) { notify('Phiên đã hết hạn. Vui lòng chọn lại suất chiếu.', 'error'); return }
    setBusy(true)
    try {
      let order
      if (booking.mode === 'live') {
        const session = await api.checkout(booking.sessionId, {
          recipient: { fullName: contact.fullName.trim(), email: contact.email.trim(), phone: contact.phone.trim() },
          cart: { quantities: booking.quantities, promo: booking.promo, points: booking.points || 0 },
        })
        applySession(session)
        if (!session.order) throw new Error('Máy chủ chưa tạo được đơn. Vui lòng thử lại.')
        order = { ...session.order, id: session.order.orderId, status: session.order.paymentStatus, mode: 'live', movie: booking.movie, cinema: booking.cinema, showtime: booking.showtime, seats: selected, quantities: {}, total: Number(session.order.finalAmount), ticketSubtotal: Number(session.order.ticketSubtotal), comboSubtotal: 0, discount: 0, contact, createdAt: new Date().toISOString(), sessionId: session.sessionId }
      } else {
        order = { id: uuid(), orderCode: `BB${new Date().toISOString().slice(2, 10).replaceAll('-', '')}${uuid().replaceAll('-', '').slice(0, 5).toUpperCase()}`, mode: 'demo', status: 'DEMO_CONFIRMED', movie: booking.movie, cinema: booking.cinema, showtime: booking.showtime, seats: selected, quantities: booking.quantities, ...totals, contact: { fullName: contact.fullName.trim(), email: contact.email.trim(), phone: contact.phone.trim() }, method, createdAt: new Date().toISOString() }
      }
      if (booking.mode === 'demo') rememberOrder(order)
      if (booking.mode === 'demo' || order.status === 'PAID') setBooking(null)
      go(`/ticket/${order.orderCode}`)
    } catch (error) { notify(error.message, 'error') } finally { setBusy(false) }
  }
  return <><form onSubmit={pay} noValidate className="booking-layout"><section className="booking-main"><div className="booking-step-heading"><div><span className="eyebrow">CHỈ CÒN MỘT BƯỚC NỮA</span><h1>{booking.mode === 'demo' ? 'Sẵn sàng vào rạp.' : 'Xác nhận đơn đặt vé.'}</h1><p>Kiểm tra thông tin để cuộc hẹn diễn ra thật suôn sẻ.</p></div></div><section className="checkout-panel"><h2><Icon name="user"/>Thông tin người nhận vé</h2><div className="contact-fields"><Field label="Họ và tên" error={errors.fullName}><input id="checkout-fullName" autoComplete="name" maxLength={100} placeholder="Nguyễn Minh Anh" {...field('fullName')}/></Field><Field label="Email" error={errors.email}><input id="checkout-email" autoComplete="email" type="email" maxLength={120} placeholder="ban@example.com" {...field('email')}/></Field><Field label="Số điện thoại" error={errors.phone}><input id="checkout-phone" autoComplete="tel" type="tel" maxLength={10} placeholder="09xxxxxxxx" {...field('phone')}/></Field></div></section>{!booking.order && <section className="checkout-panel"><h2><Icon name="gift"/>Một chút ưu đãi</h2><div className="promo-form"><input value={promoInput} onChange={(event) => setPromoInput(event.target.value)} placeholder="Nhập mã ưu đãi" aria-label="Mã ưu đãi" maxLength={30}/><Button variant="secondary" onClick={() => applyPromo()} busy={promoBusy}>Áp dụng</Button></div>{booking.promo ? <p className="promo-success"><Icon name="check" size={15}/>{booking.promo} đã áp dụng <button type="button" onClick={() => applyPromo(true)} disabled={promoBusy}>Gỡ mã</button></p> : <p className="field-hint">Thử BBCINEMA10 · Giảm 10%, tối đa 30.000đ cho đơn từ 100.000đ.</p>}</section>}{booking.mode === 'live' && !booking.order && user?.role === 'CUSTOMER' && <PointsPanel/>}<section className="checkout-panel"><h2><Icon name="card"/>{booking.mode === 'demo' ? 'Phương thức thanh toán trải nghiệm' : 'Trạng thái thanh toán'}</h2>{booking.mode === 'demo' ? <><div className="payment-methods">{[['vietqr', 'VietQR', 'Quét mã qua ứng dụng ngân hàng', 'card'], ['wallet', 'Ví điện tử', 'Nhanh chóng và tiện lợi', 'shield']].map(([id, title, hint, icon]) => <label key={id} className={`payment-method ${method === id ? 'selected' : ''}`}><input type="radio" name="payment-method" checked={method === id} onChange={() => setMethod(id)}/><span className={`payment-logo payment-${id}`}><Icon name={icon} size={26}/></span><span><strong>{title}</strong><small>{hint}</small></span></label>)}</div><div className="notice notice-compact"><Icon name="info" size={18}/><span>Thanh toán mô phỏng. Bấm xác nhận để nhận vé trải nghiệm, không phát sinh tiền thanh toán.</span></div></> : <div className="notice"><Icon name="clock"/><span>Tạo mã QR để quét bằng điện thoại cùng Wi-Fi. Đây là thanh toán mô phỏng, không trừ tiền.</span></div>}</section><div className="checkout-terms"><div className="checkout-terms-row"><input id="checkout-agree" type="checkbox" checked={agree} onChange={(event) => { setAgree(event.target.checked); setErrors({ ...errors, agree: '' }) }}/><span><label htmlFor="checkout-agree">Tôi đã kiểm tra thông tin và đồng ý với điều khoản đặt vé.</label>{' '}<button type="button" className="checkout-terms-link" aria-haspopup="dialog" onClick={() => setTermsOpen(true)}>Đọc điều khoản</button></span></div>{errors.agree && <small className="field-error" role="alert">{errors.agree}</small>}<p><Icon name="info" size={15}/>Vui lòng kiểm tra độ tuổi, rạp, ngày chiếu và ghế trước khi xác nhận.</p></div><a href="#/booking/combos" className="text-link back-link">Quay lại bắp & nước</a></section><BookingSummary><Button type="submit" icon={booking.mode === 'demo' ? 'shield' : 'ticket'} busy={busy} className="button-full">{booking.mode === 'demo' ? 'Xác nhận thanh toán mô phỏng' : booking.order ? 'Xem lại đơn chờ thanh toán' : 'Tạo mã QR thanh toán'}</Button><p className="payment-smallprint">{booking.mode === 'demo' ? 'Vé trải nghiệm không có giá trị vào rạp.' : 'Số tiền chính thức được tính và xác nhận bởi máy chủ.'}</p></BookingSummary></form>
    {termsOpen && <Modal title="Điều khoản đặt vé" onClose={() => setTermsOpen(false)}>
      <div className="prose checkout-terms-content"><BookingTerms/></div>
    </Modal>}
  </>
}
