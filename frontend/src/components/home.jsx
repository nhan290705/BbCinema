import { useEffect, useRef, useState } from 'react'
import { useCinema } from '../context.jsx'
import { offers } from '../data.js'
import { normalize, parseTime, vietnamDate } from '../lib.js'
import { CinemaLogo, AgeBadge, Empty, Icon, Image } from './ui.jsx'
import { TrailerModal } from './layout.jsx'
import './home.css'
import { QuickBooking } from './quick-booking.jsx'

const movieTabs = [
  { status: 'NOW_SHOWING', label: 'Phim đang chiếu', href: '#/movies' },
  { status: 'COMING_SOON', label: 'Phim sắp khởi chiếu', href: '#/movies/coming-soon' },
]

function MovieSwitch({ selected, onSelect }) {
  const changeTabByKey = (event) => {
    if (!['ArrowLeft', 'ArrowRight', 'Home', 'End'].includes(event.key)) return
    event.preventDefault()
    const index = event.key === 'Home' ? 0 : event.key === 'End' ? 1
      : selected === 'NOW_SHOWING' ? 1 : 0
    onSelect(movieTabs[index].status)
    event.currentTarget.querySelectorAll('button')[index]?.focus()
  }
  const state = selected === 'COMING_SOON' ? 'soon' : 'now'
  if (!onSelect) return <nav className="movie-switch" data-selection={state} aria-label="Trạng thái phim">
    {movieTabs.map(({ status, label, href }) => <a key={status} href={href}
      className={selected === status ? 'active' : ''} aria-current={selected === status ? 'page' : undefined}>{label}</a>)}
  </nav>
  return <div className="movie-switch" data-selection={state} role="tablist" aria-label="Trạng thái phim" onKeyDown={changeTabByKey}>
    {movieTabs.map(({ status, label }) => <button key={status} id={`home-tab-${status}`} type="button" role="tab"
      aria-selected={selected === status} aria-controls="home-movie-panel" tabIndex={selected === status ? 0 : -1}
      className={selected === status ? 'active' : ''} onClick={() => onSelect(status)}>{label}</button>)}
  </div>
}

export function MovieRelease({ date }) {
  const available = date && Number.isFinite(parseTime(date).getTime())
  return <div className="movie-release"><Icon name="calendar" size={15}/>
    {available ? <span>Khởi chiếu <time dateTime={date}>{vietnamDate(date, { year: 'numeric' })}</time></span>
      : <span>Ngày khởi chiếu đang cập nhật</span>}
  </div>
}

export function MovieCard({ movie, onTrailer }) {
  const { canBookMovie } = useCinema()
  const bookable = canBookMovie(movie)
  const soon = movie.status === 'COMING_SOON'
  return <article className="movie-card"><div className="movie-poster"><a href={`#/movie/${movie.id}`} tabIndex={-1} aria-hidden="true"><Image src={movie.posterUrl} alt={movie.title}/></a><div className="poster-badges"><AgeBadge age={movie.ageRating}/>{movie.score && <span className="score"><Icon name="star" size={13}/>{movie.score}</span>}</div>{movie.trailerUrl && <button className="poster-play" aria-label={`Xem trailer ${movie.title}`} onClick={() => onTrailer(movie)}><Icon name="play" size={22}/></button>}<span className="poster-format">2D DIGITAL</span></div><div className="movie-meta">{movie.genres?.slice(0, 2).join(' / ') || 'Điện ảnh'}<span>·</span>{movie.durationMinutes} phút</div><h3><a href={`#/movie/${movie.id}`}>{movie.title}</a></h3>{soon && <MovieRelease date={movie.releaseDate}/>}{bookable ? <a className="button button-ticket" href={`#/movie/${movie.id}`}><Icon name="ticket" size={17}/>Đặt vé</a>
    : soon && <a className="button button-secondary" href={`#/movie/${movie.id}`}>Xem chi tiết</a>}</article>
}

