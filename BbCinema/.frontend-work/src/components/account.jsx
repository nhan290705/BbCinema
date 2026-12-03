import { useEffect, useState } from 'react'
import { api } from '../api.js'
import { go, useCinema } from '../context.jsx'
import { combos } from '../data.js'
import { money, parseTime, readLocal, readSession, vietnamDate, writeLocal, writeSession } from '../lib.js'
import { AgeBadge, Button, Empty, Field, Icon, Image } from './ui.jsx'
import { DemoNotice, PageHeading } from './layout.jsx'

function isExpired(order) { return order.status === 'PENDING' && order.expiresAt && parseTime(order.expiresAt).getTime() <= Date.now() }
function OrderBadge({ order }) { return <span className={`order-badge ${order.mode === 'demo' ? 'order-demo' : isExpired(order) ? 'order-expired' : 'order-pending'}`}>{order.mode === 'demo' ? 'Vé trải nghiệm' : isExpired(order) ? 'Đã hết hạn' : 'Chờ thanh toán'}</span> }

export function Tickets() {
  const { orders, mode } = useCinema()
  const [tab, setTab] = useState('all')
  const filtered = orders.filter((order) => tab === 'all' || (tab === 'upcoming' ? parseTime(order.showtime.startTime).getTime() >= Date.now() : parseTime(order.showtime.startTime).getTime() < Date.now()))
  return <div className="container page-content"><PageHeading eyebrow="LƯU GIỮ NHỮNG CUỘC HẸN" title="Vé & đơn đặt của tôi.">Các vé và đơn được lưu trên trình duyệt này{mode === 'live' ? ' cho tài khoản đang đăng nhập' : ''}.</PageHeading>{mode === 'demo' && <DemoNotice/>}<div className="pill-tabs tickets-tabs">{[['all', 'Tất cả'], ['upcoming', 'Sắp diễn ra'], ['past', 'Đã qua']].map(([key, label]) => <button key={key} className={tab === key ? 'active' : ''} onClick={() => setTab(key)}>{label}</button>)}</div><div className="ticket-list">{filtered.map((order) => <article className="ticket-card" key={order.orderCode}><Image src={order.movie.posterUrl} alt=""/><div className="ticket-card-info"><OrderBadge order={order}/><h2>{order.movie.title}</h2><p><Icon name="pin" size={16}/>{order.cinema.cinemaName}</p><p><Icon name="calendar" size={16}/>{vietnamDate(order.showtime.startTime, { year: 'numeric' })} · {order.showtime.startTime.slice(11, 16)}</p><span className="ticket-card-seats">{order.showtime.auditoriumName} <span>·</span> Ghế {order.seats.map((seat) => seat.label).join(', ')}</span></div><div className="ticket-card-action"><span>{order.orderCode}</span><strong>{money(order.total)}</strong><a className="button button-secondary" href={`#/ticket/${order.orderCode}`}>Xem {order.mode === 'demo' ? 'vé' : 'đơn'}</a></div></article>)}</div>{!filtered.length && <Empty icon="ticket" title="Chỗ này đang chờ một cuộc hẹn" action={<a href="#/movies" className="button button-primary"><Icon name="ticket"/>Khám phá phim đang chiếu</a>}>Khi bạn hoàn tất đặt vé, thông tin sẽ xuất hiện ở đây.</Empty>}</div>
}

