# 5. Danh sách ảnh chụp màn hình

Danh sách được sắp theo đúng luồng nghiệp vụ. Chụp lần lượt từ trên xuống thì dữ liệu của bước trước (đơn, vé, ca làm, đề xuất)
sẽ có sẵn cho bước sau. Hình được đánh số "Hình 5.y" (giả sử đây là chương 5 của báo cáo); đổi số chương cho khớp báo cáo nếu cần.

Ảnh đã chụp nằm trong thư mục `docs/anh-chup/`, tên `hinh-5-<số>.png` (ví dụ `hinh-5-07.png`). Bước cần nhiều ảnh
có thêm hậu tố a, b, c: 5.10, 5.42, 5.43, 5.44, 5.46, 5.49, 5.60, 5.71.

## 5.0. Chuẩn bị

1. Khởi động ứng dụng theo `README.md` (PostgreSQL đang chạy, `./mvnw spring-boot:run` trong `BbCinema/`). Địa chỉ mặc định `http://localhost:8080`.
2. Dùng CSDL mới (hoặc nạp `database/seed.sql`) để có dữ liệu mẫu: 6 rạp, 10 phim, suất chiếu 7 ngày (mỗi phòng kín lịch từ 09:00 đến
   gần 24:00), 4 voucher `BBCINEMA10`, `CHAOBAN30K`, `BBCOMBO15`, `GIANGSINH2026` (mã cuối có hiệu lực từ 15/12/2026).
   Khi khởi động, ứng dụng thêm dữ liệu hoạt động mẫu: nhân sự và ca làm từng rạp, 1.200 khách hàng mẫu, đơn bán tối đa 30 ngày gần nhất
   và vé bán trước cho các suất sắp tới. Vì vậy báo cáo, lịch sử đơn và sơ đồ ghế đã có số liệu. Muốn chụp khi chưa có đơn nào thì
   chạy với `BBCINEMA_SAMPLE_ACTIVITY=false` trên CSDL mới.
3. Tài khoản demo (mật khẩu xem mục "Tài khoản demo" trong `README.md`):

   | Vai trò | Email | Ghi chú |
   | --- | --- | --- |
   | Admin | `admin@gmail.com` | |
   | Quản lý | `quanly@bbcinema.vn` | Gán rạp đang hoạt động đầu tiên, trên CSDL mới là **BB Cinema Hoàn Kiếm** |
   | Nhân viên | `nhanvien@bbcinema.vn` | Cùng rạp với Quản lý, có sẵn ca 08:00–23:30 mỗi ngày trong 7 ngày |
   | Khách hàng | `khachhang@bbcinema.vn` | |

   Dữ liệu hoạt động mẫu có thêm Quản lý `quanly.<rạp>@bbcinema.vn` cho các rạp còn lại, nhân viên `nhanvien.<rạp>1@bbcinema.vn`…
   và khách hàng `khachmau0001@bbcinema.vn`… `khachmau1200@bbcinema.vn`, cùng mật khẩu demo (xem `README.md`).

4. Trình duyệt máy tính để cửa sổ khoảng 1440 × 900. Ảnh "điện thoại" chụp bằng chế độ thiết bị của DevTools (390 × 844).
5. Mỗi vai trò nên dùng một cửa sổ ẩn danh riêng để không lẫn phiên đăng nhập.
6. Đặt vé ở rạp **BB Cinema Hoàn Kiếm**, vì tài khoản nhân viên và quản lý demo thuộc rạp này.
7. Mã QR thanh toán chỉ hiện khi máy chủ biết địa chỉ mạng LAN của máy (tự dò IPv4, hoặc đặt biến `BBCINEMA_DEMO_PAYMENT_ORIGIN`).
   Nếu không thấy QR, mở mục "Đổi địa chỉ máy chủ cho điện thoại" dưới khung thanh toán và nhập địa chỉ IP của máy.
8. Bán vé tại quầy và bán combo, dịch vụ (Hình 5.35–5.37) chỉ làm được khi nhân viên đã xác nhận ca (Hình 5.29); nếu chưa,
   hệ thống báo "Xác nhận bắt đầu ca trước khi bán vé hoặc dịch vụ tại quầy". Ca demo là 08:00–23:30 và được xác nhận sớm
   nhất 30 phút trước giờ vào ca, nên chụp liền một lượt các hình 5.29, 5.35–5.37, 5.46, 5.47 và 5.73 trong khoảng **07:30–23:30**.

