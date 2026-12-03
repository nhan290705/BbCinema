import { useEffect, useRef, useState } from 'react'
import { api } from '../api.js'
import { go, useCinema } from '../context.jsx'
import { createDemoSchedule, dateKey, normalize, vietnamDate } from '../lib.js'
import { AgeBadge, Button, Empty, Icon, Image, Loading } from './ui.jsx'
import { DemoNotice, PageHeading, TrailerModal } from './layout.jsx'

export function SchedulePicker({ movie, inline = false }) {
  const { cinemas, cinemaId, setCinemaId, mode, user, requireLogin, beginBooking, notify } = useCinema()
  const [schedule, setSchedule] = useState(null)
  const [date, setDate] = useState('')
  const [loading, setLoading] = useState(false)
  const [error, setError] = useState('')
  const [busy, setBusy] = useState('')
  const [revision, setRevision] = useState(0)
  useEffect(() => {
    let alive = true
    setSchedule(null); setError(''); setDate('')
    if (!movie || !cinemaId || (mode === 'live' && !user)) return
    setLoading(true)
    const promise = mode === 'demo' ? Promise.resolve(createDemoSchedule(movie.id, cinemaId)) : api.schedule(cinemaId, movie.id)
    promise.then((value) => { if (alive) { setSchedule(value); setDate(value.dates?.[0]?.date || '') } }).catch((failure) => { if (alive) setError(failure.message) }).finally(() => { if (alive) setLoading(false) })
    return () => { alive = false }
  }, [movie?.id, cinemaId, mode, user, revision])
  const cinema = cinemas.find((item) => String(item.id) === String(cinemaId))
  const day = schedule?.dates?.find((item) => item.date === date)
  const select = async (showtime) => {
    setBusy(showtime.showtimeId)
    try { await beginBooking(movie, showtime) } catch (failure) { notify(failure.message, 'error') } finally { setBusy('') }
  }
  return <section className={`schedule-picker ${inline ? 'schedule-inline' : ''}`} id="schedule"><div className="schedule-heading"><div><span className="eyebrow">CHỌN MỘT CUỘC HẸN</span><h2>Lịch chiếu & đặt vé</h2></div><label className="schedule-cinema"><Icon name="pin"/><select aria-label="Chọn rạp xem lịch chiếu" value={cinemaId} onChange={(event) => setCinemaId(event.target.value)}>{!cinemas.length && <option value="">Chọn rạp</option>}{cinemas.map((item) => <option key={item.id} value={item.id}>{item.cinemaName}</option>)}</select></label></div>{mode === 'demo' && <DemoNotice compact/>}{mode === 'live' && !user ? <Empty icon="lock" title="Đăng nhập để xem suất chiếu" action={<Button onClick={() => requireLogin(`/movie/${movie.id}`)}>Đăng nhập</Button>}>Chọn ghế đẹp và giữ vé cho bộ phim bạn yêu thích.</Empty> : loading ? <Loading text="Đang tìm suất chiếu cho bạn…"/> : error ? <Empty icon="info" title="Chưa tải được lịch chiếu" action={<Button variant="secondary" onClick={() => setRevision((value) => value + 1)}>Thử lại</Button>}>{error}</Empty> : !schedule?.dates?.length ? <Empty icon="calendar" title="Chưa có suất chiếu tại rạp này">Thử chọn một rạp khác hoặc ghé lại sau nhé.</Empty> : <><div className="date-tabs" role="tablist" aria-label="Ngày chiếu phim">{schedule.dates.map((item) => <button role="tab" key={item.date} aria-selected={date === item.date} className={date === item.date ? 'active' : ''} onClick={() => setDate(item.date)}><span>{item.date === dateKey() ? 'Hôm nay' : vietnamDate(item.date, { weekday: 'short' }).split(',')[0]}</span><strong>{vietnamDate(item.date)}</strong></button>)}</div><div className="schedule-location"><Icon name="pin" size={18}/><span><strong>{cinema?.cinemaName}</strong><small>{cinema?.address}</small></span></div>{day?.groups.map((group, index) => <div className="showtime-group" key={`${group.format}-${index}`}><div className="showtime-format"><strong>{group.format || '2D'}</strong><span>{group.languageType}</span></div><div className="time-grid">{group.showtimes.map((showtime) => <button key={showtime.showtimeId} className="time-button" disabled={!!busy || showtime.availableSeats === 0} onClick={() => select(showtime)}><strong>{busy === showtime.showtimeId ? '…' : showtime.startTime.slice(11, 16)}</strong><span>{showtime.availableSeats === 0 ? 'Hết ghế' : `${showtime.availableSeats} ghế trống`}</span>{showtime.lateNight && <small>Suất khuya</small>}</button>)}</div></div>)}<p className="schedule-note"><Icon name="info" size={15}/>Giờ hiển thị là giờ Việt Nam. Vui lòng có mặt tại rạp trước giờ chiếu 15 phút.</p></>}</section>
}

