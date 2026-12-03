import { useEffect, useState } from 'react'
import { useCinema } from '../context.jsx'
import { normalize } from '../lib.js'
import { AgeBadge, Brand, Button, Empty, Icon, Image, Modal } from './ui.jsx'
import '../cinema-picker.css'

const links = [['/', 'Trang chủ'], ['/movies', 'Phim'], ['/showtimes', 'Lịch chiếu'], ['/cinemas', 'Rạp chiếu'], ['/offers', 'Ưu đãi']]

function cinemaProvince(cinema) {
  const name = cinema.provinceName || cinema.city || cinema.cityName || cinema.address?.split(',').at(-1)?.trim() || 'Khác'
  return { id: String(cinema.provinceId ?? cinema.cityId ?? name), name }
}

export function Header({ route }) {
  const { mode, user, cinemas, cinemaId, setCinemaId, movies, logout, notify } = useCinema()
  const [cinemaOpen, setCinemaOpen] = useState(false)
  const [selectedProvinceId, setSelectedProvinceId] = useState('')
  const [chooseAfterLogin, setChooseAfterLogin] = useState(() => new URLSearchParams(location.search).get('chooseCinema') === '1')
  const initialChoice = chooseAfterLogin && user?.role === 'CUSTOMER'
  const selectedCinemaId = initialChoice ? cinemas[0]?.id : cinemaId
  function closeCinemaPicker(choice) {
    if (choice) setCinemaId(choice.id)
    if (choice) notify(`Đã chọn ${choice.cinemaName}`)
    if (initialChoice) {
      const url = new URL(location.href)
      url.searchParams.delete('chooseCinema')
      history.replaceState(history.state, '', url)
      setChooseAfterLogin(false)
    }
    setCinemaOpen(false)
  }
  const [searchOpen, setSearchOpen] = useState(false)
  const [menuOpen, setMenuOpen] = useState(false)
  const [query, setQuery] = useState('')
  const cinema = cinemas.find((item) => String(item.id) === String(selectedCinemaId))
  const provinces = [...new Map(cinemas.map((item) => {
    const province = cinemaProvince(item)
    return [province.id, province]
  })).values()].sort((a, b) => a.name.localeCompare(b.name, 'vi'))
  const provinceCinemas = cinemas.filter((item) => cinemaProvince(item).id === selectedProvinceId)
  useEffect(() => { if (cinemaOpen || initialChoice) setSelectedProvinceId('') }, [cinemaOpen, initialChoice])
  useEffect(() => { setMenuOpen(false); setSearchOpen(false); setCinemaOpen(false) }, [route])
  const matches = movies.filter((movie) => normalize(movie.title).includes(normalize(query)))
  return <>
    <div className="utility-bar"><div className="container utility-inner"><span><Icon name="sparkles" size={14}/> Điện ảnh, theo cách của bạn.</span><div><a href="#/tickets">Vé của tôi</a>{user?.role === 'CUSTOMER' && <a href="#/notifications">Thông báo</a>}<span className="utility-separator"/><a href="#/support">Hỗ trợ</a>{mode === 'demo' && <a href="#/connection" className="demo-pill">Chế độ trải nghiệm</a>}</div></div></div>
    <header className="site-header"><div className="container header-inner"><Brand/><nav className="desktop-nav" aria-label="Điều hướng chính">{links.map(([href, label]) => <a key={href} href={`#${href}`} className={route === href || (href === '/movies' && route.startsWith('/movie/')) ? 'active' : ''} aria-current={route === href ? 'page' : undefined}>{label}{label === 'Ưu đãi' && <span className="nav-new">MỚI</span>}</a>)}</nav><div className="header-actions"><button className="cinema-trigger" onClick={() => setCinemaOpen(true)} aria-haspopup="dialog"><Icon name="pin"/><span><small>RẠP CỦA BẠN</small><strong>{cinema?.cinemaName.replace('BB Cinema ', '') || 'Chọn rạp'}</strong></span><Icon name="down" size={14}/></button><span className="header-divider"/><button className="icon-button search-trigger" aria-label="Tìm kiếm phim" onClick={() => { setQuery(''); setSearchOpen(true) }}><Icon name="search"/></button>{user ? <a className="account-button" href="#/account"><span className="avatar">{user.fullName?.trim()[0] || 'B'}</span><span>{user.fullName?.split(' ').at(-1)}</span></a> : <a className="login-button" href="#/login"><Icon name="user" size={18}/><span>Đăng nhập</span></a>}<button className="icon-button mobile-menu-trigger" aria-label={menuOpen ? 'Đóng menu' : 'Mở menu'} aria-expanded={menuOpen} onClick={() => setMenuOpen(!menuOpen)}><Icon name={menuOpen ? 'close' : 'menu'}/></button></div></div>{menuOpen && <nav className="mobile-nav" aria-label="Menu trên điện thoại">{links.map(([href, label]) => <a key={href} href={`#${href}`} className={route === href ? 'active' : ''}>{label}</a>)}<button onClick={() => { setSearchOpen(true); setMenuOpen(false) }}><Icon name="search"/> Tìm phim</button>{user && <button onClick={() => logout().catch((error) => notify(error.message, 'error'))}>Đăng xuất</button>}</nav>}</header>
    {(cinemaOpen || initialChoice) && <Modal title="Chọn rạp của bạn" onClose={() => closeCinemaPicker()}><p className="modal-copy">Chọn tỉnh/thành phố trước, sau đó chọn rạp bạn muốn xem.</p>{!cinemas.length ? <Empty title="Chưa có rạp để chọn" icon="pin">Bạn có thể thử tải lại danh sách rạp.</Empty> : <div className="cinema-picker-grid"><label className="cinema-picker-field"><span>Tỉnh/ Thành phố</span><select autoFocus value={selectedProvinceId} onChange={(event) => setSelectedProvinceId(event.target.value)} aria-label="Chọn tỉnh/thành phố"><option value="">Chọn Tỉnh/ Thành phố</option>{provinces.map((province) => <option key={province.id} value={province.id}>{province.name}</option>)}</select></label><label className="cinema-picker-field"><span>Tên rạp</span><select value="" disabled={!selectedProvinceId || !provinceCinemas.length} onChange={(event) => { const selected = provinceCinemas.find((item) => String(item.id) === event.target.value); if (selected) closeCinemaPicker(selected) }} aria-label="Chọn rạp">{!selectedProvinceId ? <option value="">Chọn tỉnh/thành trước</option> : provinceCinemas.length ? <><option value="">Chọn rạp</option>{provinceCinemas.map((item) => <option key={item.id} value={item.id}>{item.cinemaName}</option>)}</> : <option value="">Chưa có rạp tại tỉnh/thành này</option>}</select></label></div>}</Modal>}
    {searchOpen && <Modal title="Hôm nay bạn muốn xem gì?" onClose={() => setSearchOpen(false)} className="search-modal"><div className="search-input"><Icon name="search"/><input autoFocus value={query} onChange={(event) => setQuery(event.target.value)} placeholder="Tìm theo tên phim…" aria-label="Tên phim cần tìm"/></div><p className="muted search-count">{query ? `${matches.length} phim phù hợp` : 'Khám phá những bộ phim tại BB Cinema'}</p><div className="search-results">{matches.map((movie) => <a href={`#/movie/${movie.id}`} key={movie.id} onClick={() => setSearchOpen(false)}><Image src={movie.posterUrl} alt=""/><span><strong>{movie.title}</strong><small>{movie.genres?.join(' · ')} · {movie.durationMinutes} phút</small></span><AgeBadge age={movie.ageRating}/></a>)}{!matches.length && <Empty title="Chưa tìm thấy bộ phim này">Thử tên phim khác hoặc từ khóa ngắn hơn nhé.</Empty>}</div></Modal>}
  </>
}