## 5.1. Khách vãng lai

| Hình | Màn hình | URL | Tài khoản | Thao tác trước khi chụp |
| --- | --- | --- | --- | --- |
| 5.1 | Trang chủ | `/home` | Không đăng nhập | Chờ banner tải xong, để banner đầu tiên hiển thị |
| 5.2 | Ô "Mua vé nhanh" | `/home` | Không đăng nhập | Chọn phim, rạp Hoàn Kiếm, ngày, suất; chụp khi nút "Đặt vé" đã bật |
| 5.3 | Danh sách phim đang chiếu | `/home#/movies` | Không đăng nhập | Cuộn lên đầu trang |
| 5.4 | Chi tiết phim và lịch chiếu | `/home#/movie/{id}` | Không đăng nhập | Bấm vào một phim đang chiếu, chọn rạp Hoàn Kiếm và một ngày có suất |
| 5.5 | Trailer phim | `/home#/movie/{id}` | Không đăng nhập | Bấm nút xem trailer, chụp khi hộp trailer mở |
| 5.6 | Lịch chiếu | `/home#/showtimes` | Không đăng nhập | Chọn một phim ở cột trái, rạp Hoàn Kiếm và ngày hôm nay |
| 5.7 | Danh sách rạp | `/home#/cinemas` | Không đăng nhập | — |
| 5.8 | Ưu đãi | `/home#/offers` | Không đăng nhập | Trang gồm các thẻ ưu đãi cố định trên giao diện. Bấm thẻ "Đặc quyền thành viên" để mở hộp "Một chút ưu đãi cho bạn" có mã `BBCINEMA10`, rồi chụp |
| 5.9 | Yêu cầu đăng nhập khi đặt vé | `/home#/movie/{id}` → tự chuyển `/home#/login` | Không đăng nhập | Bấm vào một suất chiếu; chụp khi thông báo "Vui lòng đăng nhập để chọn ghế và đặt vé." đang hiện |
| 5.10 | Đăng ký tài khoản | `/home#/register` | Không đăng nhập | Bấm đăng ký khi bỏ trống/nhập sai để hiện lỗi từng trường (chụp thêm một ảnh khi nhập hợp lệ) |
| 5.11 | Đăng nhập | `/login` | Không đăng nhập | — |
| 5.12 | Quên mật khẩu (OTP chế độ demo) | `/login?forgot=1` (hoặc `/login` → bấm "Quên mật khẩu?") | Không đăng nhập | Nhập `khachhang@bbcinema.vn`, bấm gửi; chụp khi mã OTP hiện trên màn hình (chưa cấu hình SMTP) |

**Chú thích**

- Hình 5.1: Trang chủ BB Cinema với banner, ô Mua vé nhanh và danh sách phim
- Hình 5.2: Mua vé nhanh – chọn phim, rạp, ngày, suất ngay trên trang chủ
- Hình 5.3: Danh sách phim đang chiếu
- Hình 5.4: Trang chi tiết phim và lịch chiếu theo rạp, ngày
- Hình 5.5: Xem trailer phim
- Hình 5.6: Lịch chiếu của phim theo rạp và ngày, nhóm theo định dạng 2D/3D kèm số ghế trống
- Hình 5.7: Danh sách cụm rạp BB Cinema
- Hình 5.8: Trang ưu đãi với các thẻ giới thiệu (có mã BBCINEMA10)
- Hình 5.9: Khách chưa đăng nhập được mời đăng nhập trước khi chọn ghế
- Hình 5.10: Đăng ký tài khoản và thông báo lỗi kiểm tra dữ liệu
- Hình 5.11: Trang đăng nhập dùng chung cho mọi vai trò
- Hình 5.12: Quên mật khẩu bằng OTP (chế độ demo hiển thị mã khi chưa có SMTP)

## 5.2. Khách hàng đặt vé và thanh toán

Đăng nhập `khachhang@bbcinema.vn`. Ngay sau khi đăng nhập, hộp "Chọn rạp của bạn" hiện ra: chọn tỉnh/thành Hà Nội rồi rạp
BB Cinema Hoàn Kiếm. Chọn một suất **hôm nay** ở rạp Hoàn Kiếm, còn ít nhất vài giờ trước giờ chiếu
(đơn này dùng cho phần soát vé ở mục 5.4).

