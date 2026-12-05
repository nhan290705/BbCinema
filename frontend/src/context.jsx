import { createContext, useCallback, useContext, useEffect, useRef, useState } from 'react'
import { api } from './api.js'
import { demoCinemas, demoMovies, defaultBanners } from './data.js'
import { loadBanners, saveBanners } from './banner-store.js'
import { createDemoSeatMap, parseTime, readLocal, readSession, remainingSeconds, uuid, writeLocal, writeSession } from './lib.js'
import { Button, Modal } from './components/ui.jsx'

const CinemaContext = createContext(null)
export const useCinema = () => useContext(CinemaContext)
export const go = (path) => { window.location.hash = path.startsWith('/') ? path : `/${path}` }

export function useRoute() {
  const read = () => (window.location.hash.slice(1) || '/').split('?')[0]
  const [route, setRoute] = useState(read)
  useEffect(() => {
    const handler = () => { setRoute(read()); window.scrollTo({ top: 0, behavior: 'instant' }) }
    window.addEventListener('hashchange', handler)
    return () => window.removeEventListener('hashchange', handler)
  }, [])
  return route
}

export function CinemaProvider({ children }) {
  const [preference, setPreference] = useState(() => ['/home', '/admin/banners', '/staff', '/manager/operations', '/admin/schedule-proposals'].includes(location.pathname) ? 'live' : new URLSearchParams(location.search).get('mode') === 'demo' ? 'demo' : readLocal('mode', 'live'))
  const [mode, setMode] = useState('loading')
  const [loading, setLoading] = useState(true)
  const [connectionError, setConnectionError] = useState('')
  const [movies, setMovies] = useState([])
  const [cinemas, setCinemas] = useState([])
  const [user, setUser] = useState(null)
  const [cinemaId, setCinemaId] = useState(() => readLocal('cinema', ''))
  const [availability, setAvailability] = useState(null)
  const [banners, setBanners] = useState(defaultBanners)
  const [bannerStatus, setBannerStatus] = useState('loading')
  const [booking, setBooking] = useState(() => readSession('booking', null))
  const [orders, setOrders] = useState([])
  const [toast, setToast] = useState(null)
  const [confirmation, setConfirmation] = useState(null)
  const toastTimer = useRef(null)
  const bootId = useRef(0)
  const confirmResolver = useRef(null)
  const notify = useCallback((message, type = 'success') => {
    clearTimeout(toastTimer.current)
    setToast({ message, type })
    toastTimer.current = setTimeout(() => setToast(null), 5000)
  }, [])

  const reloadCatalog = useCallback(async (selectedPreference = preference) => {
    const id = ++bootId.current
    setLoading(true)
    setConnectionError('')
    if (selectedPreference === 'demo') {
      setMovies(demoMovies); setCinemas(demoCinemas); setMode('demo'); setUser(null); setLoading(false)
      return
    }
    try {
      const now = await api.movies()
      if (!Array.isArray(now)) throw new Error('Máy chủ trả dữ liệu phim không hợp lệ.')
      const [soon, cinemaList, me] = await Promise.allSettled([api.movies('coming-soon'), api.cinemas(), api.me()])
      if (id !== bootId.current) return
      setMovies([...now.map((movie) => ({ ...movie, status: 'NOW_SHOWING' })), ...(soon.status === 'fulfilled' && Array.isArray(soon.value) ? soon.value.map((movie) => ({ ...movie, status: 'COMING_SOON' })) : [])])
      setCinemas(cinemaList.status === 'fulfilled' && Array.isArray(cinemaList.value) ? cinemaList.value.map((cinema) => ({ ...cinema, id: cinema.id ?? cinema.Id })) : [])
      setUser(me.status === 'fulfilled' ? me.value : null)
      setMode('live')
      if (me.status === 'rejected' && me.reason.status !== 401) setConnectionError(me.reason.message)
      const failures = [soon, cinemaList].filter((result) => result.status === 'rejected' && result.reason.status !== 401)
      if (failures.length) setConnectionError('Một phần dữ liệu chưa tải được. Bạn có thể thử kết nối lại.')
    } catch (error) {
      if (id !== bootId.current) return
      setConnectionError(error.message)
      if (selectedPreference === 'auto') { setMovies(demoMovies); setCinemas(demoCinemas); setMode('demo'); setUser(null) }
      else { setMovies([]); setCinemas([]); setMode('live'); setUser(null) }
    } finally { if (id === bootId.current) setLoading(false) }
  }, [preference])

  useEffect(() => { reloadCatalog() }, [reloadCatalog])
  useEffect(() => {
    if (cinemas.length && !cinemas.some((cinema) => String(cinema.id) === String(cinemaId))) setCinemaId(cinemas[0].id)
  }, [cinemas, cinemaId])
  useEffect(() => { if (cinemaId) writeLocal('cinema', cinemaId) }, [cinemaId])
  useEffect(() => {
    if (mode !== 'live' || !cinemaId || !cinemas.some(cinema => String(cinema.id) === String(cinemaId))) return
    let controller
    const refresh = async () => {
      controller?.abort()
      const request = new AbortController()
      controller = request
      try {
        const ids = await api.onSaleMovieIds(cinemaId, request.signal)
        if (!request.signal.aborted) setAvailability({ cinemaId, movieIds: new Set(ids.map(String)) })
      } catch {
        if (!request.signal.aborted) setAvailability(null)
      }
    }
    setAvailability(null)
    void refresh()
    window.addEventListener('focus', refresh)
    const timer = window.setInterval(refresh, 60000)
    return () => {
      controller?.abort()
      window.removeEventListener('focus', refresh)
      window.clearInterval(timer)
    }
  }, [mode, user?.id, cinemaId, cinemas])
  const canBookMovie = (movie) => !!movie && (mode === 'demo'
    ? !!cinemaId && movie.status === 'NOW_SHOWING'
    : !!availability && String(availability.cinemaId) === String(cinemaId) && availability.movieIds.has(String(movie.id)))
  useEffect(() => { writeSession('booking', booking) }, [booking])
  useEffect(() => {
    if (mode === 'loading') return
    let alive = true
    const refresh = () => loadBanners(mode, user?.role === 'ADMIN' && location.pathname === '/admin/banners').then((items) => {
      if (alive) { setBanners(items); setBannerStatus('ready') }
    }).catch(() => {
      if (alive && mode === 'live') { setBanners([]); setBannerStatus('error') }
    })
    refresh()
    const handler = (event) => { if (event.key === 'bbcinema:banner-revision') refresh() }
    window.addEventListener('storage', handler)
    const visible = () => { if (!document.hidden) refresh() }
    window.addEventListener('focus', visible)
    const timer = mode === 'live' ? setInterval(visible, 15000) : null
    return () => { alive = false; window.removeEventListener('storage', handler); window.removeEventListener('focus', visible); clearInterval(timer) }
  }, [mode, user?.role])
  useEffect(() => () => clearTimeout(toastTimer.current), [])
  const historyKey = `orders:${mode}:${user?.id || 'guest'}`
  useEffect(() => { setOrders(readLocal(historyKey, [])) }, [historyKey])

  const confirm = (options) => new Promise((resolve) => { confirmResolver.current = resolve; setConfirmation(options) })
  const resolveConfirm = (value) => { confirmResolver.current?.(value); confirmResolver.current = null; setConfirmation(null) }
  const setConnection = async (next) => {
    if (booking && remainingSeconds(booking) > 0 && next !== mode) {
      if (!await confirm({ title: 'Đổi chế độ trải nghiệm?', text: 'Phiên đặt vé hiện tại sẽ kết thúc. Bạn có thể bắt đầu một phiên mới sau khi chuyển chế độ.', label: 'Chuyển chế độ' })) return
      if (booking.mode === 'live') {
        try { await api.cancel(booking.sessionId) } catch (error) { notify(error.message, 'error'); return }
      }
      setBooking(null)
    }
    writeLocal('mode', next)
    // Gỡ lựa chọn demo trên URL khi người dùng chủ động đổi chế độ.
    if (location.search.includes('mode=')) { const url = new URL(location.href); url.searchParams.delete('mode'); history.replaceState(null, '', url) }
    if (next === preference) await reloadCatalog(next)
    else setPreference(next)
  }

  const updateBanners = async (next) => {
    try { setBanners(await saveBanners(next, mode, banners)) }
    catch (error) {
      if (mode === 'live' && error.status === 409) setBanners(await loadBanners(mode, true))
      throw error
    }
  }
  const applySession = (session, previous = booking) => {
    const next = { ...previous, ...session, mode: 'live', showtime: { ...previous?.showtime, ...session.seatMap?.showtime, showtimeId: session.seatMap?.showtime?.showtimeId ?? previous?.showtime?.showtimeId }, serverOffset: parseTime(session.serverTime).getTime() - Date.now() }
    setBooking(next)
    return next
  }

  const requireLogin = (returnTo = '/') => { writeSession('returnTo', returnTo); go('/login') }
  const beginBooking = async (movie, showtime, selectedCinemaId = cinemaId) => {
    if (mode === 'live' && user && user.role !== 'CUSTOMER') {
      throw new Error('Đăng nhập bằng tài khoản khách hàng để đặt vé.')
    }
    if (mode === 'live' && !user) {
      // Khách vãng lai được xem lịch; đến lúc chọn ghế mới cần đăng nhập, xong quay lại đúng phim này.
      notify('Vui lòng đăng nhập để chọn ghế và đặt vé.')
      requireLogin(`/movie/${movie.id}`)
      return
    }
    if (mode === 'live' && user?.role !== 'CUSTOMER') {
      notify('Chức năng đặt vé trực tuyến dành cho tài khoản khách hàng.', 'error')
      return
    }
    if (booking?.showtime?.showtimeId === showtime.showtimeId && booking.mode === mode && remainingSeconds(booking) > 0) { go('/booking/seats'); return }
    if (booking && remainingSeconds(booking) > 0) {
      if (!await confirm({ title: 'Bắt đầu lượt đặt vé mới?', text: 'Các ghế đang giữ trong lượt đặt vé trước sẽ được trả lại.', label: 'Đặt vé mới' })) return
      if (booking.mode === 'live') await api.cancel(booking.sessionId)
    }
    const cinema = cinemas.find((item) => String(item.id) === String(selectedCinemaId))
    if (!cinema) throw new Error('Vui lòng chọn rạp trước khi chọn suất chiếu.')
    const base = { movie, cinema, showtime, mode, quantities: {}, promo: '', selectedSeatIds: [] }
    if (mode === 'live') {
      const session = await api.start(showtime.showtimeId)
      applySession(session, base)
    } else {
      const seatMap = createDemoSeatMap(showtime)
      const purchased = readLocal(historyKey, []).filter((order) => order.showtime.showtimeId === showtime.showtimeId && order.status === 'DEMO_CONFIRMED').flatMap((order) => order.seats.map((seat) => seat.seatId))
      seatMap.seats = seatMap.seats.map((seat) => purchased.includes(seat.seatId) ? { ...seat, selectable: false, availability: 'BOOKED' } : seat)
      setBooking({ ...base, sessionId: uuid(), status: 'ACTIVE', sessionExpiresAt: new Date(Math.min(Date.now() + 600000, parseTime(showtime.startTime).getTime())).toISOString(), seatMap, serverOffset: 0 })
    }
    go('/booking/seats')
  }

  const holdSeats = async (selectedSeatIds) => {
    if (!booking || remainingSeconds(booking) <= 0) throw new Error('Phiên đã hết hạn. Vui lòng chọn lại suất chiếu.')
    // Đổi ghế làm báo giá và điểm đã dùng trước đó không còn đúng: bỏ để bước sau báo giá lại.
    if (booking.mode === 'live') return applySession(await api.seats(booking.sessionId, selectedSeatIds), { ...booking, quote: null, points: 0 })
    const next = { ...booking, selectedSeatIds, holdExpiresAt: booking.holdExpiresAt || new Date(Math.min(Date.now() + 300000, parseTime(booking.sessionExpiresAt).getTime())).toISOString() }
    setBooking(next)
    return next
  }
  const refreshBooking = async () => { if (booking?.mode === 'live') return applySession(await api.session(booking.sessionId)); return booking }
  const cancelBooking = async () => {
    if (!booking) return
    if (!await confirm({ title: 'Hủy lượt đặt vé?', text: 'Ghế đang giữ sẽ được trả lại. Bạn có thể đặt lại bất cứ lúc nào.', label: 'Hủy lượt đặt', danger: true })) return
    if (booking.mode === 'live') await api.cancel(booking.sessionId)
    setBooking(null); go('/'); notify('Đã hủy lượt đặt vé.')
  }
  const rememberOrder = (order) => {
    const next = [order, ...readLocal(historyKey, []).filter((item) => item.orderCode !== order.orderCode)].slice(0, 50)
    if (!writeLocal(historyKey, next)) throw new Error('Không lưu được đơn trên trình duyệt. Vui lòng cho phép lưu trữ và thử lại.')
    setOrders(next)
  }
  const logout = async () => {
    if (booking?.mode === 'live' && remainingSeconds(booking) > 0) {
      if (!await confirm({ title: 'Đăng xuất và trả lại ghế?', text: 'Lượt đặt vé đang thực hiện sẽ được hủy trước khi bạn đăng xuất.', label: 'Đăng xuất' })) return
      await api.cancel(booking.sessionId)
    }
    if (mode === 'live') {
      await api.logout()
      setBooking(null)
      window.location.replace('/login')
      return
    }
    setUser(null); setBooking(null); go('/'); notify('Đã đăng xuất. Hẹn gặp bạn ở suất chiếu tiếp theo!')
  }
  return <CinemaContext.Provider value={{ mode, loading, connectionError, movies, cinemas, user, setUser, cinemaId, setCinemaId, canBookMovie, banners, bannerStatus, updateBanners, booking, setBooking, orders, rememberOrder, notify, confirm, setConnection, reloadCatalog, requireLogin, beginBooking, holdSeats, refreshBooking, cancelBooking, applySession, logout }}>
    {children}
    {toast && <div className={`toast toast-${toast.type}`} role={toast.type === 'error' ? 'alert' : 'status'}><span>{toast.type === 'error' ? '!' : '✓'}</span>{toast.message}<button onClick={() => setToast(null)} aria-label="Đóng thông báo">×</button></div>}
    {confirmation && <Modal title={confirmation.title} onClose={() => resolveConfirm(false)}><p className="modal-copy">{confirmation.text}</p><div className="modal-actions"><Button variant="secondary" onClick={() => resolveConfirm(false)}>Quay lại</Button><Button variant={confirmation.danger ? 'danger' : 'primary'} onClick={() => resolveConfirm(true)}>{confirmation.label || 'Xác nhận'}</Button></div></Modal>}
  </CinemaContext.Provider>
}

