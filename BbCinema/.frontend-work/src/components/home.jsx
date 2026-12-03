import { useEffect, useRef, useState } from 'react'
import { go, useCinema } from '../context.jsx'
import { offers } from '../data.js'
import { createDemoSchedule, dateKey, normalize } from '../lib.js'
import { api } from '../api.js'
import { AgeBadge, Button, Empty, Icon, Image } from './ui.jsx'
import { TrailerModal } from './layout.jsx'

export function MovieCard({ movie, onTrailer }) {
  const soon = movie.status === 'COMING_SOON'
  return <article className="movie-card"><div className="movie-poster"><a href={`#/movie/${movie.id}`} tabIndex={-1} aria-hidden="true"><Image src={movie.posterUrl} alt={movie.title}/></a><div className="poster-badges"><AgeBadge age={movie.ageRating}/>{movie.score && <span className="score"><Icon name="star" size={13}/>{movie.score}</span>}</div><button className="poster-play" aria-label={`Xem trailer ${movie.title}`} onClick={() => onTrailer(movie)}><Icon name="play" size={22}/></button><span className="poster-format">2D DIGITAL</span></div><div className="movie-meta">{movie.genres?.slice(0, 2).join(' / ') || 'Điện ảnh'}<span>·</span>{movie.durationMinutes} phút</div><h3><a href={`#/movie/${movie.id}`}>{movie.title}</a></h3><a className={`button ${soon ? 'button-secondary' : 'button-ticket'}`} href={`#/movie/${movie.id}`}>{!soon && <Icon name="ticket" size={17}/>} {soon ? 'Xem chi tiết' : 'Đặt vé'}</a></article>
}

function Hero() {
  const { banners, movies } = useCinema()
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
  if (!length) return <section className="hero-empty container"><span className="eyebrow">CHÀO MỪNG ĐẾN BB CINEMA</span><h1>Màn ảnh lớn.<br/>Cảm xúc trọn vẹn.</h1><a href="#/movies" className="button button-primary"><Icon name="ticket"/> Khám phá phim</a></section>
  return <><section className="hero-wrap" aria-roledescription="trình chiếu" aria-label="Phim nổi bật" onMouseEnter={() => setHovered(true)} onMouseLeave={() => setHovered(false)} onFocusCapture={() => setHovered(true)} onBlurCapture={(event) => { if (!event.currentTarget.contains(event.relatedTarget)) setHovered(false) }} onTouchStart={(event) => { touch.current = event.changedTouches[0].clientX }} onTouchEnd={(event) => { const diff = touch.current - event.changedTouches[0].clientX; if (Math.abs(diff) > 60) setIndex((value) => (value + (diff > 0 ? 1 : length - 1)) % length) }}><div className="hero-track" style={{ transform: `translateX(-${current * 100}%)` }}>{active.map((banner, i) => {
    const movie = movies.find((item) => String(item.id) === String(banner.movieId))
    return <article className={`hero-slide hero-${banner.tone || 'sand'}`} key={banner.id} aria-hidden={current !== i}><Image src={banner.image} alt="" className="hero-image" loading={i === 0 ? 'eager' : 'lazy'} fetchPriority={i === 0 ? 'high' : 'auto'}/><div className="hero-shade"/><div className="container hero-content"><span className="hero-eyebrow"><span/> {banner.eyebrow || 'TÂM ĐIỂM ĐIỆN ẢNH'}</span><div className="hero-title"><span className="hero-wordmark">{banner.id === 'banner-dune' ? 'D U N E' : 'BB CINEMA PRESENTS'}</span><h1>{banner.title}<span>{banner.subtitle}</span></h1></div><p>{banner.description}</p><div className="hero-meta"><AgeBadge age={movie?.ageRating || banner.badge || 'P'}/><span>{banner.meta || movie?.genres?.join(' · ') || 'Trải nghiệm điện ảnh tại BB Cinema'}</span><span className="hero-quality">4K · DOLBY 7.1</span></div><div className="hero-buttons"><a tabIndex={i === current ? 0 : -1} className="button button-primary" href={movie ? `#/movie/${movie.id}` : '#/movies'}><Icon name="ticket"/>Đặt vé ngay</a>{movie && <button tabIndex={i === current ? 0 : -1} className="hero-trailer" onClick={() => setTrailer(movie)}><span><Icon name="play" size={17}/></span>Xem trailer</button>}</div></div><span className="hero-side-label">THE BIG SCREEN EXPERIENCE</span></article>
  })}</div><div className="container hero-bottom"><div className="hero-pagination"><span>{String(current + 1).padStart(2, '0')}</span><div className="hero-dots">{active.map((banner, i) => <button key={banner.id} aria-label={`Chuyển đến banner ${i + 1}: ${banner.title}`} aria-pressed={current === i} className={current === i ? 'active' : ''} onClick={() => setIndex(i)}/>)}</div><span>{String(length).padStart(2, '0')}</span></div><div className="hero-controls"><button className="icon-button" onClick={() => setPaused(!paused)} aria-label={paused ? 'Phát tự động banner' : 'Tạm dừng banner'}><Icon name={paused ? 'play' : 'pause'} size={16}/></button><button className="icon-button previous" onClick={() => setIndex((current + length - 1) % length)} aria-label="Banner trước"><Icon name="chevron"/></button><button className="icon-button" onClick={() => setIndex((current + 1) % length)} aria-label="Banner tiếp theo"><Icon name="chevron"/></button></div></div></section>{trailer && <TrailerModal movie={trailer} onClose={() => setTrailer(null)}/>}</>
}

