import { useEffect, useState } from 'react'
import { api } from '../api.js'
import { go, useCinema } from '../context.jsx'
import { vietnamDate } from '../lib.js'
import { Button, Empty, Field, Loading } from './ui.jsx'
import { PageHeading } from './layout.jsx'

export function LoginRequired({ path }) {
  const { user, requireLogin } = useCinema()
  return <div className="container page-content"><Empty icon="lock" title="Khu vực khách hàng"
    action={<Button onClick={() => requireLogin(path)}>{user ? 'Đăng nhập tài khoản khách hàng' : 'Đăng nhập'}</Button>}/>
  </div>
}

export function Pager({ page, total, onPage }) {
  if (total < 2) return null
  return <nav className="pill-tabs" aria-label="Phân trang">
    <button type="button" disabled={page <= 0} onClick={() => onPage(page - 1)}>Trang trước</button>
    <span>Trang {page + 1} / {total}</span>
    <button type="button" disabled={page + 1 >= total} onClick={() => onPage(page + 1)}>Trang sau</button>
  </nav>
}

export function CustomerProfile() {
  const { setUser, setBooking, notify, logout } = useCinema()
  const [profile, setProfile] = useState(null)
  const [password, setPassword] = useState({ current: '', next: '', confirm: '' })
  const [busy, setBusy] = useState('')
  const [error, setError] = useState('')
  useEffect(() => {
    let active = true
    api.profile().then((value) => { if (active) setProfile(value) })
      .catch((failure) => { if (active) setError(failure.message) })
    return () => { active = false }
  }, [])
  const save = async (event) => {
    event.preventDefault()
    setBusy('profile')
    setError('')
    try {
      const next = await api.saveProfile({ fullName: profile.fullName.trim(), phone: profile.phone.trim() })
      setProfile(next)
      setUser((current) => ({ ...current, fullName: next.fullName, phone: next.phone }))
      notify('Đã cập nhật hồ sơ.')
    } catch (failure) { setError(failure.message) } finally { setBusy('') }
  }
  const changePassword = async (event) => {
    event.preventDefault()
    setError('')
    if (password.next !== password.confirm) { setError('Mật khẩu xác nhận chưa khớp.'); return }
    setBusy('password')
    try {
      await api.changePassword({ current: password.current, next: password.next })
      setUser(null)
      setBooking(null)
      notify('Đã đổi mật khẩu. Vui lòng đăng nhập lại.')
      window.location.replace('/login')
    } catch (failure) { setError(failure.message) } finally { setBusy('') }
  }
  const passwordField = (key, label) => <Field label={label}><input type="password" required maxLength={72}
    minLength={key === 'current' ? 1 : 8} autoComplete={key === 'current' ? 'current-password' : 'new-password'}
    value={password[key]} onChange={(event) => setPassword({ ...password, [key]: event.target.value })}/></Field>
  return <div className="container page-content">
    <PageHeading eyebrow="BB CINEMA" title="Hồ sơ khách hàng"/>
    {error && <p className="form-alert" role="alert">{error}</p>}
    <div className="account-layout">
      <nav className="account-nav" aria-label="Tài khoản">
        <a className="active" href="#/account">Thông tin cá nhân</a><a href="#/tickets">Vé & đơn đặt</a>
        <a href="#/notifications">Thông báo</a><button type="button" onClick={() => logout().catch((failure) => setError(failure.message))}>Đăng xuất</button>
      </nav>
      <div>
        {profile ? <form className="account-form panel" onSubmit={save}>
          <h2>Thông tin cá nhân</h2>
          <Field label="Họ và tên"><input autoComplete="name" required maxLength={100} value={profile.fullName}
            onChange={(event) => setProfile({ ...profile, fullName: event.target.value })}/></Field>
          <Field label="Email đăng nhập"><input type="email" readOnly value={profile.email}/></Field>
          <Field label="Số điện thoại"><input type="tel" autoComplete="tel" required pattern="0[0-9]{9}" maxLength={10} value={profile.phone}
            onChange={(event) => setProfile({ ...profile, phone: event.target.value })}/></Field>
          <Button type="submit" icon="check" busy={busy === 'profile'} disabled={!!busy}>Lưu thông tin</Button>
        </form> : !error && <Loading/>}
        <form className="account-form panel" onSubmit={changePassword}>
          <h2>Đổi mật khẩu</h2>
          {passwordField('current', 'Mật khẩu hiện tại')}
          {passwordField('next', 'Mật khẩu mới')}
          {passwordField('confirm', 'Nhập lại mật khẩu mới')}
          <Button type="submit" icon="lock" busy={busy === 'password'} disabled={!!busy}>Đổi mật khẩu</Button>
        </form>
      </div>
    </div>
  </div>
}

