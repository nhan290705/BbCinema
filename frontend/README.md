# BB Cinema · Frontend

Giao diện đặt vé khách hàng bằng **React + Vite**, kế thừa project bạn đã tạo trong `E:\FirstProject\frontend`. Dùng React/Vite có sẵn và kết nối các API Spring Boot, bao gồm banner được lưu trên máy chủ.

## Chạy

```powershell
cd E:\FirstProject\frontend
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
| `#/booking/combos` | Bắp nước và số lượng (chế độ trải nghiệm) |
| `#/booking/payment` | Thông tin nhận vé, mã giảm, chọn phương thức, xác nhận |
| `#/ticket/:code` | Vé mẫu hoặc đơn chờ thanh toán, tải thông tin, in |
| `#/tickets` | Vé và đơn đã lưu theo trình duyệt/tài khoản, lọc ngày |
| `#/login`, `#/register` | Đăng nhập/đăng ký bằng API Spring Boot, kiểm tra dữ liệu |
| `#/account` | Tài khoản; lưu thông tin điền nhanh trong trải nghiệm |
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

Backend hiện yêu cầu đăng nhập cho rạp, phim sắp chiếu, lịch chiếu và đặt vé. Frontend hiển thị yêu cầu đăng nhập thay vì dùng dữ liệu mẫu xen vào dữ liệu thật. Danh mục phim khách hàng hiện chỉ có thông tin thẻ phim; nội dung chi tiết không có trong API sẽ được ghi “đang cập nhật”.

Sơ đồ ghế giữ nguyên ID, `gridX`, `gridY`, `widthUnits`, giá và trạng thái từ máy chủ. Đếm giờ dùng chênh lệch `serverTime` với máy khách và không gia hạn khi tải lại trang. Xác nhận nhóm ghế gọi API giữ ghế; lỗi xung đột không biến thành đặt vé thành công. Phiên thật được đồng bộ định kỳ khi đang ở màn đặt vé.

## Phân biệt giao diện và nghiệp vụ còn thiếu ở backend

- Khi khởi động tự động mà không kết nối được danh mục phim, frontend hiển thị **chế độ trải nghiệm** có nhãn rõ ràng. Có thể chủ động chuyển chế độ ở `#/connection`.
- **Thanh toán thật:** backend hiện chỉ tạo đơn `PENDING`. Frontend không tự đổi thành `PAID` hay phát hành vé thật. Màn thanh toán thành công/vé điện tử dùng cho trải nghiệm và luôn có nhãn không có giá trị vào rạp.
- **Bắp nước, ưu đãi:** dữ liệu và cách tính giảm trong chế độ trải nghiệm. Khi dùng máy chủ thật, không cộng các khoản mà backend chưa hỗ trợ.
- **Banner:** khi kết nối thật, dùng `/api/banners` và `/api/admin/banners`; ảnh JPG/PNG được tải lên máy chủ bằng multipart. Admin thêm, sửa, xóa, ẩn/hiện và đổi thứ tự; version ngăn ghi đè thay đổi của admin khác. Trang chủ tự đồng bộ mỗi 15 giây và khi quay lại tab. Chế độ trải nghiệm vẫn dùng IndexedDB.
- **Lịch sử:** frontend lưu vé và đơn tạo ở trình duyệt hiện tại, tách theo chế độ và ID tài khoản. Chưa có API lịch sử vé trên server. Không hiển thị lịch sử này như toàn bộ giao dịch của tài khoản.
- **Thông tin tài khoản:** dữ liệu thật chỉ đọc; lưu hồ sơ điền nhanh chỉ áp dụng cho trải nghiệm. Không mô phỏng cập nhật tài khoản trên server.

Mã ưu đãi mẫu: `BBCINEMA10` giảm 10%, tối đa 30.000đ cho đơn từ 100.000đ. Tất cả lịch chiếu và giá trong chế độ trải nghiệm chỉ là minh họa.

## Ảnh minh họa

Logo sử dụng file `LogoBb.png` có sẵn trong dự án. Poster và backdrop của danh mục trải nghiệm được tải vào `public/images` từ [The Movie Database](https://www.themoviedb.org/) và [IMDb Creative Studio — Dune](https://imdbcreativestudio.com/home/dune). Các ảnh quảng bá phim thuộc chủ sở hữu tương ứng; thay bằng nội dung có quyền sử dụng khi triển khai thực tế.

## Chạy cùng Spring Boot

Từ thư mục `BbCinema`, chạy `node scripts/build-customer.mjs` để build giao diện vào `src/main/resources/static/customer` và chép các ảnh cần thiết. Khởi động Spring Boot rồi đăng nhập tài khoản Customer: máy chủ chuyển tới `/home`. Admin mở mục **Banner trang chủ** trong sidebar để chỉnh sửa slider; mục **Xem trang khách hàng** mở trang chính.