function Hero() {
  const { banners, movies, canBookMovie } = useCinema()
  const active = banners.filter((banner) => banner.active)
  const [index, setIndex] = useState(0)
  const [paused, setPaused] = useState(false)
  const [hovered, setHovered] = useState(false)
  const [trailer, setTrailer] = useState(null)
  const touch = useRef(0)
  const length = active.length
  const current = length ? index % length : 0
  useEffect(() => {
    if (paused || hovered || length < 2 || window.matchMedia('(prefers-reduced-motion: reduce)').matches) return
    const timer = setInterval(() => { if (!document.hidden) setIndex((value) => (value + 1) % length) }, 6500)
    return () => clearInterval(timer)
  }, [paused, hovered, length])
  if (!length) {
    const posters = movies.filter((movie) => movie.status === 'NOW_SHOWING' && movie.posterUrl).slice(0, 3)
    return <section className="home-feature">
      <div className="container home-feature-inner">
        <div className="home-feature-copy">
          <span className="eyebrow">BB CINEMA</span>
          <h1>Màn ảnh lớn.<br/><em>Cảm xúc trọn vẹn.</em></h1>
          <div className="home-feature-actions">
            <a href="#/movies" className="button button-primary"><Icon name="ticket" size={19}/> Khám phá phim</a>
            <a href="#/showtimes" className="button button-secondary">Xem lịch chiếu <Icon name="chevron" size={17}/></a>
          </div>
        </div>
        {posters.length > 0 && <div className="home-feature-posters" aria-hidden="true">
          {posters.map((movie) => <Image key={movie.id} src={movie.posterUrl} alt="" loading="eager"/>)}
        </div>}
      </div>
    </section>
  }
  return <><section className="hero-wrap" aria-roledescription="trình chiếu" aria-label="Phim nổi bật" onMouseEnter={() => setHovered(true)} onMouseLeave={() => setHovered(false)} onFocusCapture={() => setHovered(true)} onBlurCapture={(event) => { if (!event.currentTarget.contains(event.relatedTarget)) setHovered(false) }} onTouchStart={(event) => { touch.current = event.changedTouches[0].clientX }} onTouchEnd={(event) => { const diff = touch.current - event.changedTouches[0].clientX; if (Math.abs(diff) > 60) setIndex((value) => (value + (diff > 0 ? 1 : length - 1)) % length) }}><div className="hero-track" style={{ transform: `translateX(-${current * 100}%)` }}>{active.map((banner, i) => {
    const movie = movies.find((item) => String(item.id) === String(banner.movieId))
    return <article className={`hero-slide hero-${banner.tone || 'sand'}`} key={banner.id} aria-hidden={current !== i}><Image src={banner.image} alt="" className="hero-image" loading={i === 0 ? 'eager' : 'lazy'} fetchPriority={i === 0 ? 'high' : 'auto'}/><div className="hero-shade"/><div className="container hero-content"><span className="hero-eyebrow"><span/> {banner.eyebrow || 'TÂM ĐIỂM ĐIỆN ẢNH'}</span><div className="hero-title"><span className="hero-wordmark">{banner.id === 'banner-dune' ? 'D U N E' : 'BB CINEMA PRESENTS'}</span><h1>{banner.title}<span>{banner.subtitle}</span></h1></div><p>{banner.description}</p><div className="hero-meta"><AgeBadge age={movie?.ageRating || banner.badge || 'P'}/><span>{banner.meta || movie?.genres?.join(' · ') || 'Trải nghiệm điện ảnh tại BB Cinema'}</span><span className="hero-quality">4K · DOLBY 7.1</span></div><div className="hero-buttons"><a tabIndex={i === current ? 0 : -1} className="button button-primary" href={movie ? `#/movie/${movie.id}` : '#/movies'}>{canBookMovie(movie) ? <><Icon name="ticket"/>Đặt vé ngay</> : movie ? 'Xem chi tiết' : 'Khám phá phim'}</a>{movie?.trailerUrl && <button tabIndex={i === current ? 0 : -1} className="hero-trailer" onClick={() => setTrailer(movie)}><span><Icon name="play" size={17}/></span>Xem trailer</button>}</div></div></article>
  })}</div>{length > 1 && <>
    <button type="button" className="icon-button hero-arrow previous" onClick={() => setIndex((current + length - 1) % length)} aria-label="Banner trước"><Icon name="chevron"/></button>
    <button type="button" className="icon-button hero-arrow next" onClick={() => setIndex((current + 1) % length)} aria-label="Banner tiếp theo"><Icon name="chevron"/></button>
  </>}<div className="container hero-bottom"><div className="hero-pagination"><span>{String(current + 1).padStart(2, '0')}</span><div className="hero-dots">{active.map((banner, i) => <button key={banner.id} aria-label={`Chuyển đến banner ${i + 1}: ${banner.title}`} aria-pressed={current === i} className={current === i ? 'active' : ''} onClick={() => setIndex(i)}/>)}</div><span>{String(length).padStart(2, '0')}</span></div><div className="hero-controls">{length > 1 && <button type="button" className="icon-button" onClick={() => setPaused(!paused)} aria-label={paused ? 'Phát tự động banner' : 'Tạm dừng banner'}><Icon name={paused ? 'play' : 'pause'} size={16}/></button>}</div></div></section>{trailer && <TrailerModal movie={trailer} onClose={() => setTrailer(null)}/>}</>
}

