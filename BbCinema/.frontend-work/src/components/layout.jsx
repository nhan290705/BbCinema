import { useEffect, useState } from 'react'
import { go, useCinema } from '../context.jsx'
import { normalize } from '../lib.js'
import { AgeBadge, Brand, Button, Empty, Icon, Image, Modal } from './ui.jsx'

const links = [['/', 'Trang chủ'], ['/movies', 'Phim'], ['/showtimes', 'Lịch chiếu'], ['/cinemas', 'Rạp chiếu'], ['/offers', 'Ưu đãi']]

export function Header({ route }) {
  const { mode, user, cinemas, cinemaId, setCinemaId, movies, logout, notify } = useCinema()
  const [cinemaOpen, setCinemaOpen] = useState(false)
  const [searchOpen, setSearchOpen] = useState(false)
  const [menuOpen, setMenuOpen] = useState(false)
  const [query, setQuery] = useState('')
  const cinema = cinemas.find((item) => String(item.id) === String(cinemaId))
  useEffect(() => { setMenuOpen(false); setSearchOpen(false); setCinemaOpen(false) }, [route])
  const matches = movies.filter((movie) => normalize(movie.title).includes(normalize(query)))
  return <>
    <div className="utility-bar"><div className="container utility-inner"><span><Icon name="sparkles" size={14}/> Điện ảnh, theo cách của bạn.</span><div><a href="#/tickets">Vé của tôi</a><span className="utility-separator"/><a href="#/support">Hỗ trợ</a>{mode === 'demo' && <a href="#/connection" className="demo-pill">Chế độ trải nghiệm</a>}</div></div></div>
    <header className="site-header"><div className="container header-inner"><Brand/><nav className="desktop-nav" aria-label="Điều hướng chính">{links.map(([href, label]) => <a key={href} href={`#${href}`} className={route === href || (href === '/movies' && route.startsWith('/movie/')) ? 'active' : ''} aria-current={route === href ? 'page' : undefined}>{label}{label === 'Ưu đãi' && <span className="nav-new">MỚI</span>}</a>)}</nav><div className="header-actions"><button className="cinema-trigger" onClick={() => setCinemaOpen(true)} aria-haspopup="dialog"><Icon name="pin"/><span><small>RẠP CỦA BẠN</small><strong>{cinema?.cinemaName.replace('BB Cinema ', '') || 'Chọn rạp'}</strong></span><Icon name="down" size={14}/></button><span className="header-divider"/><button className="icon-button search-trigger" aria-label="Tìm kiếm phim" onClick={() => { setQuery(''); setSearchOpen(true) }}><Icon name="search"/></button>{user ? <a className="account-button" href="#/account"><span className="avatar">{user.fullName?.trim()[0] || 'B'}</span><span>{user.fullName?.split(' ').at(-1)}</span></a> : <a className="login-button" href="#/login"><Icon name="user" size={18}/><span>Đăng nhập</span></a>}<button className="icon-button mobile-menu-trigger" aria-label={menuOpen ? 'Đóng menu' : 'Mở menu'} aria-expanded={menuOpen} onClick={() => setMenuOpen(!menuOpen)}><Icon name={menuOpen ? 'close' : 'menu'}/></button></div></div>{menuOpen && <nav className="mobile-nav" aria-label="Menu trên điện thoại">{links.map(([href, label]) => <a key={href} href={`#${href}`} className={route === href ? 'active' : ''}>{label}</a>)}<button onClick={() => { setSearchOpen(true); setMenuOpen(false) }}><Icon name="search"/> Tìm phim</button>{user && <button onClick={() => logout().catch((error) => notify(error.message, 'error'))}>Đăng xuất</button>}</nav>}</header>
    {cinemaOpen && <Modal title="Chọn rạp của bạn" onClose={() => setCinemaOpen(false)}><p className="modal-copy">Một bộ phim hay bắt đầu từ một điểm hẹn gần bạn.</p>{!cinemas.length ? <Empty title="Đăng nhập để chọn rạp" icon="pin" action={<Button onClick={() => { setCinemaOpen(false); go('/login') }}>Đăng nhập</Button>}>Danh sách rạp sẽ xuất hiện sau khi bạn đăng nhập.</Empty> : <div className="cinema-options">{cinemas.map((item) => <button className={`cinema-option ${String(item.id) === String(cinemaId) ? 'selected' : ''}`} key={item.id} onClick={() => { setCinemaId(item.id); setCinemaOpen(false); notify(`Đã chọn ${item.cinemaName}`) }}><span className="cinema-option-icon"><Icon name="pin"/></span><span><strong>{item.cinemaName}</strong><small>{item.address}</small></span>{String(item.id) === String(cinemaId) && <Icon name="check"/>}</button>)}</div>}</Modal>}
    {searchOpen && <Modal title="Hôm nay bạn muốn xem gì?" onClose={() => setSearchOpen(false)} className="search-modal"><div className="search-input"><Icon name="search"/><input autoFocus value={query} onChange={(event) => setQuery(event.target.value)} placeholder="Tìm theo tên phim…" aria-label="Tên phim cần tìm"/></div><p className="muted search-count">{query ? `${matches.length} phim phù hợp` : 'Khám phá những bộ phim tại BB Cinema'}</p><div className="search-results">{matches.map((movie) => <a href={`#/movie/${movie.id}`} key={movie.id} onClick={() => setSearchOpen(false)}><Image src={movie.posterUrl} alt=""/><span><strong>{movie.title}</strong><small>{movie.genres?.join(' · ')} · {movie.durationMinutes} phút</small></span><AgeBadge age={movie.ageRating}/></a>)}{!matches.length && <Empty title="Chưa tìm thấy bộ phim này">Thử tên phim khác hoặc từ khóa ngắn hơn nhé.</Empty>}</div></Modal>}
  </>
}