| Hình | Màn hình | URL | Tài khoản | Thao tác trước khi chụp |
| --- | --- | --- | --- | --- |
| 5.13 | Sơ đồ ghế | `/home#/booking/seats` | Khách hàng | Chọn suất, chờ sơ đồ ghế hiện đủ: ghế thường, VIP (các hàng trước hàng cuối), ghế đôi (hàng cuối). Phòng mẫu không có lối đi; suất sắp chiếu đã có một số ghế bán trước trong dữ liệu mẫu |
| 5.14 | Đã chọn ghế | `/home#/booking/seats` | Khách hàng | Chọn 2 ghế liền nhau; chụp khung tóm tắt "Tiền vé (2 ghế)" và đồng hồ "Phiên đặt" |
| 5.15 | Lỗi chọn ghế không liền nhau | `/home#/booking/seats` | Khách hàng | Chọn thêm một ghế cách xa trong cùng hàng, bấm "Xác nhận ghế"; chụp thông báo lỗi. Sau đó bỏ ghế lẻ |
| 5.16 | Chọn bắp nước | `/home#/booking/combos` | Khách hàng | Bấm "Xác nhận ghế" (ghế bắt đầu được giữ 5 phút, đồng hồ đổi thành "Giữ ghế"), thêm 1 combo |
| 5.17 | Thanh toán: voucher và thông tin người nhận | `/home#/booking/payment` | Khách hàng | Nhập mã `BBCINEMA10` (đơn ≥ 100.000 ₫), bấm "Áp dụng", kiểm tra họ tên, SĐT, email; chụp khi tổng tiền đã trừ giảm giá |
| 5.18 | Mã QR chờ thanh toán | `/home#/ticket/{mã đơn}` | Khách hàng | Tick "Tôi đã kiểm tra thông tin và đồng ý với điều khoản đặt vé.", bấm "Tạo mã QR thanh toán"; chụp mã QR, số tiền và thời gian còn lại |
| 5.19 | Trang thanh toán mô phỏng trên điện thoại | `/pay/demo/{token}` | Không cần đăng nhập | Bấm liên kết "Mở trang thanh toán mô phỏng" dưới mã QR (hoặc quét QR bằng điện thoại thật cùng mạng), bật chế độ điện thoại 390 × 844 trong DevTools |
| 5.20 | Thanh toán thành công trên điện thoại | `/pay/demo/{token}` | Không cần đăng nhập | Bấm "Xác nhận thanh toán mô phỏng" |
| 5.21 | Vé điện tử sau thanh toán | `/home#/ticket/{mã đơn}` | Khách hàng | Quay lại tab máy tính, chờ trang đơn tự hiển thị thành vé (hỏi trạng thái 2 giây/lần) |
| 5.22 | Ảnh vé PNG | `/api/customer/orders/{mã đơn}/ticket.png` | Khách hàng | Bấm "Tải ảnh vé", mở ảnh vừa tải |
| 5.23 | Danh sách vé và đơn | `/home#/tickets` | Khách hàng | — |
| 5.24 | Thông báo | `/home#/notifications` | Khách hàng | Chụp thông báo phát vé và cộng điểm |
| 5.25 | Tài khoản: hồ sơ, hạng và điểm thành viên | `/home#/account` | Khách hàng | Cuộn tới phần điểm thành viên và lịch sử điểm |

**Chú thích**

- Hình 5.13: Sơ đồ ghế của suất chiếu với ghế thường, VIP và ghế đôi
- Hình 5.14: Khách chọn ghế; đồng hồ đếm ngược phiên đặt vé 10 phút (sau khi xác nhận ghế là thời gian giữ ghế 5 phút)
- Hình 5.15: Hệ thống từ chối nhóm ghế không liền nhau
- Hình 5.16: Chọn bắp nước theo thực đơn của rạp
- Hình 5.17: Áp dụng voucher và nhập thông tin người nhận vé
- Hình 5.18: Đơn chờ thanh toán với mã QR mô phỏng
- Hình 5.19: Trang xác nhận thanh toán mô phỏng mở trên điện thoại
- Hình 5.20: Thanh toán mô phỏng thành công
- Hình 5.21: Vé điện tử có mã QR sau khi thanh toán
- Hình 5.22: Ảnh vé PNG có mã QR (được gửi kèm email khi có SMTP)
- Hình 5.23: Danh sách vé và đơn của khách hàng
- Hình 5.24: Thông báo phát vé và cộng điểm thành viên
- Hình 5.25: Thông tin tài khoản, hạng và lịch sử điểm thành viên