export function OffersGrid({ onOffer }) {
  return <div className="offers-grid">{offers.map((offer) => <button className={`offer-card offer-${offer.theme}`} key={offer.id} onClick={() => onOffer(offer)}><span className="offer-kicker">{offer.label}</span><h3>{offer.title.split('\n').map((part) => <span key={part}>{part}</span>)}</h3><p>{offer.text}</p><span className="offer-cta">Khám phá ưu đãi <Icon name="plus" size={15}/></span><span className="offer-art"><Icon name={offer.icon} size={78}/></span></button>)}</div>
}

export function Home({ onOffer }) {
  const { movies, mode, user } = useCinema()
  const [tab, setTab] = useState('NOW_SHOWING')
  const [trailer, setTrailer] = useState(null)
  const shown = movies.filter((movie) => movie.status === tab).slice(0, 8)
  return <div className="cinema-home"><Hero/><QuickBooking/><section className="container section movies-section"><div className="section-heading"><MovieSwitch selected={tab} onSelect={setTab}/><a className="text-link" href={tab === 'COMING_SOON' ? '#/movies/coming-soon' : '#/movies'}>Xem tất cả phim <Icon name="plus" size={16}/></a></div><div id="home-movie-panel" role="tabpanel" aria-labelledby={`home-tab-${tab}`}><div className="movie-grid">{shown.map((movie) => <MovieCard key={movie.id} movie={movie} onTrailer={setTrailer}/>)}</div>{!shown.length && <Empty title={tab === 'COMING_SOON' && mode === 'live' ? 'Phim sắp chiếu sẽ được cập nhật' : 'Chưa có phim trong danh sách'}>Hẹn bạn trở lại với những câu chuyện mới tại BB Cinema.</Empty>}</div></section><div className="experience-strip"><div className="container experience-inner"><div><Icon name="film" size={27}/><span><strong>Màn ảnh lớn. Cảm xúc thật.</strong><small>Chất lượng hình ảnh 4K sắc nét</small></span></div><div><Icon name="sparkles" size={27}/><span><strong>Nghe từng khoảnh khắc.</strong><small>Âm thanh vòm Dolby sống động</small></span></div><div><Icon name="seat" size={27}/><span><strong>Ngồi thoải mái. Xem thật đã.</strong><small>Không gian dành cho trải nghiệm của bạn</small></span></div></div></div><section className="container section offers-section"><div className="section-heading"><div><span className="eyebrow">NIỀM VUI THÊM MỘT CHÚT</span><h2>Ưu đãi dành cho bạn</h2></div><a href="#/offers" className="text-link">Tất cả ưu đãi <Icon name="plus" size={16}/></a></div><OffersGrid onOffer={onOffer}/></section><section className="container membership-section"><div className="membership-copy"><span className="eyebrow">BB CINEMA CLUB</span><h2>Bạn mê phim.<br/>Chúng mình mê <em>chiều bạn.</em></h2><p>{user ? 'Xem lịch chiếu và chọn bộ phim cho lần đến rạp tiếp theo.' : 'Tham gia cộng đồng yêu điện ảnh để những lần gặp gỡ tại rạp luôn có thêm điều đặc biệt.'}</p><a href={user ? '#/showtimes' : mode === 'demo' ? '#/register' : '/register'} className="button button-dark"><Icon name={user ? 'calendar' : 'user'} size={18}/>{user ? 'Xem lịch chiếu' : 'Gia nhập BB Cinema'}</a>{!user && <small>Đăng ký miễn phí · Kết nối những người yêu phim</small>}</div><div className="membership-art"><div className="member-card"><CinemaLogo className="member-logo"/><span className="member-star">✳</span><div><small>YOUR PASS TO MORE</small><strong>Movie lover.</strong></div><span className="member-card-bottom">BB CINEMA CLUB <Icon name="film" size={22}/></span></div><span className="membership-floating"><Icon name="heart" size={21}/> Dành riêng cho bạn</span></div></section>{trailer && <TrailerModal movie={trailer} onClose={() => setTrailer(null)}/>}</div>
}