export function MovieDetail({ id }) {
  const { movies, mode } = useCinema()
  const movie = movies.find((item) => String(item.id) === String(id))
  const [trailer, setTrailer] = useState(false)
  const scheduleRef = useRef(null)
  if (!movie) return <div className="container page-content"><Empty title="Không tìm thấy bộ phim" action={<a href="#/movies" className="button button-primary">Khám phá phim khác</a>}>Phim có thể đã được thay đổi hoặc gỡ khỏi danh sách.</Empty></div>
  const soon = movie.status === 'COMING_SOON'
  return <><div className="detail-backdrop">{movie.backdrop && <Image src={movie.backdrop} alt=""/>}<div/></div><div className="container movie-detail"><nav className="breadcrumbs" aria-label="Vị trí trang"><a href="#/">Trang chủ</a><span>/</span><a href="#/movies">Phim</a><span>/</span><span>{movie.title}</span></nav><section className="detail-hero"><div className="detail-poster"><Image src={movie.posterUrl} alt={`Poster ${movie.title}`}/><button onClick={() => setTrailer(true)}><Icon name="play" size={18}/>Xem trailer</button></div><div className="detail-info"><span className="eyebrow">{soon ? 'SẮP GẶP BẠN TẠI RẠP' : 'ĐANG CHIẾU TẠI BB CINEMA'}</span><h1>{movie.title}</h1><span className="original-title">{movie.originalTitle || 'BB CINEMA · THE BIG SCREEN EXPERIENCE'}</span><div className="detail-meta"><AgeBadge age={movie.ageRating}/><span><Icon name="clock" size={17}/>{movie.durationMinutes} phút</span><span>2D DIGITAL</span>{movie.score && <span className="detail-score"><Icon name="star" size={17}/>{movie.score}<small>/ 10</small></span>}</div><div className="genre-tags">{movie.genres?.map((genre) => <span key={genre}>{genre}</span>)}</div><dl className="detail-credits">{movie.director && <><dt>Đạo diễn</dt><dd>{movie.director}</dd></>}{movie.castList && <><dt>Diễn viên</dt><dd>{movie.castList}</dd></>}{movie.language && <><dt>Ngôn ngữ</dt><dd>{movie.language}</dd></>}<dt>Phân loại</dt><dd>{movie.ageRating === 'P' ? 'Phù hợp với mọi lứa tuổi' : movie.ageRating === 'K' ? 'Khán giả dưới 13 tuổi xem cùng người giám hộ' : `Dành cho khán giả từ ${movie.ageRating?.replace('T', '')} tuổi trở lên`}</dd></dl><h3>Nội dung phim</h3><p className="movie-description">{movie.description || 'Thông tin nội dung chi tiết của bộ phim đang được cập nhật. Khám phá trailer và chọn suất chiếu phù hợp cùng BB Cinema.'}</p>{mode === 'demo' && <span className="sample-label">Thông tin phim trong danh mục trải nghiệm</span>}{!soon && <Button icon="ticket" onClick={() => scheduleRef.current?.scrollIntoView({ behavior: 'smooth', block: 'start' })}>Chọn suất & đặt vé</Button>}{soon && <div className="notice"><Icon name="calendar"/><span>Lịch chiếu sẽ được cập nhật khi phim mở bán vé.</span></div>}</div></section>{!soon && <div ref={scheduleRef} className="detail-schedule"><SchedulePicker movie={movie}/></div>}<section className="detail-bottom-note"><Icon name="heart" size={25}/><h3>Một bộ phim. Nhiều cảm xúc.</h3><p>Chúc bạn có một buổi xem phim thật đáng nhớ tại BB Cinema.</p></section></div>{trailer && <TrailerModal movie={movie} onClose={() => setTrailer(false)}/>}</>
}