## 5.3. Khách hàng hủy vé

Đặt thêm một đơn khác và thanh toán như mục 5.2. Chọn suất còn **2–24 giờ** trước giờ chiếu để thấy mức hoàn 70% và phí hủy
(suất còn hơn 24 giờ thì hoàn 100% và hộp thoại không có dòng phí hủy).

| Hình | Màn hình | URL | Tài khoản | Thao tác trước khi chụp |
| --- | --- | --- | --- | --- |
| 5.26 | Hộp thoại xác nhận hủy vé | `/home#/ticket/{mã đơn}` | Khách hàng | Bấm "Hủy vé và hoàn tiền"; chụp hộp thoại "Hủy vé này?" nêu số tiền hoàn, phần trăm và phí hủy |
| 5.27 | Vé đã hủy và số tiền hoàn | `/home#/ticket/{mã đơn}` | Khách hàng | Xác nhận hủy; chụp thông báo "Đã hủy vé. Hoàn … ₫" và trạng thái đơn |

**Chú thích**

- Hình 5.26: Khách hủy vé, hệ thống tính tiền hoàn theo thời điểm hủy
- Hình 5.27: Vé đã hủy, ghế được mở bán lại

## 5.4. Nhân viên tại quầy

Đăng nhập `nhanvien@bbcinema.vn` ở cửa sổ ẩn danh khác. Trang `/staff` dùng menu bên trái để chuyển tab.

| Hình | Màn hình | URL | Tài khoản | Thao tác trước khi chụp |
| --- | --- | --- | --- | --- |
| 5.28 | Tổng quan quầy | `/staff` | Nhân viên | — |
| 5.29 | Nhận ca | `/staff` → Ca làm | Nhân viên | Nhập "Tiền quỹ đầu ca", bấm "Xác nhận ca làm" (chỉ bấm được từ 07:30 đến 23:30); chụp ca ở trạng thái đang làm |
| 5.30 | Lịch chiếu trong ngày | `/staff` → Lịch chiếu | Nhân viên | — |
| 5.31 | Soát vé: xem trước hợp lệ | `/staff` → Kiểm vé | Nhân viên | Tick "Chế độ kiểm vé mô phỏng", giữ "Ngày cần kiểm vé" là hôm nay, nhập mã đơn ở Hình 5.21 vào ô "Mã vé của ghế" (hoặc quét QR bằng camera), bấm "Tra cứu vé"; chụp kết quả hợp lệ kèm ghế |
| 5.32 | Soát vé: xác nhận thành công | `/staff` → Kiểm vé | Nhân viên | Bấm xác nhận cho khách vào |
| 5.33 | Soát vé: vé đã dùng | `/staff` → Kiểm vé | Nhân viên | Nhập lại cùng mã; chụp thông báo "Vé đã được kiểm" |
| 5.34 | Tra cứu đơn và giao combo | `/staff` → Đơn & combo | Nhân viên | Nhập mã đơn ở Hình 5.21, bấm giao combo |
| 5.35 | Bán vé tại quầy: chọn ghế | `/staff` → Bán vé tại quầy | Nhân viên | Chọn một suất hôm nay, chọn 2 ghế |
| 5.36 | Bán vé tại quầy: thu tiền mặt | `/staff` → Bán vé tại quầy → Đơn & combo | Nhân viên | Thêm combo nếu muốn, bấm "Giữ ghế và tính tiền", "Ghi nhận tiền mặt", xác nhận "Đã nhận đủ tiền"; trang tự chuyển sang tab Đơn & combo và mở hộp thoại in ảnh vé (chụp hộp thoại in nếu cần), bấm Hủy rồi chụp biên nhận. **Ghi lại mã đơn** để dùng ở Hình 5.47 |
| 5.37 | Bán combo, dịch vụ | `/staff` → Bán combo & dịch vụ | Nhân viên | Chọn món, bấm "Tạo QR thanh toán"; chụp mã QR chờ thanh toán |
| 5.38 | Báo sự cố | `/staff` → Sự cố | Nhân viên | Chọn loại "Sự cố ghế", nhập mô tả, gửi |

**Chú thích**

