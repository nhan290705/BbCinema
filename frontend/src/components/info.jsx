import { useState } from 'react'
import { useCinema } from '../context.jsx'
import { offers } from '../data.js'
import { Button, Icon, Modal } from './ui.jsx'
import { DemoNotice, PageHeading } from './layout.jsx'
import { OffersGrid } from './home.jsx'

export function Offers({ onOffer }) {
  const { mode } = useCinema()
  return <div className="container page-content"><PageHeading eyebrow="MỖI LẦN ĐẾN RẠP, THÊM MỘT ĐIỀU VUI" title="Ưu đãi, dành riêng cho bạn.">Một chút bất ngờ để những cuộc hẹn điện ảnh thêm đáng nhớ.</PageHeading>{mode === 'demo' && <DemoNotice/>}<OffersGrid onOffer={onOffer}/><div className="offers-footer"><Icon name="gift" size={44}/><h2>Những điều hay luôn có hẹn.</h2><p>Theo dõi ưu đãi tại rạp để chọn chương trình phù hợp cho buổi xem phim của bạn.</p><a className="button button-primary" href="#/showtimes"><Icon name="ticket"/>Chọn phim & đặt vé</a></div></div>
}

export function OfferModal({ offer, onClose }) {
  const { mode, booking, setBooking, notify } = useCinema()
  const [copied, setCopied] = useState(false)
  const useCode = async () => {
    if (mode === 'demo' && booking?.mode === 'demo') { setBooking({ ...booking, promo: offer.code }); notify('Mã sẽ được áp dụng nếu đơn đủ 100.000đ.'); onClose(); return }
    try { await navigator.clipboard.writeText(offer.code); setCopied(true) } catch { notify(`Mã ưu đãi: ${offer.code}`) }
  }
  return <Modal title="Một chút ưu đãi cho bạn" onClose={onClose}><div className={`offer-detail offer-${offer.theme}`}><Icon name={offer.icon} size={46}/><span className="eyebrow">{offer.label}</span><h2>{offer.title.replace('\n', ' ')}</h2><p>{offer.text}</p></div>{offer.code ? <><div className="offer-code"><span>{offer.code}</span><Button variant="secondary" onClick={useCode}>{copied ? 'Đã sao chép' : booking?.mode === 'demo' ? 'Dùng mã' : 'Sao chép mã'}</Button></div><p className="modal-copy">Ưu đãi minh họa: giảm 10%, tối đa 30.000đ cho tổng đơn từ 100.000đ trong chế độ trải nghiệm. Không cộng dồn mã khác.</p></> : <p className="modal-copy">Nội dung ưu đãi minh họa. Giá và điều kiện của chương trình thực tế sẽ được cập nhật tại rạp. Bạn có thể khám phá combo bắp nước khi đặt vé trải nghiệm.</p>}<a href="#/movies" className="button button-primary button-full" onClick={onClose}>Tìm phim cho cuộc hẹn</a></Modal>
}

export function Connection() {
  const { mode, loading, connectionError, setConnection, notify } = useCinema()
  const [busy, setBusy] = useState(false)
  const change = async (value) => { setBusy(true); try { await setConnection(value) } catch (error) { notify(error.message, 'error') } finally { setBusy(false) } }
  return <div className="container page-content connection-page"><PageHeading eyebrow="CHỌN CÁCH BẠN KHÁM PHÁ" title="Sẵn sàng cho một câu chuyện mới.">Bạn có thể trải nghiệm toàn bộ giao diện hoặc kết nối dữ liệu từ hệ thống BB Cinema.</PageHeading><div className="connection-cards"><article className={`panel ${mode === 'demo' ? 'selected' : ''}`}><span className="connection-icon"><Icon name="sparkles" size={32}/></span><h2>Khám phá giao diện</h2><p>Dữ liệu phim mẫu, đầy đủ các bước đặt vé và thanh toán mô phỏng. Không tạo đơn hoặc giao dịch trên máy chủ.</p><ul><li>Chọn phim, rạp, suất chiếu và ghế</li><li>Thêm bắp nước và áp dụng mã ưu đãi</li><li>Nhận vé mẫu, xem lịch sử trên trình duyệt</li></ul><Button variant={mode === 'demo' ? 'secondary' : 'primary'} onClick={() => change('demo')} busy={busy}>{mode === 'demo' ? 'Đang dùng · Tải lại dữ liệu mẫu' : 'Dùng chế độ trải nghiệm'}</Button></article><article className={`panel ${mode === 'live' ? 'selected' : ''}`}><span className="connection-icon"><Icon name="shield" size={32}/></span><h2>Kết nối BB Cinema</h2><p>Dùng phim, rạp và lịch chiếu từ hệ thống. Đăng nhập để giữ ghế và tạo đơn đặt vé thật.</p><ul><li>Dữ liệu và giá vé từ máy chủ</li><li>Đăng nhập tài khoản đã đăng ký</li><li>Đơn chờ thanh toán theo thời hạn giữ ghế</li></ul><Button onClick={() => change('live')} busy={busy || loading} icon="refresh">{mode === 'live' ? 'Kết nối lại' : 'Kết nối dữ liệu thật'}</Button></article></div>{connectionError && <div className="notice connection-notice"><Icon name="info"/><span>{connectionError} {mode === 'demo' ? 'Giao diện đang dùng dữ liệu trải nghiệm.' : 'Hãy kiểm tra máy chủ và thử kết nối lại.'}</span></div>}<p className="connection-footnote">Banner được đồng bộ từ máy chủ khi kết nối thật; lịch sử hiển thị được lưu trên trình duyệt hiện tại. Thanh toán trực tuyến chưa được kết nối.</p></div>
}

