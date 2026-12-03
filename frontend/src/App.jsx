import { useEffect, useState } from 'react'
import { CinemaProvider, useCinema, useRoute } from './context.jsx'
import { Footer, Header } from './components/layout.jsx'
import { Home, MovieCatalog } from './components/home.jsx'
import { Cinemas, MovieDetail, Showtimes } from './components/schedule.jsx'
import { BookingPage } from './components/booking.jsx'
import { CustomerNotifications, PasswordRecovery } from './components/customer.jsx'
import { Account, Auth, TicketDetail, Tickets } from './components/account.jsx'
import { BannerAdmin } from './components/admin.jsx'
import { Connection, InfoPage, OfferModal, Offers } from './components/info.jsx'
import { Empty, Loading } from './components/ui.jsx'
import { StaffWorkspace } from './components/staff.jsx'
import { AdminScheduleProposals, ManagerWorkspace } from './components/manager.jsx'
import './App.css'
import './customer-mint.css'

function CinemaApp() {
  const route = useRoute()
  const { loading, user, mode, connectionError, reloadCatalog } = useCinema()
  const [offer, setOffer] = useState(null)
  const authRoute = route === '/login' || route === '/register'
  const authDestination = user ? (route === '/register' && user.role === 'CUSTOMER' ? '#/account' : '#/') : null
  useEffect(() => {
    if (!loading && authRoute && authDestination) window.location.replace(authDestination)
  }, [loading, authRoute, authDestination])
  useEffect(() => {
    const names = { '/': 'Phim hay. Cảm xúc thật.', '/movies': 'Phim đang chiếu', '/movies/coming-soon': 'Phim sắp chiếu', '/showtimes': 'Lịch chiếu', '/cinemas': 'Hệ thống rạp', '/offers': 'Ưu đãi', '/login': 'Đăng nhập', '/register': 'Đăng ký', '/tickets': 'Vé của tôi', '/account': 'Tài khoản', '/admin/banners': 'Quản lý banner' }
    if (['/admin/banners', '/admin/schedule-proposals', '/manager/operations'].includes(location.pathname)) return
    if (location.pathname === '/staff') { document.title = 'Trang nhân viên | BB Cinema'; return }
    if (location.pathname === '/manager/operations') { document.title = 'Điều phối nhân viên | BB Cinema'; return }
    document.title = `${names[route] || 'Trải nghiệm điện ảnh'} | BB Cinema`
    setOffer(null)
    document.getElementById('main-content')?.focus({ preventScroll: true })
  }, [route])
  if (location.pathname === '/admin/banners') {
    return <main className="admin-banner-content" aria-label="Quản lý banner">
      {loading ? <Loading/> : <BannerAdmin inWorkspace/>}
    </main>
  }
  if (location.pathname === '/staff') return <StaffWorkspace/>
  if (location.pathname === '/manager/operations') return <ManagerWorkspace/>
  if (location.pathname === '/admin/schedule-proposals') return <AdminScheduleProposals/>
  if (route === '/admin/banners' && mode === 'live') {
    return <main className="container page-content"><Empty title="Quản lý banner trang chủ"
      action={<a className="button button-primary" href={user?.role === 'ADMIN' ? '/admin/banners' : '/login'}>
        {user?.role === 'ADMIN' ? 'Mở trang quản trị banner' : 'Đăng nhập quản trị'}
      </a>}/></main>
  }
  if (location.pathname === '/home' && loading) return <main><Loading/></main>
  if (location.pathname === '/home' && !loading && mode === 'live' && !user) {
    return <main className="container page-content">
      {connectionError
        ? <Empty title="Chưa thể tải BB Cinema" action={<button className="button button-primary" onClick={() => reloadCatalog()}>Thử lại</button>}>{connectionError}</Empty>
        : <Loading/>}
    </main>
  }
  let page
  if (loading) page = <Loading/>
  else if (route === '/') page = <Home onOffer={setOffer}/>
  else if (route === '/movies' || route === '/movies/coming-soon') page = <MovieCatalog comingSoon={route.endsWith('coming-soon')}/>
  else if (/^\/movie\/[^/]+$/.test(route)) page = <MovieDetail key={route} id={decodeURIComponent(route.split('/')[2])}/>
  else if (route === '/showtimes') page = <Showtimes/>
  else if (route === '/cinemas') page = <Cinemas/>
  else if (route === '/offers') page = <Offers onOffer={setOffer}/>
  else if (/^\/booking\/(seats|combos|payment)$/.test(route)) page = <BookingPage step={route.split('/')[2]}/>
  else if (route === '/tickets') page = <Tickets/>
  else if (/^\/ticket\/[^/]+$/.test(route)) page = <TicketDetail key={route} code={decodeURIComponent(route.split('/')[2])}/>
  else if (authRoute) page = authDestination ? <Loading/> : <Auth key={route} register={route === '/register'}/>
  else if (route === '/forgot-password') page = <PasswordRecovery key={route}/>
  else if (/^\/reset-password\/[0-9a-f-]{72}$/i.test(route)) page = <PasswordRecovery key={route} token={route.split('/')[2]}/>
  else if (route === '/notifications') page = <CustomerNotifications/>
  else if (route === '/account') page = <Account/>
  else if (route === '/admin/banners') page = <BannerAdmin/>
  else if (route === '/connection') page = <Connection/>
  else if (['/terms', '/privacy', '/support'].includes(route)) page = <InfoPage type={route.slice(1)}/>
  else page = <div className="container page-content"><Empty title="Cảnh phim này chưa có trong kịch bản" action={<a className="button button-primary" href="#/">Về trang chủ</a>}>Đường dẫn không tồn tại. Cùng trở lại với những bộ phim nhé.</Empty></div>
  return <div className="customer-shell"><a className="skip-link" href="#main-content" onClick={(event) => { event.preventDefault(); document.getElementById('main-content')?.focus() }}>Chuyển đến nội dung</a><Header route={route}/><main id="main-content" tabIndex={-1}>{page}</main><Footer/>{offer && <OfferModal offer={offer} onClose={() => setOffer(null)}/>}</div>
}

export default function App() { return <CinemaProvider><CinemaApp/></CinemaProvider> }