- Hình 5.28: Trang làm việc của nhân viên tại rạp được gán
- Hình 5.29: Nhân viên xác nhận bắt đầu ca và nhập tiền đầu ca
- Hình 5.30: Lịch chiếu trong ngày tại rạp
- Hình 5.31: Soát vé – kết quả kiểm tra hợp lệ trước khi cho vào
- Hình 5.32: Xác nhận soát vé thành công
- Hình 5.33: Hệ thống phát hiện vé đã được soát
- Hình 5.34: Tra cứu đơn và giao combo cho khách
- Hình 5.35: Bán vé tại quầy – chọn ghế trên sơ đồ
- Hình 5.36: Bán vé tại quầy – thu tiền mặt và phát vé
- Hình 5.37: Bán combo, dịch vụ không kèm vé bằng QR mô phỏng
- Hình 5.38: Nhân viên báo sự cố

## 5.5. Quản lý rạp

Đăng nhập `quanly@bbcinema.vn`. Mỗi mục trong menu trái có địa chỉ `/manager/operations#<tab>`.

| Hình | Màn hình | URL | Tài khoản | Thao tác trước khi chụp |
| --- | --- | --- | --- | --- |
| 5.39 | Tổng quan rạp | `/manager/operations#overview` | Quản lý | — |
| 5.40 | Quản lý nhân viên | `/manager/operations#employees` | Quản lý | Mở danh sách; chụp thêm biểu mẫu tạo nhân viên nếu cần |
| 5.41 | Lịch chiếu 7 ngày và cảnh báo | `/manager/operations#schedule` | Quản lý | Chụp **sau** Hình 5.42, cuộn xuống bảng "Lịch chiếu 7 ngày" (dưới lịch theo ngày). Lịch mẫu trên CSDL mới chưa có cảnh báo; suất 06:30 vừa tạo ở Hình 5.42 hiện cảnh báo "Chưa có nhân viên phủ 15 phút trước và sau giờ chiếu" (ca sớm nhất bắt đầu 08:00) |
| 5.42 | Tạo suất chiếu và mở bán | `/manager/operations#schedule` | Quản lý | Lịch mẫu kín từ 09:00, nên chọn giờ sớm (ví dụ 06:30, phim dưới 2 giờ) hoặc một ngày sau 7 ngày đã có lịch. (a) Ở "Lịch chiếu theo ngày", bấm vào khoảng trống đầu hàng của một phòng: biểu mẫu "Suất chiếu mới" mở ra, điền sẵn phòng và giờ; chọn phim, nhập giá ghế thường (có thể bấm "Tính theo bảng giá") rồi chụp. (b) Bấm "Lưu suất chiếu", rồi bấm "Mở bán" ở dòng suất đó trong bảng 7 ngày; chụp |
| 5.43 | Lịch chiếu theo ngày, kéo để dời suất | `/manager/operations#schedule` | Quản lý | (a) Chụp phần "Lịch chiếu theo ngày" của hôm nay: mỗi phòng một hàng, chú thích màu, vạch 15 phút dọn phòng. (b) Kéo một suất **đã có vé** sang phải khoảng 30 phút: biểu mẫu sửa suất mở ra, phim, phòng, định dạng, giá bị khóa và có ô "Lý do dời giờ"; chụp rồi bấm "Đóng" (không lưu) |
| 5.44 | Phân ca theo ngày | `/manager/operations#shifts` | Quản lý | (a) Chụp phần "Phân ca theo ngày": hàng "Suất cần người" và mỗi nhân viên một hàng. (b) Kéo một ca chưa bắt đầu sang hàng của nhân viên khác: biểu mẫu "Ca của …" hiện người nhận mới; chụp rồi bấm "Đóng" (không lưu) |
| 5.45 | Lượt soát vé | `/manager/operations#checks` | Quản lý | Chụp lượt soát vé từ Hình 5.32 |
| 5.46 | Ca làm và chốt tiền quầy | `/manager/operations#shifts`, `#cash` | Quản lý | (a) Tab Ca làm, cuộn xuống bảng "Lịch làm 7 ngày": chụp ca đang làm của nhân viên và doanh thu quầy. (b) Tab Chốt tiền quầy: chụp tiền mặt dự kiến của ca |
| 5.47 | Hoàn tiền đơn | `/manager/operations#refunds` | Quản lý | Nhập mã đơn ở Hình 5.36, nhập lý do (5–500 ký tự), bấm hoàn tiền |
| 5.48 | Sản phẩm, tồn kho | `/manager/operations#inventory` | Quản lý | — |
| 5.49 | Phòng và ghế | `/manager/operations#rooms` | Quản lý | Bấm "Mở phòng" ở một phòng, rồi chọn một ghế trong ô "Chọn ghế để xem ảnh hưởng và cập nhật"; chụp vé, ghế giữ bị ảnh hưởng và biểu mẫu đổi tình trạng ghế (a). Bấm "Sơ đồ ghế" ở một phòng: trang `/manager-seat-layout.html?room=<id>` mở trình thiết kế sơ đồ ghế của phòng đó; chụp (b) |
| 5.50 | Sự cố | `/manager/operations#incidents` | Quản lý | Mở sự cố ở Hình 5.38, nhập ghi chú, bấm xử lý |
| 5.51 | Bảo trì | `/manager/operations#maintenance` | Quản lý | Tạo một yêu cầu bảo trì |
| 5.52 | Báo cáo rạp | `/manager/operations#reports` | Quản lý | Chọn khoảng ngày chiếu của các đơn vừa tạo (báo cáo lọc theo ngày chiếu) |
| 5.53 | Nhật ký thao tác | `/manager/operations#audit` | Quản lý | Chụp các dòng soát vé, giao combo, hoàn tiền |