export function Footer() {
  const { cinemas, mode } = useCinema()
  return <footer className="site-footer">
    <div className="container bb-footer-columns">
      <div>
        <Brand footer/>
        <nav className="bb-footer-links" aria-label="Khám phá BB Cinema">
          <a href="#/movies">Phim đang chiếu</a>
          <a href="#/movies/coming-soon">Phim sắp khởi chiếu</a>
          <a href="#/offers">Ưu đãi và sự kiện</a>
          <a href="#/tickets">Vé của tôi</a>
          <a href="#/terms">Điều khoản sử dụng</a>
          <a href="#/privacy">Chính sách bảo mật</a>
        </nav>
      </div>
      <section aria-labelledby="footer-cinemas">
        <h2 id="footer-cinemas">Cụm rạp BB Cinema</h2>
        {cinemas.length > 0 && <ul className="bb-footer-cinemas">
          {cinemas.map(({ id, cinemaName, address, hotline }) => {
            const phone = hotline?.replace(/[^\d+]/g, '')
            return <li key={id}>
              <strong>{cinemaName}</strong>
              {address && <span>{address}</span>}
              {phone && <a href={`tel:${phone}`}>Hotline {hotline}</a>}
            </li>
          })}
        </ul>}
        <a className="bb-footer-action" href="#/cinemas">Xem hệ thống rạp <Icon name="chevron" size={15}/></a>
      </section>
      <section aria-labelledby="footer-contact">
        <h2 id="footer-contact">Liên hệ</h2>
        <p>Cần hỗ trợ đặt vé hoặc xem thông tin đơn hàng? Ghé trang hỗ trợ khách hàng hoặc gọi hotline của rạp.</p>
        <div className="bb-footer-links">
          <a href="#/support">Hỗ trợ khách hàng</a>
          <a href="#/showtimes">Xem lịch chiếu và đặt vé</a>
        </div>
      </section>
    </div>
    <div className="container footer-bottom">
      <span>© {new Date().getFullYear()} BB Cinema</span>
      <a href="#/connection">{mode === 'demo' ? 'Dữ liệu trải nghiệm' : 'Kết nối máy chủ'}</a>
    </div>
  </footer>
}