export function PasswordRecovery({ token = '' }) {
  const [next, setNext] = useState('')
  const [confirm, setConfirm] = useState('')
  const [busy, setBusy] = useState(false)
  const [message, setMessage] = useState('')
  const [error, setError] = useState('')
  useEffect(() => { if (!token) window.location.replace('/login?forgot=1') }, [token])
  const submit = async (event) => {
    event.preventDefault()
    setError('')
    if (next !== confirm) { setError('Mật khẩu xác nhận chưa khớp.'); return }
    setBusy(true)
    try {
      await api.resetPassword({ token, next })
      setMessage('Đã đặt lại mật khẩu. Bạn có thể đăng nhập bằng mật khẩu mới.')
    } catch (failure) { setError(failure.message) } finally { setBusy(false) }
  }
  if (!token) return <Loading/>
  return <div className="container page-content">
    <PageHeading title="Đặt lại mật khẩu"/>
    <form className="account-form panel" onSubmit={submit}>
      {!message && <>
        <Field label="Mật khẩu mới"><input type="password" autoComplete="new-password" required minLength={8}
          maxLength={72} value={next} onChange={(event) => setNext(event.target.value)}/></Field>
        <Field label="Nhập lại mật khẩu mới"><input type="password" autoComplete="new-password" required minLength={8}
          maxLength={72} value={confirm} onChange={(event) => setConfirm(event.target.value)}/></Field>
      </>}
      {error && <p className="form-alert" role="alert">{error}</p>}
      {message ? <p role="status">{message}</p> : <Button type="submit" busy={busy}>Lưu mật khẩu</Button>}
      <a className="text-link" href="/login">Về trang đăng nhập</a>
    </form>
  </div>
}

export function CustomerNotifications() {
  const { user, notify } = useCinema()
  const [page, setPage] = useState(0)
  const [result, setResult] = useState(null)
  useEffect(() => {
    if (user?.role !== 'CUSTOMER') return
    let active = true
    api.notifications(page).then((data) => { if (active) setResult({ page, data }) })
      .catch((failure) => { if (active) setResult({ page, error: failure.message }) })
    return () => { active = false }
  }, [page, user?.id, user?.role])
  if (user?.role !== 'CUSTOMER') return <LoginRequired path="/notifications"/>
  const current = result?.page === page ? result : null
  const read = async (id) => {
    try {
      await api.readNotification(id)
      setResult((value) => value?.data ? { ...value, data: { ...value.data,
        items: value.data.items.map((item) => item.id === id ? { ...item, read: true } : item) } } : value)
    } catch (failure) { notify(failure.message, 'error') }
  }
  return <div className="container page-content">
    <PageHeading title="Thông báo của tôi"/>
    {!current ? <Loading/> : current.error ? <p className="form-alert" role="alert">{current.error}</p> : <>
      {!current.data.items.length && <Empty icon="ticket" title="Bạn chưa có thông báo"/>}
      {current.data.items.map((item) => <article className="panel account-form" key={item.id}>
        <h2>{item.title}</h2>
        <small>{item.createdAt && vietnamDate(item.createdAt, { hour: '2-digit', minute: '2-digit' })}</small>
        {item.content.split('\n').map((line, index) => line.includes('/home#/ticket/')
          ? <a key={index} href={'#/ticket/' + encodeURIComponent(line.split('/home#/ticket/').at(-1))} className="text-link">Mở vé và đơn đặt</a>
          : <p key={index}>{line}</p>)}
        {!item.read && <Button variant="secondary" onClick={() => read(item.id)}>Đánh dấu đã đọc</Button>}
      </article>)}
      <Pager page={page} total={current.data.totalPages} onPage={setPage}/>
    </>}
  </div>
}