export function TicketDetail({ code }) {
  const { orders, rememberOrder, notify } = useCinema()
  const order = orders.find((item) => item.orderCode === code)
  useEffect(() => {
    if (!order || order.mode !== 'live' || !order.sessionId || isExpired(order)) return
    let alive = true
    api.session(order.sessionId).then((session) => {
      if (alive && session.order && (session.order.paymentStatus !== order.paymentStatus || session.order.expiresAt !== order.expiresAt)) rememberOrder({ ...order, ...session.order, total: Number(session.order.finalAmount) })
    }).catch((error) => { if (alive) notify(`Chưa cập nhật được trạng thái đơn: ${error.message}`, 'error') })
    return () => { alive = false }
  }, [order?.sessionId, order?.orderCode])
  if (!order) return <div className="container page-content"><Empty icon="ticket" title="Chưa tìm thấy vé này" action={<a href="#/tickets" className="button button-primary">Về vé của tôi</a>}>Vé có thể được lưu ở trình duyệt hoặc tài khoản khác.</Empty></div>
  const demo = order.mode === 'demo'
  const orderedProducts = order.products?.length ? order.products : combos
  const download = () => {
    const text = ['BB CINEMA', demo ? 'VÉ TRẢI NGHIỆM – KHÔNG CÓ GIÁ TRỊ VÀO RẠP' : 'ĐƠN CHỜ THANH TOÁN – CHƯA PHÁT HÀNH VÉ', `Mã: ${order.orderCode}`, `Phim: ${order.movie.title}`, `Rạp: ${order.cinema.cinemaName}`, `Phòng: ${order.showtime.auditoriumName}`, `Ngày: ${vietnamDate(order.showtime.startTime, { year: 'numeric' })}`, `Giờ: ${order.showtime.startTime.slice(11, 16)}`, `Ghế: ${order.seats.map((seat) => seat.label).join(', ')}`, `Tổng tiền: ${money(order.total)}`, `Người nhận: ${order.contact.fullName}`].join('\n')
    const url = URL.createObjectURL(new Blob([text], { type: 'text/plain;charset=utf-8' }))
    const link = document.createElement('a'); link.href = url; link.download = `BB-Cinema-${order.orderCode}.txt`; link.click(); setTimeout(() => URL.revokeObjectURL(url), 1000)
  }
  return <div className="container page-content ticket-detail-page"><div className={`order-success-icon ${demo ? '' : 'pending'}`}><Icon name={demo ? 'check' : 'clock'} size={34}/></div><div className="order-success-title"><span className="eyebrow">{demo ? 'CUỘC HẸN ĐÃ SẴN SÀNG' : 'ĐƠN ĐẶT ĐƯỢC GHI NHẬN'}</span><h1>{demo ? 'Hẹn bạn trước màn ảnh lớn!' : isExpired(order) ? 'Đơn đặt đã hết thời hạn.' : 'Đơn đang chờ thanh toán.'}</h1><p>{demo ? 'Bạn đã hoàn tất hành trình đặt vé trải nghiệm cùng BB Cinema.' : 'Đơn chưa được thanh toán và chưa có vé vào rạp.'}</p></div><div className="e-ticket"><div className="e-ticket-main"><div className="e-ticket-top"><span className="ticket-wordmark">BB<span>CINEMA</span></span><OrderBadge order={order}/></div><div className="e-ticket-film"><Image src={order.movie.posterUrl} alt=""/><div><AgeBadge age={order.movie.ageRating}/><h2>{order.movie.title}</h2><p>2D DIGITAL · {order.movie.durationMinutes} PHÚT</p></div></div><dl className="e-ticket-details"><div><dt>RẠP CHIẾU</dt><dd>{order.cinema.cinemaName}</dd></div><div><dt>PHÒNG CHIẾU</dt><dd>{order.showtime.auditoriumName}</dd></div><div><dt>NGÀY CHIẾU</dt><dd>{vietnamDate(order.showtime.startTime, { year: 'numeric' })}</dd></div><div><dt>GIỜ CHIẾU</dt><dd>{order.showtime.startTime.slice(11, 16)}</dd></div><div><dt>GHẾ NGỒI</dt><dd className="e-ticket-seat">{order.seats.map((seat) => seat.label).join(', ')}</dd></div><div><dt>NGƯỜI NHẬN</dt><dd>{order.contact.fullName}</dd></div></dl>{Object.entries(order.quantities || {}).some(([, count]) => count > 0) && <div className="e-ticket-combos"><Icon name="popcorn" size={18}/><span>{orderedProducts.filter((product) => order.quantities[product.id] > 0).map((product) => `${order.quantities[product.id]} × ${product.name}`).join(' · ')}</span></div>}<div className="e-ticket-total"><span>Tổng {demo ? 'thanh toán mô phỏng' : 'giá trị đơn'}</span><strong>{money(order.total)}</strong></div></div><div className="e-ticket-stub"><span className="eyebrow">{demo ? 'VÉ ĐIỆN TỬ MẪU' : 'THÔNG TIN ĐƠN ĐẶT'}</span><Icon name={demo ? 'ticket' : 'clock'} size={66}/><span className="order-code">{order.orderCode}</span><span className="barcode-art" aria-hidden="true"/><p>{demo ? 'Vé trải nghiệm không có giá trị vào rạp.' : isExpired(order) ? 'Thời gian giữ ghế đã kết thúc.' : `Giữ ghế đến ${order.expiresAt ? vietnamDate(order.expiresAt, { hour: '2-digit', minute: '2-digit' }) : 'hết thời hạn phiên'}.`}</p></div></div><div className="ticket-actions"><Button icon="download" onClick={download} variant="secondary">Tải thông tin {demo ? 'vé' : 'đơn'}</Button><Button icon="ticket" variant="secondary" onClick={() => window.print()}>In {demo ? 'vé mẫu' : 'đơn'}</Button><a href="#/movies" className="button button-primary">Khám phá phim khác</a></div><div className="ticket-note"><Icon name="info"/><p>{demo ? 'Đây là vé minh họa cho giao diện. Để đặt vé thật, chuyển sang kết nối máy chủ và hoàn tất thanh toán khi tính năng được mở.' : 'Cổng thanh toán chưa được kết nối. Hệ thống không xác nhận thanh toán hoặc phát hành vé từ thao tác tạo đơn.'}</p></div><a href="#/tickets" className="text-link">Xem tất cả vé & đơn đặt</a></div>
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
        await api.login({ email: form.email.trim().toLowerCase(), password: form.password })
        setForm({ ...form, password: '', confirmPassword: '' })
        await setConnection('live')
        const destination = readSession('returnTo', '/')
        writeSession('returnTo', '/')
        go(typeof destination === 'string' && /^\/(?:movie\/[^/?#]+|showtimes|cinemas|tickets|account|admin\/banners)?$/.test(destination) ? destination : '/')
        notify('Chào mừng bạn trở lại BB Cinema!')
      }
    } catch (error) {
      setMessage(error.status === 401 ? 'Email hoặc mật khẩu chưa đúng. Bạn thử lại nhé.' : error.message)
      if (error.fields) setErrors(error.fields)
    } finally { setBusy(false) }
  }
  return <div className="container auth-page"><section className="auth-art"><Image src="/images/dune-hero.jpg" alt="Khung cảnh điện ảnh trên hành tinh cát"/><div className="auth-art-shade"/><span className="auth-art-kicker">YOUR NEXT GREAT STORY STARTS HERE.</span><div><Icon name="sparkles" size={30}/><h2>Phim hay.<br/>Bạn đồng hành tốt.<br/><em>Cảm xúc trọn vẹn.</em></h2><p>Một tài khoản, thật nhiều cuộc hẹn điện ảnh.</p></div><span className="auth-art-footer">BB CINEMA · THE BIG SCREEN EXPERIENCE</span></section><section className="auth-form-panel"><span className="eyebrow">BB CINEMA CLUB</span><h1>{register ? 'Rất vui được biết bạn.' : 'Mừng bạn trở lại.'}</h1><p>{register ? 'Tạo tài khoản để bắt đầu những cuộc hẹn đáng nhớ.' : 'Đăng nhập và tiếp tục câu chuyện điện ảnh của bạn.'}</p><form onSubmit={submit} noValidate>{register && <Field label="Họ và tên" error={errors.fullName}><input autoComplete="name" maxLength={100} placeholder="Tên của bạn" {...field('fullName')}/></Field>}<Field label="Email" error={errors.email}><input autoComplete="email" type="email" maxLength={120} placeholder="ban@example.com" {...field('email')}/></Field>{register && <Field label="Số điện thoại" error={errors.phone}><input autoComplete="tel" type="tel" maxLength={10} placeholder="09xxxxxxxx" {...field('phone')}/></Field>}<Field label="Mật khẩu" error={errors.password} hint={register ? 'Tối thiểu 8 ký tự, tối đa 72 byte UTF-8.' : undefined}><span className="password-input"><input type={show ? 'text' : 'password'} autoComplete={register ? 'new-password' : 'current-password'} placeholder={register ? 'Tạo mật khẩu của bạn' : 'Nhập mật khẩu'} {...field('password')}/><button type="button" aria-label={show ? 'Ẩn mật khẩu' : 'Hiện mật khẩu'} aria-pressed={show} onClick={() => setShow(!show)}><Icon name="eye" size={18}/></button></span></Field>{register && <Field label="Xác nhận mật khẩu" error={errors.confirmPassword}><input type={show ? 'text' : 'password'} autoComplete="new-password" placeholder="Nhập lại mật khẩu" {...field('confirmPassword')}/></Field>}{message && <div className="form-alert" role="alert">{message}</div>}<Button className="button-full" type="submit" busy={busy} icon={register ? 'user' : 'lock'}>{register ? 'Tạo tài khoản' : 'Đăng nhập'}</Button><span className="auth-security"><Icon name="shield" size={14}/>Mật khẩu không được lưu trên trình duyệt</span></form><div className="auth-switch">{register ? 'Bạn đã có tài khoản?' : 'Chưa có tài khoản?'} <a href={register ? '#/login' : '#/register'}>{register ? 'Đăng nhập' : 'Đăng ký miễn phí'}</a></div>{mode === 'demo' && <div className="auth-demo"><p>Đăng nhập và đăng ký cần kết nối máy chủ.</p><a href="#/movies">Tiếp tục trải nghiệm không cần tài khoản</a></div>}</section></div>
}