export function Showtimes() {
  const { movies } = useCinema()
  const [id, setId] = useState('')
  const [query, setQuery] = useState('')
  const nowShowing = movies.filter((movie) => movie.status === 'NOW_SHOWING')
  const selected = nowShowing.find((movie) => String(movie.id) === id) || nowShowing[0]
  return <div className="container page-content"><PageHeading eyebrow="HẸN NHAU TRƯỚC MÀN ẢNH LỚN" title="Chọn giờ. Giữ cuộc hẹn.">Lịch chiếu phù hợp, ghế ngồi yêu thích, một buổi xem phim trọn vẹn.</PageHeading>{!nowShowing.length ? <Empty icon="calendar" title="Lịch chiếu đang được cập nhật"/> : <div className="schedule-layout"><aside className="schedule-movies"><label className="search-input"><Icon name="search" size={18}/><input aria-label="Tìm phim trong lịch chiếu" value={query} onChange={(event) => setQuery(event.target.value)} placeholder="Tìm phim…"/></label>{nowShowing.filter((movie) => normalize(movie.title).includes(normalize(query))).map((movie) => <button className={selected?.id === movie.id ? 'selected' : ''} key={movie.id} onClick={() => setId(String(movie.id))}><Image src={movie.posterUrl} alt=""/><span><AgeBadge age={movie.ageRating}/><strong>{movie.title}</strong><small>{movie.durationMinutes} phút</small></span></button>)}</aside><div className="schedule-main"><div className="selected-movie-heading"><Image src={selected.posterUrl} alt=""/><div><span className="eyebrow">PHIM BẠN CHỌN</span><h2>{selected.title}</h2><a href={`#/movie/${selected.id}`} className="text-link">Thông tin phim</a></div></div><SchedulePicker movie={selected}/></div></div>}</div>
}

export function Cinemas() {
  const { cinemas, cinemaId, setCinemaId, mode, requireLogin, notify } = useCinema()
  const [query, setQuery] = useState('')
  const filtered = cinemas.filter((cinema) => normalize(`${cinema.cinemaName} ${cinema.address}`).includes(normalize(query)))
  return <div className="container page-content"><PageHeading eyebrow="ĐIỂM HẸN CỦA NHỮNG NGƯỜI YÊU PHIM" title="Một rạp gần bạn.">Không gian thoải mái, màn ảnh sống động, những cuộc hẹn đáng nhớ.</PageHeading>{mode === 'demo' && <DemoNotice/>}<label className="search-input cinema-search"><Icon name="search"/><input value={query} onChange={(event) => setQuery(event.target.value)} placeholder="Tìm rạp, tỉnh thành hoặc địa chỉ…" aria-label="Tìm rạp chiếu"/></label><div className="cinema-grid">{filtered.map((cinema, index) => <article className="cinema-card" key={cinema.id}><div className={`cinema-visual cinema-visual-${index % 3}`}><span className="cinema-marquee">BB CINEMA</span><div className="cinema-screen-art"><Icon name="play" size={29}/></div><div className="cinema-seats-art">{Array.from({ length: 10 }, (_, i) => <i key={i}/>)}</div>{String(cinema.id) === String(cinemaId) && <span className="cinema-selected"><Icon name="check" size={13}/>Rạp của bạn</span>}</div><div className="cinema-card-body"><span className="eyebrow">{cinema.city || 'ĐIỂM HẸN ĐIỆN ẢNH'}</span><h2>{cinema.cinemaName}</h2><p><Icon name="pin" size={18}/>{cinema.address}</p>{cinema.hotline && <p><Icon name="phone" size={17}/>{cinema.hotline}</p>}<div className="cinema-tags"><span>2D Digital</span><span>Dolby 7.1</span>{cinema.rooms && <span>{cinema.rooms} phòng chiếu</span>}</div><Button icon="calendar" onClick={() => { setCinemaId(cinema.id); notify(`Đã chọn ${cinema.cinemaName}`); go('/showtimes') }}>Xem lịch chiếu</Button></div></article>)}</div>{!filtered.length && <Empty icon="pin" title={mode === 'live' && !cinemas.length ? 'Đăng nhập để khám phá hệ thống rạp' : 'Chưa tìm thấy rạp phù hợp'} action={mode === 'live' && !cinemas.length ? <Button onClick={() => requireLogin('/cinemas')}>Đăng nhập</Button> : null}>Tìm kiếm một địa chỉ khác hoặc chọn rạp từ thanh điều hướng.</Empty>}</div>
}