**Chú thích**

- Hình 5.39: Tổng quan hoạt động của rạp trong ngày
- Hình 5.40: Quản lý nhân viên của rạp
- Hình 5.41: Lịch chiếu 7 ngày kèm cảnh báo trùng giờ, thiếu thời gian dọn phòng, thiếu nhân viên
- Hình 5.42: Quản lý tạo suất chiếu và mở bán
- Hình 5.43: Lịch chiếu theo ngày của các phòng; kéo khối suất để dời giờ hoặc đổi phòng
- Hình 5.44: Phân ca theo ngày; kéo ca để dời giờ hoặc giao cho nhân viên khác
- Hình 5.45: Danh sách lượt soát vé của rạp
- Hình 5.46: Theo dõi ca làm và chốt tiền quầy
- Hình 5.47: Quản lý hoàn tiền 100% cho đơn tại quầy
- Hình 5.48: Quản lý tồn kho sản phẩm tại rạp
- Hình 5.49: Quản lý phòng chiếu, tình trạng ghế và sơ đồ ghế của rạp
- Hình 5.50: Xử lý sự cố do nhân viên báo
- Hình 5.51: Quản lý yêu cầu bảo trì
- Hình 5.52: Báo cáo doanh thu và hoạt động của rạp
- Hình 5.53: Nhật ký thao tác của nhân sự

## 5.6. Admin

Đăng nhập `admin@gmail.com`. Menu bên trái của trang quản trị dẫn tới các trang dưới đây.