export function Account() {
  const { user, mode, logout, notify } = useCinema()
  const [profile, setProfile] = useState(() => readLocal('profile', { fullName: '', email: '', phone: '' }))
  if (mode === 'live' && !user) return <div className="container page-content"><Empty icon="user" title="Đăng nhập vào tài khoản của bạn" action={<a href="#/login" className="button button-primary">Đăng nhập</a>}>Thông tin và những cuộc hẹn điện ảnh của bạn ở cùng một nơi.</Empty></div>
  const save = (event) => { event.preventDefault(); if (writeLocal('profile', profile)) notify('Đã lưu thông tin trải nghiệm trên trình duyệt.'); else notify('Không lưu được thông tin. Vui lòng kiểm tra quyền lưu trữ.', 'error') }
  return <div className="container page-content"><PageHeading eyebrow="GÓC NHỎ CỦA NGƯỜI YÊU PHIM" title={`Xin chào, ${user?.fullName?.split(' ').at(-1) || profile.fullName?.split(' ').at(-1) || 'bạn'}!`}>Thông tin cá nhân và những cuộc hẹn với màn ảnh lớn.</PageHeading>{mode === 'demo' && <DemoNotice/>}<div className="account-layout"><aside className="account-nav"><span className="account-avatar">{(user?.fullName || profile.fullName || 'BB').slice(0, 1)}</span><strong>{user?.fullName || profile.fullName || 'Người yêu điện ảnh'}</strong><span>{user?.email || profile.email || 'Khách trải nghiệm'}</span><a href="#/account" className="active"><Icon name="user" size={18}/>Thông tin cá nhân</a><a href="#/tickets"><Icon name="ticket" size={18}/>Vé & đơn đặt</a>{(mode === 'demo' || user?.role === 'ADMIN') && <a href="#/admin/banners"><Icon name="image" size={18}/>Quản lý banner</a>}{user && <button onClick={() => logout().catch((error) => notify(error.message, 'error'))}><Icon name="logout" size={18}/>Đăng xuất</button>}</aside><form className="account-form panel" onSubmit={save}><h2>Thông tin cá nhân</h2><p className="muted">{mode === 'demo' ? 'Thông tin này chỉ dùng để điền nhanh khi trải nghiệm đặt vé.' : 'Thông tin được lấy từ tài khoản trên máy chủ.'}</p>{['fullName', 'email', 'phone'].filter((key) => mode === 'demo' || key !== 'phone').map((key) => <Field key={key} label={key === 'fullName' ? 'Họ và tên' : key === 'email' ? 'Email' : 'Số điện thoại'}><input type={key === 'email' ? 'email' : key === 'phone' ? 'tel' : 'text'} value={mode === 'demo' ? profile[key] : user[key] || ''} onChange={(event) => setProfile({ ...profile, [key]: event.target.value })} disabled={mode !== 'demo'} maxLength={key === 'phone' ? 10 : 120}/></Field>)}{mode === 'demo' && <Button type="submit" icon="check">Lưu thông tin trải nghiệm</Button>}</form></div></div>
}