export function QuickBooking() {
  const { movies, cinemas, cinemaId, setCinemaId, mode, notify, beginBooking, requireLogin } = useCinema()
  const [movieId, setMovieId] = useState('')
  const [schedule, setSchedule] = useState(null)
  const [date, setDate] = useState('')
  const [showtimeId, setShowtimeId] = useState('')
  const [busy, setBusy] = useState(false)
  const [scheduleLoading, setScheduleLoading] = useState(false)
  useEffect(() => {
    let alive = true
    setSchedule(null); setDate(''); setShowtimeId('')
    if (!movieId || !cinemaId) return
    setScheduleLoading(true)
    const load = mode === 'demo' ? Promise.resolve(createDemoSchedule(movieId, cinemaId)) : api.schedule(cinemaId, movieId)
    load.then((value) => { if (alive) { setSchedule(value); setDate(value.dates[0]?.date || '') } }).catch((error) => { if (alive) notify(error.message, 'error') }).finally(() => { if (alive) setScheduleLoading(false) })
    return () => { alive = false }
  }, [movieId, cinemaId, mode, notify])
  const times = schedule?.dates.find((day) => day.date === date)?.groups.flatMap((group) => group.showtimes) || []
  const submit = async () => {
    if (!cinemas.length) { requireLogin('/showtimes'); return }
    if (!movieId) { notify('Chọn bộ phim bạn muốn xem trước nhé.', 'error'); return }
    if (!showtimeId) { go(`/movie/${movieId}`); return }
    setBusy(true)
    try { await beginBooking(movies.find((movie) => String(movie.id) === String(movieId)), times.find((time) => String(time.showtimeId) === String(showtimeId))) } catch (error) { notify(error.message, 'error') } finally { setBusy(false) }
  }
  return <div className="container quick-booking"><div className="quick-label"><span className="quick-icon"><Icon name="ticket" size={24}/></span><span><strong>Đặt vé nhanh</strong><small>Chạm nhẹ. Có vé ngay.</small></span></div><div className="quick-fields"><label><span>Phim bạn muốn xem</span><select aria-label="Chọn phim đặt vé nhanh" value={movieId} onChange={(event) => setMovieId(event.target.value)}><option value="">Chọn phim</option>{movies.filter((movie) => movie.status === 'NOW_SHOWING').map((movie) => <option key={movie.id} value={movie.id}>{movie.title}</option>)}</select></label><label><span>Rạp chiếu</span><select aria-label="Chọn rạp đặt vé nhanh" value={cinemaId} onChange={(event) => setCinemaId(event.target.value)}>{!cinemas.length && <option value="">Đăng nhập để chọn rạp</option>}{cinemas.map((cinema) => <option key={cinema.id} value={cinema.id}>{cinema.cinemaName}</option>)}</select></label><label><span>Ngày chiếu</span><select aria-label="Chọn ngày đặt vé nhanh" value={date} disabled={!schedule || scheduleLoading} onChange={(event) => { setDate(event.target.value); setShowtimeId('') }}><option value="">{scheduleLoading ? 'Đang tải…' : schedule && !schedule.dates.length ? 'Chưa có lịch' : 'Chọn ngày'}</option>{schedule?.dates.map((day) => <option key={day.date} value={day.date}>{day.date === dateKey() ? 'Hôm nay' : day.date.split('-').reverse().slice(0, 2).join('/')}</option>)}</select></label><label><span>Suất chiếu</span><select aria-label="Chọn suất đặt vé nhanh" value={showtimeId} disabled={!times.length} onChange={(event) => setShowtimeId(event.target.value)}><option value="">Chọn giờ</option>{times.map((time) => <option key={time.showtimeId} value={time.showtimeId}>{time.startTime.slice(11, 16)} · {time.auditoriumName}</option>)}</select></label></div><Button icon="ticket" onClick={submit} busy={busy}>Đặt vé</Button></div>
}

