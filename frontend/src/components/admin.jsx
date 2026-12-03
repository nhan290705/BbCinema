import { useRef, useState } from 'react'
import { useCinema } from '../context.jsx'
import { readBannerFile } from '../banner-store.js'
import { uuid } from '../lib.js'
import { Button, Empty, Field, Icon, Image, Loading, Modal } from './ui.jsx'
import { PageHeading } from './layout.jsx'

const blank = { title: '', subtitle: '', eyebrow: 'TÂM ĐIỂM ĐIỆN ẢNH', description: '', movieId: '', active: true, tone: 'sand', image: '' }

export function BannerAdmin({ inWorkspace = false }) {
  const { banners, bannerStatus, updateBanners, movies, user, mode, notify, confirm, requireLogin } = useCinema()
  const [editor, setEditor] = useState(() =>
    inWorkspace && new URLSearchParams(location.search).has('new') ? 'new' : null)
  const [form, setForm] = useState(blank)
  const [busy, setBusy] = useState(false)
  const [reading, setReading] = useState(false)
  const [error, setError] = useState('')
  const [dragging, setDragging] = useState(false)
  const fileRef = useRef(null)
  const readId = useRef(0)
  if (mode === 'live' && user?.role !== 'ADMIN') return <div className="container page-content"><Empty icon="lock" title="Khu vực dành cho quản trị viên" action={!user ? <Button onClick={() => requireLogin('/admin/banners')}>Đăng nhập quản trị</Button> : <a href="#/" className="button button-primary">Về trang chủ</a>}>Vui lòng đăng nhập bằng tài khoản có vai trò ADMIN để quản lý banner.</Empty></div>
  if (inWorkspace && bannerStatus === 'loading') return <Loading/>
  if (inWorkspace && bannerStatus === 'error') return <Empty title="Chưa tải được danh sách banner"
    action={<Button onClick={() => location.reload()}>Tải lại trang</Button>}/>
  const open = (banner = null) => { readId.current++; setEditor(banner?.id || 'new'); setForm(banner ? { ...blank, ...banner, movieId: banner.movieId ?? '' } : { ...blank }); setError(''); setReading(false) }
  const close = () => { if (busy) return; readId.current++; setEditor(null) }
  const pick = async (file) => {
    const id = ++readId.current
    setReading(true); setError('')
    try { const image = await readBannerFile(file); if (id === readId.current) setForm((value) => ({ ...value, image })) } catch (failure) { if (id === readId.current) setError(failure.message) } finally { if (id === readId.current) setReading(false); if (fileRef.current) fileRef.current.value = '' }
  }
  const save = async (event) => {
    event.preventDefault()
    if (busy || reading) return
    if (!form.title.trim()) { setError('Vui lòng nhập tiêu đề banner.'); return }
    if (!form.image) { setError('Vui lòng tải ảnh cho banner.'); return }
    setBusy(true); setError('')
    const selectedMovie = movies.find((movie) => String(movie.id) === String(form.movieId))
    const value = { ...form, title: form.title.trim(), subtitle: form.subtitle.trim(), eyebrow: form.eyebrow.trim(), description: form.description.trim(), id: editor === 'new' ? `banner-${uuid()}` : editor, meta: selectedMovie ? `${selectedMovie.genres?.[0] || 'Điện ảnh'} · ${selectedMovie.durationMinutes} phút` : '', badge: selectedMovie?.ageRating || 'P' }
    try { await updateBanners(editor === 'new' ? [...banners, value] : banners.map((banner) => banner.id === editor ? value : banner)); setEditor(null); notify(editor === 'new' ? 'Đã thêm banner. Trang chủ đã được cập nhật.' : 'Đã lưu thay đổi banner.') } catch (failure) { setError(failure.message) } finally { setBusy(false) }
  }
  const toggle = async (banner) => {
    if (busy) return
    setBusy(true)
    try { await updateBanners(banners.map((item) => item.id === banner.id ? { ...item, active: !item.active } : item)); notify(banner.active ? 'Đã ẩn banner khỏi trang chủ.' : 'Đã hiển thị banner trên trang chủ.') } catch (failure) { notify(failure.message, 'error') } finally { setBusy(false) }
  }
  const remove = async (banner) => {
    if (!await confirm({ title: 'Xóa banner này?', text: `Banner “${banner.title}” sẽ bị xóa khỏi slider trang chủ.`, label: 'Xóa banner', danger: true })) return
    setBusy(true)
    try { await updateBanners(banners.filter((item) => item.id !== banner.id)); notify('Đã xóa banner.') } catch (failure) { notify(failure.message, 'error') } finally { setBusy(false) }
  }
  const move = async (index, delta) => {
    const next = [...banners]
    ;[next[index], next[index + delta]] = [next[index + delta], next[index]]
    setBusy(true)
    try { await updateBanners(next) } catch (failure) { notify(failure.message, 'error') } finally { setBusy(false) }
  }
  const set = (key) => ({ value: form[key], onChange: (event) => setForm({ ...form, [key]: event.target.value }) })
  return <div className="admin-page"><div className="container page-content">{!inWorkspace && <nav className="breadcrumbs"><a href="#/">Trang chủ</a><span>/</span><a href={import.meta.env.DEV ? '#/account' : '/admin.html'}>Quản trị</a><span>/</span><span>Banner</span></nav>}<PageHeading eyebrow="BB CINEMA · QUẢN TRỊ NỘI DUNG" title="Một banner. Một lời mời." aside={<Button icon="plus" onClick={() => open()}>Thêm banner</Button>}>Quản lý hình ảnh và câu chuyện xuất hiện trên slider trang chủ.</PageHeading><div className="notice"><Icon name="info"/><span>{mode === 'demo' ? 'Chế độ trải nghiệm: banner lưu trên trình duyệt này.' : 'Banner được lưu trên máy chủ và đồng bộ đến trang chủ của mọi khách hàng. Bạn có thể thêm, sửa, xóa, ẩn/hiện hoặc thay đổi thứ tự.'}</span></div><div className="banner-stats">{[['image', 'Tổng số banner', banners.length], ['eye', 'Đang hiển thị', banners.filter((banner) => banner.active).length], ['pause', 'Đang ẩn', banners.filter((banner) => !banner.active).length]].map(([icon, label, number]) => <div key={label}><span><Icon name={icon} size={23}/></span><div><small>{label}</small><strong>{number}</strong></div></div>)}</div><section className="banner-list-panel"><div className="banner-list-heading"><div><h2>Banner trang chủ</h2><p>Thứ tự bên dưới cũng là thứ tự xuất hiện trên slider.</p></div><a href={inWorkspace ? "/home" : "#/"} className="button button-secondary"><Icon name="eye" size={17}/>Xem trang chủ</a></div>{!banners.length ? <Empty icon="image" title="Slider đang chờ câu chuyện đầu tiên" action={<Button icon="plus" onClick={() => open()}>Thêm banner đầu tiên</Button>}>Tải một ảnh ngang để bắt đầu.</Empty> : <div className="banner-list">{banners.map((banner, index) => <article className="banner-row" key={banner.id}><div className="banner-order"><button disabled={busy || index === 0} className="icon-button up" aria-label={`Đưa ${banner.title} lên trên`} onClick={() => move(index, -1)}><Icon name="down" size={16}/></button><span>{String(index + 1).padStart(2, '0')}</span><button disabled={busy || index === banners.length - 1} className="icon-button" aria-label={`Đưa ${banner.title} xuống dưới`} onClick={() => move(index, 1)}><Icon name="down" size={16}/></button></div><Image src={banner.image} alt={`Ảnh banner ${banner.title}`} className="banner-thumbnail"/><div className="banner-row-info"><span className={`banner-status ${banner.active ? 'visible' : ''}`}>{banner.active ? 'Đang hiển thị' : 'Đã ẩn'}</span><h3>{banner.title} {banner.subtitle}</h3><p>{banner.description || banner.eyebrow}</p></div><div className="banner-row-actions"><button className={`toggle-switch ${banner.active ? 'on' : ''}`} role="switch" aria-checked={banner.active} aria-label={`Hiển thị banner ${banner.title}`} disabled={busy} onClick={() => toggle(banner)}><span/></button><button className="icon-button" aria-label={`Sửa banner ${banner.title}`} onClick={() => open(banner)} disabled={busy}><Icon name="edit" size={19}/></button><button className="icon-button delete-button" aria-label={`Xóa banner ${banner.title}`} onClick={() => remove(banner)} disabled={busy}><Icon name="trash" size={19}/></button></div></article>)}</div>}</section><div className="banner-guidance"><Icon name="image" size={25}/><div><h3>Một hình ảnh đẹp, một lời mời khó từ chối.</h3><p>Dùng ảnh ngang khoảng 1600 × 600 px. JPG hoặc PNG, tối đa 5 MB. Nội dung chính nên ở giữa ảnh để hiển thị tốt trên điện thoại.</p></div></div>{editor && <Modal title={editor === 'new' ? 'Thêm banner mới' : 'Chỉnh sửa banner'} onClose={close} className="banner-editor"><form onSubmit={save}><div className={`banner-dropzone ${dragging ? 'dragging' : ''} ${form.image ? 'has-image' : ''}`} onDragOver={(event) => { event.preventDefault(); setDragging(true) }} onDragLeave={() => setDragging(false)} onDrop={(event) => { event.preventDefault(); setDragging(false); if (event.dataTransfer.files[0]) pick(event.dataTransfer.files[0]) }}>{form.image ? <Image src={form.image} alt="Xem trước ảnh banner"/> : <><Icon name="upload" size={34}/><strong>Kéo ảnh vào đây</strong><span>hoặc chọn ảnh từ máy tính của bạn</span></>}<Button icon="image" variant={form.image ? 'light' : 'secondary'} onClick={() => fileRef.current?.click()} disabled={reading}>{reading ? 'Đang đọc ảnh…' : form.image ? 'Đổi ảnh banner' : 'Chọn ảnh'}</Button><input ref={fileRef} type="file" accept="image/jpeg,image/png" onChange={(event) => { if (event.target.files[0]) pick(event.target.files[0]) }} hidden/></div><p className="field-hint">JPG, PNG · Tối đa 5 MB · Tối thiểu 600 × 200 px</p><div className="banner-form-grid"><Field label="Tiêu đề chính *"><input maxLength={80} placeholder="Câu chuyện mới bắt đầu" {...set('title')}/></Field><Field label="Tiêu đề dòng hai"><input maxLength={80} placeholder="Hẹn bạn tại rạp" {...set('subtitle')}/></Field><Field label="Dòng giới thiệu"><input maxLength={100} placeholder="Tâm điểm điện ảnh" {...set('eyebrow')}/></Field><Field label="Liên kết tới phim"><select {...set('movieId')}><option value="">Danh sách phim</option>{movies.map((movie) => <option key={movie.id} value={movie.id}>{movie.title}</option>)}</select></Field><Field label="Mô tả ngắn"><textarea rows={2} maxLength={180} placeholder="Một lời mời cho cuộc hẹn điện ảnh…" {...set('description')}/></Field><Field label="Tông màu chữ nền"><select {...set('tone')}><option value="sand">Ấm · Điện ảnh</option><option value="green">Xanh · Tươi mới</option><option value="blue">Lam · Sống động</option></select></Field></div><label className="checkbox-label"><input type="checkbox" checked={form.active} onChange={(event) => setForm({ ...form, active: event.target.checked })}/>Hiển thị banner trên trang chủ</label>{error && <div className="form-alert" role="alert">{error}</div>}<div className="modal-actions"><Button variant="secondary" onClick={close} disabled={busy}>Hủy</Button><Button type="submit" icon="check" busy={busy} disabled={reading}>Lưu banner</Button></div></form></Modal>}</div></div>
}
