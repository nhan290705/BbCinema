import { useEffect, useState } from 'react'
import { CinemaProvider, useCinema, useRoute } from './context.jsx'
import { Footer, Header } from './components/layout.jsx'
import { Home, MovieCatalog } from './components/home.jsx'
import { Cinemas, MovieDetail, Showtimes } from './components/schedule.jsx'
import { BookingPage } from './components/booking.jsx'
import { Account, Auth, TicketDetail, Tickets } from './components/account.jsx'
import { BannerAdmin } from './components/admin.jsx'
import { Connection, InfoPage, OfferModal, Offers } from './components/info.jsx'
import { Empty, Loading } from './components/ui.jsx'
import './App.css'

function CinemaApp() {
  const route = useRoute()
  const { loading } = useCinema()
  const [offer, setOffer] = useState(null)
  useEffect(() => {
    const names = { '/': 'Phim hay. Cảm xúc thật.', '/movies': 'Phim đang chiếu', '/movies/coming-soon': 'Phim sắp chiếu', '/showtimes': 'Lịch chiếu', '/cinemas': 'Hệ thống rạp', '/offers': 'Ưu đãi', '/login': 'Đăng nhập', '/register': 'Đăng ký', '/tickets': 'Vé của tôi', '/account': 'Tài khoản', '/admin/banners': 'Quản lý banner' }
    document.title = `${names[route] || 'Trải nghiệm điện ảnh'} | BB Cinema`
    setOffer(null)
    document.getElementById('main-content')?.focus({ preventScroll: true })
  }, [route])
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
  else if (/^\/ticket\/[^/]+$/.test(route)) page = <TicketDetail code={decodeURIComponent(route.split('/')[2])}/>
  else if (route === '/login' || route === '/register') page = <Auth key={route} register={route === '/register'}/>
  else if (route === '/account') page = <Account/>
  else if (route === '/admin/banners') page = <BannerAdmin/>
  else if (route === '/connection') page = <Connection/>
  else if (['/terms', '/privacy', '/support'].includes(route)) page = <InfoPage type={route.slice(1)}/>
  else page = <div className="container page-content"><Empty title="Cảnh phim này chưa có trong kịch bản" action={<a className="button button-primary" href="#/">Về trang chủ</a>}>Đường dẫn không tồn tại. Cùng trở lại với những bộ phim nhé.</Empty></div>
  return <><a className="skip-link" href="#main-content" onClick={(event) => { event.preventDefault(); document.getElementById('main-content')?.focus() }}>Chuyển đến nội dung</a><Header route={route}/><main id="main-content" tabIndex={-1}>{page}</main><Footer/>{offer && <OfferModal offer={offer} onClose={() => setOffer(null)}/>}</>
}

export default function App() { return <CinemaProvider><CinemaApp/></CinemaProvider> }