export function OffersGrid({ onOffer }) {
  return <div className="offers-grid">{offers.map((offer) => <button className={`offer-card offer-${offer.theme}`} key={offer.id} onClick={() => onOffer(offer)}><span className="offer-kicker">{offer.label}</span><h3>{offer.title.split('\n').map((part) => <span key={part}>{part}</span>)}</h3><p>{offer.text}</p><span className="offer-cta">Khám phá ưu đãi <Icon name="plus" size={15}/></span><span className="offer-art"><Icon name={offer.icon} size={78}/></span></button>)}</div>
}

export function Home({ onOffer }) {
  const { movies, mode } = useCinema()
  const [tab, setTab] = useState('NOW_SHOWING')
  const [trailer, setTrailer] = useState(null)
  const shown = movies.filter((movie) => movie.status === tab).slice(0, 5)
  return <><Hero/><QuickBooking/><section className="container section movies-section"><div className="section-heading"><div><span className="eyebrow">CÂU CHUYỆN NÀO DÀNH CHO BẠN?</span><div className="movie-tabs" role="tablist" aria-label="Trạng thái phim"><button role="tab" aria-selected={tab === 'NOW_SHOWING'} className={tab === 'NOW_SHOWING' ? 'active' : ''} onClick={() => setTab('NOW_SHOWING')}>Đang chiếu<span>{movies.filter((movie) => movie.status === 'NOW_SHOWING').length}</span></button><button role="tab" aria-selected={tab === 'COMING_SOON'} className={tab === 'COMING_SOON' ? 'active' : ''} onClick={() => setTab('COMING_SOON')}>Sắp chiếu</button></div></div><a className="text-link" href={tab === 'COMING_SOON' ? '#/movies/coming-soon' : '#/movies'}>Xem tất cả phim <Icon name="plus" size={16}/></a></div><div className="movie-grid">{shown.map((movie) => <MovieCard key={movie.id} movie={movie} onTrailer={setTrailer}/>)}</div>{!shown.length && <Empty title={tab === 'COMING_SOON' && mode === 'live' ? 'Phim sắp chiếu sẽ được cập nhật' : 'Chưa có phim trong danh sách'}>Hẹn bạn trở lại với những câu chuyện mới tại BB Cinema.</Empty>}</section><div className="experience-strip"><div className="container experience-inner"><div><Icon name="film" size={27}/><span><strong>Màn ảnh lớn. Cảm xúc thật.</strong><small>Chất lượng hình ảnh 4K sắc nét</small></span></div><div><Icon name="sparkles" size={27}/><span><strong>Nghe từng khoảnh khắc.</strong><small>Âm thanh vòm Dolby sống động</small></span></div><div><Icon name="seat" size={27}/><span><strong>Ngồi thoải mái. Xem thật đã.</strong><small>Không gian dành cho trải nghiệm của bạn</small></span></div></div></div><section className="container section offers-section"><div className="section-heading"><div><span className="eyebrow">NIỀM VUI THÊM MỘT CHÚT</span><h2>Ưu đãi dành cho bạn<span className="title-spark">✳</span></h2></div><a href="#/offers" className="text-link">Tất cả ưu đãi <Icon name="plus" size={16}/></a></div><OffersGrid onOffer={onOffer}/></section><section className="container membership-section"><div className="membership-copy"><span className="eyebrow">BB CINEMA CLUB</span><h2>Bạn mê phim.<br/>Chúng mình mê <em>chiều bạn.</em></h2><p>Tham gia cộng đồng yêu điện ảnh để những lần gặp gỡ tại rạp luôn có thêm điều đặc biệt.</p><a href="#/register" className="button button-dark"><Icon name="user" size={18}/>Gia nhập BB Cinema</a><small>Đăng ký miễn phí · Kết nối những người yêu phim</small></div><div className="membership-art"><div className="member-card"><span className="member-logo">BB<span>CINEMA</span></span><span className="member-star">✳</span><div><small>YOUR PASS TO MORE</small><strong>Movie lover.</strong></div><span className="member-card-bottom">BB CINEMA CLUB <Icon name="film" size={22}/></span></div><span className="membership-floating"><Icon name="heart" size={21}/> Dành riêng cho bạn</span></div></section>{trailer && <TrailerModal movie={trailer} onClose={() => setTrailer(null)}/>}</>
}

