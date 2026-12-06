# BB Cinema · Frontend

Giao diện đặt vé khách hàng bằng **React + Vite**, kết nối các API Spring Boot (bao gồm banner được lưu trên máy chủ). Hướng dẫn cài đặt toàn bộ hệ thống: xem `README.md` ở thư mục gốc.

## Chạy

```powershell
cd frontend
npm install
npm run dev
```

Mở `http://127.0.0.1:5173`. Có thể mở `http://127.0.0.1:5173/?mode=demo` để xem đầy đủ dữ liệu trải nghiệm mà không cần backend.

```powershell
npm test
npm run build
npm run preview
```

`npm run preview` phục vụ bản build tại `http://127.0.0.1:4173` và cũng proxy các API. Chỉ cần `npm install` khi chưa có `node_modules` hoặc khi thay đổi dependencies.

## Các màn đã triển khai

| Đường dẫn hash | Màn hình |
| --- | --- |
| `#/` | Trang chủ, chọn rạp, banner trượt tự động, đặt vé nhanh, phim, ưu đãi |
| `#/movies` | Phim đang chiếu, tìm kiếm, lọc thể loại |
| `#/movies/coming-soon` | Phim sắp chiếu |
| `#/movie/:id` | Chi tiết phim, phân loại độ tuổi, trailer, lịch chiếu |
| `#/showtimes` | Lịch chiếu theo phim, rạp và ngày |
| `#/cinemas` | Hệ thống rạp, tìm kiếm và chọn rạp |
| `#/booking/seats` | Sơ đồ ghế thường/VIP/đôi, lối đi, ghế bán/giữ, đếm giờ |
| `#/booking/combos` | Bắp nước theo thực đơn của rạp, tạm tính tiền trên máy chủ |
| `#/booking/payment` | Thông tin nhận vé, mã giảm giá, điểm thành viên, xác nhận và tạo đơn |
| `#/ticket/:code` | Chi tiết đơn: mã QR thanh toán mô phỏng khi đơn đang chờ, vé điện tử, gửi lại vé qua email, hủy vé |
| `#/tickets` | Vé của tôi: các đơn của tài khoản lấy từ máy chủ, lọc theo trạng thái |
| `#/login`, `#/register` | Đăng nhập/đăng ký bằng API Spring Boot, kiểm tra dữ liệu |
| `#/forgot-password` | Quên mật khẩu bằng mã OTP |
| `#/account` | Thông tin cá nhân, đổi mật khẩu, điểm và lịch sử điểm thành viên |
| `#/notifications` | Thông báo của tài khoản |
| `#/offers` | Các ưu đãi minh họa và chi tiết |
| `#/admin/banners` | Admin tải ảnh, sửa, xóa, ẩn/hiện, đổi thứ tự banner |
| `#/connection` | Chọn chế độ trải nghiệm hoặc dữ liệu thật |
| `#/support`, `#/terms`, `#/privacy` | Hỗ trợ, hướng dẫn sử dụng và thông tin dữ liệu |

Giao diện responsive cho điện thoại, tablet và máy tính; hỗ trợ bàn phím, focus trong modal, nhãn cho các thao tác, và giảm chuyển động theo cài đặt hệ điều hành.

## Kết nối Spring Boot

Vite proxy `/api`, `/uploads` và `/demo/posters` sang `http://localhost:8080`, dùng cookie phiên cùng CSRF token của backend. Sao chép `.env.example` thành `.env.local` nếu cần đổi `BACKEND_URL`, rồi khởi động lại Vite.

| Chức năng | API hiện có được sử dụng |
| --- | --- |
| Phim | `GET /api/movies/now-showing`, `GET /api/movies/coming-soon` |
| Rạp | `GET /api/movies/list-cinemahomepage` (chấp nhận cả trường `Id` và `id`) |
| Lịch chiếu | `GET /api/showtimes?cinemaId=…&movieId=…` |
| Tài khoản | `/api/auth/csrf`, `/api/auth/login`, `/api/auth/register`, `/api/auth/logout`, `/api/users/me` |
| Phiên đặt | `POST /api/showtimes/{id}/booking-sessions`, `GET /api/booking-sessions/{id}` |
| Giữ ghế | `PUT /api/booking-sessions/{id}/seats` gửi toàn bộ `seatIds` |
| Đơn chờ | `POST /api/booking-sessions/{id}/checkout` |
| Hủy phiên | `DELETE /api/booking-sessions/{id}` |
| Bắp nước, tạm tính | `GET /api/customer/cinemas/{id}/menu`, `POST /api/customer/booking-sessions/{id}/quote` |
| Vé của tôi | `GET /api/customer/orders`, `GET /api/customer/orders/{code}`, `POST …/{code}/cancel`, `POST …/{code}/email` |
| Hồ sơ, điểm, thông báo | `GET`/`PUT /api/customer/profile`, `PUT /api/customer/password`, `GET /api/customer/loyalty`, `GET /api/customer/notifications` |