export function PageHeading({ eyebrow, title, children, aside }) {
  return <div className="page-heading"><div>{eyebrow && <span className="eyebrow">{eyebrow}</span>}<h1>{title}</h1>{children && <p>{children}</p>}</div>{aside}</div>
}

export function DemoNotice({ compact = false }) {
  return <div className={`notice ${compact ? 'notice-compact' : ''}`}><Icon name="info" size={18}/><span>Đang trải nghiệm với dữ liệu mẫu. Đặt vé và thanh toán ở chế độ này không tạo giao dịch thật.</span></div>
}

export function TrailerModal({ movie, onClose }) {
  let videoId = null
  let safeUrl = null
  let directVideo = false
  try {
    const url = new URL(movie.trailerUrl)
    if (['https:', 'http:'].includes(url.protocol) && !url.username && !url.password) {
      safeUrl = url.href
      directVideo = url.protocol === 'https:' && /\.(mp4|webm)$/i.test(url.pathname)
      if (['www.youtube.com', 'youtube.com', 'm.youtube.com'].includes(url.hostname)) videoId = url.searchParams.get('v')
      if (url.hostname === 'youtu.be') videoId = url.pathname.slice(1)
      if (!/^[A-Za-z0-9_-]{11}$/.test(videoId || '')) videoId = null
      if (videoId) safeUrl = `https://www.youtube.com/watch?v=${videoId}`
    }
  } catch { /* A malformed link is unavailable. */ }
  return <Modal title={`Trailer · ${movie.title}`} onClose={onClose} className="trailer-modal">
    {videoId && <iframe className="trailer-frame" src={`https://www.youtube-nocookie.com/embed/${videoId}?playsinline=1&rel=0`}
      title={`Trailer ${movie.title}`} allow="encrypted-media; picture-in-picture" allowFullScreen/>}
    {directVideo && <video className="trailer-frame" src={safeUrl} controls playsInline preload="metadata"/>}
    {safeUrl ? <p><a className="text-link" href={safeUrl} target="_blank" rel="noopener noreferrer">
      {videoId ? 'Mở trên YouTube' : 'Mở trailer trong tab mới'}
    </a></p> : <Empty icon="play" title="Trailer chưa được cập nhật"/>}
  </Modal>
}