const faqs = [
  ['Làm thế nào để đặt vé?', 'Chọn phim, rạp và suất chiếu. Chọn ghế liền nhau trong từng hàng. Khi chọn nhiều hàng, mỗi hàng cần ít nhất 2 ghế. Sau đó xác nhận ghế, chọn bắp nước nếu có, sau đó kiểm tra thông tin người nhận và xác nhận đơn.'],
  ['Ghế được giữ trong bao lâu?', 'Phiên chọn ghế tối đa 10 phút. Sau khi xác nhận ghế, thời gian giữ tối đa 5 phút và không vượt quá hạn phiên hoặc giờ bắt đầu chiếu. Thay đổi ghế không gia hạn thời gian.'],
  ['Vé trải nghiệm có dùng để vào rạp được không?', 'Vé trải nghiệm chỉ minh họa giao diện, không có giá trị sử dụng và không tạo giao dịch thanh toán thật.'],
  ['Tôi tìm vé của mình ở đâu?', 'Mở “Vé của tôi” trên thanh điều hướng. Giao diện hiện lưu các vé và đơn được tạo ở trình duyệt này; khi kết nối máy chủ, lịch sử được tách theo tài khoản.'],
  ['Tôi có thể đổi hoặc hoàn vé không?', 'Vui lòng kiểm tra thông tin đơn và liên hệ trực tiếp rạp chiếu về điều kiện đổi, hoàn của giao dịch thực tế. Giao diện hiện chưa cung cấp chức năng hoàn tiền.'],
]

export function BookingTerms() {
  return <>
    <h2>Kiểm tra thông tin trước khi xác nhận</h2><p>Vui lòng kiểm tra phim, phân loại độ tuổi, rạp, ngày chiếu, suất chiếu và ghế ngồi. Nếu chọn nhiều hàng, mỗi hàng cần ít nhất 2 ghế. Các ghế trong từng hàng phải liền nhau và không qua lối đi.</p>
    <h2>Thời gian giữ ghế</h2><p>Phiên chọn ghế tối đa 10 phút. Sau khi xác nhận ghế, thời gian giữ tối đa 5 phút, không vượt quá hạn phiên và giờ bắt đầu chiếu. Khi hết thời hạn, ghế được trả lại.</p>
    <h2>Đặt vé & thanh toán</h2><p>Chế độ trải nghiệm sử dụng dữ liệu mẫu và thanh toán mô phỏng. Vé mẫu không có giá trị vào rạp. Chế độ kết nối máy chủ hiện hỗ trợ đơn chờ thanh toán; giao diện không tự xác nhận một giao dịch là đã thanh toán.</p>
    <h2>Hỗ trợ giao dịch thực tế</h2><p>Liên hệ rạp chiếu để biết các điều kiện giao dịch, đổi hoặc hoàn áp dụng cho vé thực tế. Thông tin ở trang này mô tả các chức năng của giao diện hiện tại.</p>
  </>
}

export function InfoPage({ type }) {
  if (type === 'support') return <div className="container page-content info-page"><PageHeading eyebrow="CHÚNG MÌNH Ở ĐÂY ĐỂ GIÚP BẠN" title="Bạn cần hỗ trợ gì?">Những câu trả lời nhanh để cuộc hẹn điện ảnh diễn ra suôn sẻ.</PageHeading><div className="faq-list">{faqs.map(([question, answer]) => <details key={question}><summary>{question}<Icon name="plus" size={19}/></summary><p>{answer}</p></details>)}</div><div className="support-bottom"><Icon name="pin" size={28}/><div><h2>Cần hỗ trợ cho một giao dịch tại rạp?</h2><p>Xem thông tin rạp và liên hệ quầy dịch vụ khách hàng tại rạp bạn đã chọn.</p></div><a href="#/cinemas" className="button button-secondary">Tìm rạp của bạn</a></div></div>
  const privacy = type === 'privacy'
  return <div className="container page-content info-page"><PageHeading eyebrow="THÔNG TIN SỬ DỤNG GIAO DIỆN" title={privacy ? 'Dữ liệu & quyền riêng tư.' : 'Trước khi đặt một cuộc hẹn.'}>{privacy ? 'Cách giao diện BB Cinema sử dụng dữ liệu của bạn.' : 'Một vài thông tin để trải nghiệm đặt vé rõ ràng và thuận tiện.'}</PageHeading><article className="prose panel">{privacy ? <><h2>Thông tin tài khoản</h2><p>Khi đăng nhập hoặc đăng ký, thông tin được gửi đến máy chủ BB Cinema. Frontend không ghi mật khẩu vào localStorage, sessionStorage hoặc IndexedDB.</p><h2>Dữ liệu trên trình duyệt</h2><p>Rạp đã chọn, thông tin trải nghiệm tự lưu và lịch sử đơn được lưu trên trình duyệt. Phiên đặt vé đang thực hiện được lưu trong sessionStorage để có thể khôi phục sau khi tải lại trang. Trong chế độ kết nối máy chủ, banner và ảnh tải lên được lưu trên máy chủ; chỉ quản trị viên được chỉnh sửa. Chế độ trải nghiệm lưu banner trong IndexedDB.</p><h2>Phiên làm việc</h2><p>Chế độ kết nối máy chủ dùng cookie phiên và CSRF token từ Spring Security. Khi dùng máy tính chung, hãy đăng xuất sau khi hoàn tất.</p><h2>Nội dung bên ngoài</h2><p>Trailer chỉ được tải từ YouTube khi bạn chủ động mở trình xem. Ảnh minh họa đi kèm dự án được phục vụ từ thư mục giao diện.</p></> : <BookingTerms/>}</article></div>
}