export function MovieCatalog({ comingSoon = false }) {
  const { movies } = useCinema()
  const [query, setQuery] = useState('')
  const [genre, setGenre] = useState('')
  const [trailer, setTrailer] = useState(null)
  const genres = [...new Set(movies.flatMap((movie) => movie.genres || []))].sort()
  const filtered = movies.filter((movie) => movie.status === (comingSoon ? 'COMING_SOON' : 'NOW_SHOWING') && normalize(movie.title).includes(normalize(query)) && (!genre || movie.genres?.includes(genre)))
  return <div className="container page-content"><div className="page-heading"><div><span className="eyebrow">MỘT VŨ TRỤ ĐIỆN ẢNH</span><h1>{comingSoon ? 'Hẹn những câu chuyện mới.' : 'Hôm nay, xem gì nhỉ?'}</h1><p>Chọn một bộ phim, giữ một cuộc hẹn, mang về thật nhiều cảm xúc.</p></div><Icon name="film" size={58}/></div><div className="catalog-toolbar"><div className="pill-tabs"><a className={!comingSoon ? 'active' : ''} href="#/movies">Đang chiếu</a><a className={comingSoon ? 'active' : ''} href="#/movies/coming-soon">Sắp chiếu</a></div><div className="catalog-filters"><label className="search-input"><Icon name="search"/><input value={query} onChange={(event) => setQuery(event.target.value)} placeholder="Tìm tên phim…" aria-label="Tìm phim trong danh sách"/></label><select value={genre} onChange={(event) => setGenre(event.target.value)} aria-label="Lọc thể loại"><option value="">Tất cả thể loại</option>{genres.map((name) => <option key={name}>{name}</option>)}</select></div></div><p className="result-count">{filtered.length} bộ phim đang chờ bạn</p><div className="movie-grid catalog-grid">{filtered.map((movie) => <MovieCard key={movie.id} movie={movie} onTrailer={setTrailer}/>)}</div>{!filtered.length && <Empty icon="search" title="Chưa có phim phù hợp">Bạn thử đổi từ khóa hoặc thể loại khác nhé.</Empty>}{trailer && <TrailerModal movie={trailer} onClose={() => setTrailer(null)}/>}</div>
}
