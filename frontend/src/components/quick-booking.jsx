import { useEffect, useState } from 'react'
import { api } from '../api.js'
import { useCinema } from '../context.jsx'
import { createDemoSchedule, dateKey, vietnamDate } from '../lib.js'
import { Button, Icon } from './ui.jsx'

/** Mua vé nhanh: Phim → Rạp → Ngày → Suất, rồi vào thẳng bước chọn ghế (khách chưa đăng nhập sẽ được mời đăng nhập). */
export function QuickBooking() {
  const { movies, cinemas, cinemaId, setCinemaId, mode, beginBooking, notify } = useCinema()
  const showing = movies.filter((movie) => movie.status === 'NOW_SHOWING')
  const [movieId, setMovieId] = useState('')
  const [schedule, setSchedule] = useState(null)
  const [date, setDate] = useState('')
  const [showtimeId, setShowtimeId] = useState('')
  const [loading, setLoading] = useState(false)
  const [error, setError] = useState('')
  const [busy, setBusy] = useState(false)
  const movie = showing.find((item) => String(item.id) === String(movieId))

  useEffect(() => {
    let alive = true
    setSchedule(null); setDate(''); setShowtimeId(''); setError('')
    if (!movie || !cinemaId) return
    setLoading(true)
    const promise = mode === 'demo' ? Promise.resolve(createDemoSchedule(movie.id, cinemaId)) : api.schedule(cinemaId, movie.id)
    promise.then((value) => { if (alive) { setSchedule(value); setDate(value.dates?.[0]?.date || '') } })
      .catch((failure) => { if (alive) setError(failure.message) })
      .finally(() => { if (alive) setLoading(false) })
    return () => { alive = false }
  }, [movie?.id, cinemaId, mode])

  const day = schedule?.dates?.find((item) => item.date === date)
  const times = (day?.groups || []).flatMap((group) => group.showtimes.map((showtime) => ({ ...showtime, format: group.format })))
  const chosen = times.find((item) => String(item.showtimeId) === String(showtimeId))
  const status = !movie ? 'Chọn phim để xem suất chiếu.' : loading ? 'Đang tìm suất chiếu…' : error
    ? error : schedule && !schedule.dates?.length ? 'Phim chưa có suất tại rạp này. Thử rạp khác nhé.' : ''

  const submit = async (event) => {
    event.preventDefault()
    if (!movie || !chosen) return
    setBusy(true)
    try { await beginBooking(movie, chosen) } catch (failure) { notify(failure.message, 'error') } finally { setBusy(false) }
  }

  return <section className="container quick-booking" aria-labelledby="quick-booking-title">
    <form className="quick-booking-card" onSubmit={submit}>
      <h2 id="quick-booking-title"><Icon name="ticket" size={20}/>Mua vé nhanh</h2>
      <label><span>Phim</span><select value={movieId} onChange={(event) => setMovieId(event.target.value)}>
        <option value="">Chọn phim</option>
        {showing.map((item) => <option key={item.id} value={item.id}>{item.title}</option>)}</select></label>
      <label><span>Rạp</span><select value={cinemaId || ''} onChange={(event) => setCinemaId(event.target.value)}>
        {!cinemas.length && <option value="">Chọn rạp</option>}
        {cinemas.map((item) => <option key={item.id} value={item.id}>{item.cinemaName}</option>)}</select></label>
      <label><span>Ngày</span><select value={date} disabled={!schedule?.dates?.length} onChange={(event) => { setDate(event.target.value); setShowtimeId('') }}>
        {!schedule?.dates?.length && <option value="">Chọn ngày</option>}
        {schedule?.dates?.map((item) => <option key={item.date} value={item.date}>{item.date === dateKey() ? 'Hôm nay, ' : ''}{vietnamDate(item.date, { weekday: 'short' })}</option>)}</select></label>
      <label><span>Suất</span><select value={showtimeId} disabled={!times.length} onChange={(event) => setShowtimeId(event.target.value)}>
        <option value="">{times.length ? 'Chọn suất' : 'Chọn suất chiếu'}</option>
        {times.map((item) => <option key={item.showtimeId} value={item.showtimeId} disabled={item.availableSeats === 0}>
          {item.startTime.slice(11, 16)} · {item.format || '2D'} · {item.availableSeats === 0 ? 'hết ghế' : `${item.availableSeats} ghế trống`}</option>)}</select></label>
      <Button type="submit" icon="ticket" busy={busy} disabled={!chosen}>Đặt vé</Button>
      <p className="quick-booking-status" role="status">{status}</p>
    </form>
  </section>
}