| Hình | Màn hình | URL | Tài khoản | Thao tác trước khi chụp |
| --- | --- | --- | --- | --- |
| 5.54 | Tổng quan và biểu đồ doanh thu | `/admin.html` | Admin | Di chuột lên một cột biểu đồ để hiện chú giải |
| 5.55 | Báo cáo theo phim, theo rạp | `/admin.html` | Admin | Cuộn xuống phần xếp hạng phim và rạp |
| 5.56 | Tạo tài khoản nhân sự | `/admin-employees.html` | Admin | Điền biểu mẫu (vai trò, rạp) |
| 5.57 | Quản lý phim | `/movie-management.html` | Admin | — |
| 5.58 | Thêm phim kèm poster | `/movie-management.html` | Admin | Mở biểu mẫu thêm phim, chọn ảnh poster; chụp khi xem trước poster |
| 5.59 | Thể loại | `/movie-management.html#genre-panel` | Admin | — |
| 5.60 | Tỉnh/thành và rạp | `/cinema-management.html#provinces` và `#cinemas` | Admin | Chụp hai phần trên cùng một ảnh hoặc hai ảnh |
| 5.61 | Phòng chiếu | `/cinema-management.html#auditoriums` | Admin | Chọn rạp Hoàn Kiếm |
| 5.62 | Loại ghế và phụ thu | `/cinema-management.html#seat-types` | Admin | — |
| 5.63 | Thiết kế sơ đồ ghế | `/cinema-management.html#seat-map` | Admin | Chọn một phòng; chụp trình thiết kế với ghế thường, VIP, đôi |
| 5.64 | Danh sách suất chiếu | `/showtime-management.html` | Admin | Lọc theo rạp Hoàn Kiếm và ngày hôm nay |
| 5.65 | Tạo suất chiếu với giá gợi ý | `/showtime-management.html` | Admin | Mở biểu mẫu tạo suất, chọn phim, rạp, phòng, giờ, bấm "Tính theo bảng giá"; chụp bảng giá gợi ý theo loại ghế |
| 5.66 | Lỗi trùng lịch phòng | `/showtime-management.html` | Admin | Chọn giờ chồng lên một suất đã có cùng phòng, bấm lưu; chụp thông báo lỗi |
| 5.67 | Sửa giá vé của suất | `/showtime-management.html#price-editor` | Admin | Chọn một suất chưa có vé. Dữ liệu mẫu đã bán vé cho gần hết suất sắp chiếu (suất có vé bị chặn "Suất đã có vé hoặc ghế đang giữ…"), nên dùng suất vừa tạo ở Hình 5.42 |
| 5.68 | Combo và dịch vụ | `/admin-offers.html#products` | Admin | Bấm "Chỉnh sửa" ở một combo; chụp biểu mẫu có ô địa chỉ ảnh và ô chọn ảnh từ máy |
| 5.69 | Voucher khuyến mãi | `/admin-offers.html#vouchers` | Admin | — |
| 5.70 | Banner trang chủ | `/admin/banners` | Admin | — |
| 5.71 | Đề xuất phòng chiếu mới và Admin duyệt | `/manager/operations#propose` → `/admin-catalog-approvals.html` | Quản lý → Admin | (a) Ở cửa sổ Quản lý, tab Gửi đề xuất: chọn "Phòng chiếu mới", nhập "Nội dung đề xuất" (ví dụ phòng 8 hàng × 12 ghế); chụp rồi bấm "Gửi đề xuất". (b) Ở trang Admin: chụp đề xuất đang chờ duyệt. (c) Bấm "Hoàn thiện và duyệt": trang `/cinema-management.html` mở mục Phòng chiếu, chọn sẵn rạp; nhập tên phòng, số hàng, số cột theo đề xuất rồi lưu; trang quay về danh sách đề xuất, chụp đề xuất đã được duyệt |
| 5.72 | Tài liệu API (Swagger) | `/swagger-ui/index.html` | Admin | Mở một nhóm API, ví dụ "Đặt vé - Chọn và giữ ghế" |

**Chú thích**

- Hình 5.54: Trang tổng quan Admin với biểu đồ doanh thu
- Hình 5.55: Xếp hạng doanh thu theo phim và theo rạp
- Hình 5.56: Admin tạo tài khoản nhân sự và gán rạp
- Hình 5.57: Danh sách phim
- Hình 5.58: Thêm phim mới và tải poster
- Hình 5.59: Quản lý thể loại phim
- Hình 5.60: Quản lý tỉnh/thành và cụm rạp
- Hình 5.61: Quản lý phòng chiếu của rạp
- Hình 5.62: Loại ghế và mức phụ thu
- Hình 5.63: Trình thiết kế sơ đồ ghế
- Hình 5.64: Danh sách suất chiếu
- Hình 5.65: Tạo suất chiếu với bảng giá gợi ý theo loại ghế
- Hình 5.66: Hệ thống chặn suất chiếu trùng lịch phòng
- Hình 5.67: Thiết lập giá vé theo loại ghế cho suất chiếu
- Hình 5.68: Quản lý combo và dịch vụ
- Hình 5.69: Quản lý voucher khuyến mãi
- Hình 5.70: Quản lý banner trang chủ
- Hình 5.71: Quản lý đề xuất phòng chiếu mới và Admin duyệt
- Hình 5.72: Tài liệu API trên Swagger UI

## 5.7. Kết thúc ca (chụp cuối cùng)

| Hình | Màn hình | URL | Tài khoản | Thao tác trước khi chụp |
| --- | --- | --- | --- | --- |
| 5.73 | Bàn giao ca | `/staff` → Ca làm | Nhân viên | Ô "Tiền mặt thực nhận trong quỹ" được điền sẵn bằng tiền đầu ca + tiền mặt đã thu (vẫn tính cả đơn đã được Quản lý hoàn ở Hình 5.47); bấm "Chốt ca và bàn giao" |

**Chú thích**

- Hình 5.73: Nhân viên đối soát tiền mặt và bàn giao ca