export function Footer() {
  const { mode } = useCinema()
  return <footer className="site-footer"><div className="container footer-grid"><div className="footer-about"><Brand footer/><p>Những câu chuyện lớn.<br/>Những cảm xúc thật.<br/>Hẹn bạn tại BB Cinema.</p><div className="footer-social"><span>LET’S MAKE MEMORIES.</span><Icon name="heart" size={18}/></div></div><div><h3>Khám phá</h3><a href="#/movies">Phim đang chiếu</a><a href="#/movies/coming-soon">Phim sắp chiếu</a><a href="#/cinemas">Hệ thống rạp</a><a href="#/offers">Ưu đãi & sự kiện</a></div><div><h3>Đồng hành cùng bạn</h3><a href="#/tickets">Vé của tôi</a><a href="#/support">Hỗ trợ khách hàng</a><a href="#/terms">Điều khoản sử dụng</a><a href="#/privacy">Chính sách bảo mật</a></div><div className="footer-invite"><span className="eyebrow">MỘT CUỘC HẸN ĐIỆN ẢNH</span><h3>Phim hay đang chờ.<br/>Bạn sẵn sàng chưa?</h3><a className="button button-primary" href="#/showtimes"><Icon name="ticket"/> Đặt vé ngay</a></div></div><div className="container footer-bottom"><span>© {new Date().getFullYear()} BB Cinema. Mỗi thước phim, một cảm xúc.</span><div><a href="#/admin/banners">Quản lý banner</a><span>·</span><a href="#/connection">{mode === 'demo' ? 'Dữ liệu trải nghiệm' : 'Kết nối máy chủ'}</a><span className="language">VI <Icon name="down" size={12}/></span></div></div></footer>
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
  try {
    const url = new URL(movie.trailerUrl)
    if (url.protocol === 'https:') safeUrl = url.href
    if (['www.youtube.com', 'youtube.com'].includes(url.hostname)) videoId = url.searchParams.get('v')
    if (url.hostname === 'youtu.be') videoId = url.pathname.slice(1)
    if (videoId && !/^[\w-]{11}$/.test(videoId)) videoId = null
  } catch { /* Chỉ mở URL HTTPS hợp lệ. */ }
  return <Modal title={`Trailer · ${movie.title}`} onClose={onClose} className="trailer-modal">{videoId ? <iframe className="trailer-frame" src={`https://www.youtube-nocookie.com/embed/${videoId}?rel=0`} title={`Trailer ${movie.title}`} allow="accelerometer; clipboard-write; encrypted-media; gyroscope; picture-in-picture" allowFullScreen/> : <Empty icon="play" title="Trailer của bộ phim" action={safeUrl ? <a className="button button-primary" href={safeUrl} target="_blank" rel="noreferrer">Mở trailer</a> : null}>{safeUrl ? 'Xem trailer trong một tab mới.' : 'Trailer chưa được nhà phát hành cập nhật.'}</Empty>}</Modal>
}