export function MovieCatalog({ comingSoon = false }) {
  const { movies } = useCinema()
  const [query, setQuery] = useState('')
  const [genre, setGenre] = useState('')
  const [trailer, setTrailer] = useState(null)
  const genres = [...new Set(movies.flatMap((movie) => movie.genres || []))].sort()
  const filtered = movies.filter((movie) => movie.status === (comingSoon ? 'COMING_SOON' : 'NOW_SHOWING') && normalize(movie.title).includes(normalize(query)) && (!genre || movie.genres?.includes(genre)))
  return <div className="container page-content"><div className="page-heading"><div><span className="eyebrow">MỘT VŨ TRỤ ĐIỆN ẢNH</span><h1>{comingSoon ? 'Hẹn những câu chuyện mới.' : 'Hôm nay, xem gì nhỉ?'}</h1><p>Chọn một bộ phim, giữ một cuộc hẹn, mang về thật nhiều cảm xúc.</p></div><Icon name="film" size={58}/></div><div className="catalog-toolbar"><MovieSwitch selected={comingSoon ? 'COMING_SOON' : 'NOW_SHOWING'}/><div className="catalog-filters"><label className="search-input"><Icon name="search"/><input value={query} onChange={(event) => setQuery(event.target.value)} placeholder="Tìm tên phim…" aria-label="Tìm phim trong danh sách"/></label><select value={genre} onChange={(event) => setGenre(event.target.value)} aria-label="Lọc thể loại"><option value="">Tất cả thể loại</option>{genres.map((name) => <option key={name}>{name}</option>)}</select></div></div><p className="result-count">{filtered.length} bộ phim đang chờ bạn</p><div className="movie-grid catalog-grid">{filtered.map((movie) => <MovieCard key={movie.id} movie={movie} onTrailer={setTrailer}/>)}</div>{!filtered.length && <Empty icon="search" title="Chưa có phim phù hợp">Bạn thử đổi từ khóa hoặc thể loại khác nhé.</Empty>}{trailer && <TrailerModal movie={trailer} onClose={() => setTrailer(null)}/>}</div>
}