Xem phim, rạp và lịch chiếu không cần đăng nhập. Đặt vé và các API `/api/customer/**` cần đăng nhập tài khoản Khách hàng; nếu chưa đăng nhập, frontend hiện màn yêu cầu đăng nhập.
Bảng trên chỉ gồm các API trang khách hàng dùng. Danh sách đầy đủ ở `docs/3-thiet-ke.md` (mục 3.7) và Swagger `/swagger-ui/index.html`.

Sơ đồ ghế giữ nguyên ID, `gridX`, `gridY`, `widthUnits`, giá và trạng thái từ máy chủ. Đếm giờ dùng chênh lệch `serverTime` với máy khách và không gia hạn khi tải lại trang. Xác nhận nhóm ghế gọi API giữ ghế; lỗi xung đột không biến thành đặt vé thành công. Phiên thật được đồng bộ định kỳ khi đang ở màn đặt vé.

## Dữ liệu thật và chế độ trải nghiệm

- Trang `/home` do Spring Boot phục vụ luôn dùng **dữ liệu thật**. Khi chạy riêng bằng Vite, mặc định cũng là dữ liệu thật;
  mở `?mode=demo` hoặc chọn ở `#/connection` để sang **chế độ trải nghiệm** (phim, rạp, lịch chiếu, giá minh họa trong `src/data.js`, vé không dùng để vào rạp).
- **Thanh toán:** với dữ liệu thật, bấm thanh toán tạo đơn `PENDING` kèm mã QR. Quét mã mở `/pay/demo/{token}` (thanh toán mô phỏng, không trừ tiền).
  Sau khi xác nhận, backend chuyển đơn sang `PAID` và phát hành vé; frontend không tự đổi trạng thái đơn.
- **Bắp nước, ưu đãi, điểm:** thực đơn lấy theo rạp; tiền bắp nước, voucher và điểm thành viên do backend tính (`…/quote`) và kiểm tra lại khi tạo đơn.
- **Banner:** khi kết nối thật, dùng `/api/banners` và `/api/admin/banners`; ảnh JPG/PNG được tải lên máy chủ bằng multipart. Admin thêm, sửa, xóa, ẩn/hiện và đổi thứ tự; version ngăn ghi đè thay đổi của admin khác. Trang chủ tự đồng bộ mỗi 15 giây và khi quay lại tab. Chế độ trải nghiệm vẫn dùng IndexedDB.
- **Vé của tôi:** với dữ liệu thật, danh sách đơn và vé lấy từ máy chủ (`GET /api/customer/orders`), không phụ thuộc trình duyệt đang dùng.
- **Thông tin tài khoản:** sửa hồ sơ và đổi mật khẩu được lưu trên máy chủ (`PUT /api/customer/profile`, `PUT /api/customer/password`).

Mã ưu đãi mẫu: `BBCINEMA10` giảm 10%, tối đa 30.000đ cho đơn từ 100.000đ. Tất cả lịch chiếu và giá trong chế độ trải nghiệm chỉ là minh họa.

## Ảnh minh họa

Logo lấy từ `BbCinema/uploads/template/LogoBB.png` (script build chép sang `public/images/bb-cinema-logo.png`). Poster và backdrop của danh mục trải nghiệm được tải vào `public/images` từ [The Movie Database](https://www.themoviedb.org/) và [IMDb Creative Studio — Dune](https://imdbcreativestudio.com/home/dune). Các ảnh quảng bá phim thuộc chủ sở hữu tương ứng; thay bằng nội dung có quyền sử dụng khi triển khai thực tế.

## Chạy cùng Spring Boot

Từ thư mục `BbCinema`, chạy `node scripts/build-customer.mjs` để build giao diện vào `src/main/resources/static/customer` và chép các ảnh cần thiết. Khởi động Spring Boot rồi đăng nhập tài khoản Customer: máy chủ chuyển tới `/home`. Admin mở mục **Banner trang chủ** trong sidebar để chỉnh sửa slider; mục **Xem trang khách hàng** mở trang chính.
