# BB Cinema – Hệ thống quản lý rạp chiếu phim & đặt vé trực tuyến

Đồ án môn học. Khách hàng xem phim, lịch chiếu và đặt vé trực tuyến. Nhân viên bán vé tại quầy và soát vé.
Quản lý điều hành một rạp. Quản trị viên quản lý danh mục, rạp, phòng, suất chiếu, giá vé và xem báo cáo doanh thu.

| Thành phần | Công nghệ |
| --- | --- |
| Backend | Spring Boot 3.5 (Java 17), Spring Data JPA, Spring Security (phiên đăng nhập + CSRF), springdoc OpenAPI/Swagger |
| CSDL | PostgreSQL |
| Giao diện khách hàng, Nhân viên, Quản lý | React 19 + Vite. Bản build có sẵn trong `BbCinema/src/main/resources/static/customer` |
| Giao diện Quản trị (Admin) | Các trang HTML/CSS/JS tĩnh trong `BbCinema/src/main/resources/static` |

## Cấu trúc thư mục

```
BbCinema-main/
├── BbCinema/            Backend Spring Boot (phục vụ cả trang Admin tĩnh và bản build React)
│   ├── src/main/java    Mã nguồn: controller, service, repository, model (entity), security, config
│   ├── src/test/java    Kiểm thử JUnit + MockMvc
│   ├── scripts/         build-customer.mjs: build React rồi chép vào static/customer
│   └── start.cmd        Chạy nhanh trên Windows
├── frontend/            Mã nguồn React + Vite (giao diện khách hàng, Nhân viên, Quản lý)
├── database/
│   ├── schema.sql       DDL đầy đủ (bảng, khóa chính, khóa ngoại, UNIQUE, CHECK, chỉ mục)
│   └── seed.sql         Dữ liệu mẫu (rạp, phòng, ghế, phim, suất chiếu, tài khoản demo)
└── docs/                Tài liệu: mô tả bài toán, phân tích yêu cầu, thiết kế, kiểm thử, danh sách ảnh chụp; báo cáo Word
```

## Yêu cầu cài đặt

| Phần mềm | Phiên bản | Ghi chú |
| --- | --- | --- |
| JDK | 17 trở lên | Đặt `JAVA_HOME` trỏ tới JDK |
| Maven | 3.9 | Không cần cài riêng: dùng Maven Wrapper có sẵn (`mvnw` / `mvnw.cmd`) |
| PostgreSQL | Đã chạy thử với bản 17 | Cần một CSDL trống tên `bbcinema_db` |
| Node.js | `^20.19` hoặc `≥ 22.12` | Chỉ cần khi sửa hoặc build lại giao diện React |

## Cài đặt và chạy

### 1. Tạo cơ sở dữ liệu

```bash
psql -U postgres -c "CREATE DATABASE bbcinema_db"
```

Không cần chạy file SQL nào. Lần chạy đầu, ứng dụng tự tạo bảng (`spring.jpa.hibernate.ddl-auto=update`)
và tự nạp dữ liệu mẫu: 6 rạp BB Cinema, phòng, ghế, phim, combo, ưu đãi, lịch chiếu cho tuần hiện tại và tài khoản demo.
Kèm theo là dữ liệu hoạt động mẫu: Quản lý, nhân viên và ca làm cho từng rạp, 1.200 khách hàng mẫu, đơn vé và bắp nước đã thanh toán
trong tối đa 30 ngày gần nhất (chỉ những ngày đã có phim khởi chiếu) và vé đã bán trước cho các suất sắp tới.
Muốn tạo CSDL bằng SQL thì chạy lần lượt `database/schema.sql` rồi `database/seed.sql` (xem phần [Cơ sở dữ liệu](#cơ-sở-dữ-liệu)).

### 2. Cấu hình kết nối

Thông tin kết nối đọc từ biến môi trường. Nếu không đặt biến, ứng dụng dùng giá trị mặc định cho máy dev:

| Biến môi trường | Mặc định |
| --- | --- |
| `BBCINEMA_DB_URL` | `jdbc:postgresql://localhost:5432/bbcinema_db` |
| `BBCINEMA_DB_USERNAME` | `postgres` |
| `BBCINEMA_DB_PASSWORD` | `123456` |

Ví dụ trên macOS/Linux: `export BBCINEMA_DB_PASSWORD=matkhau_cua_ban`. Trên Windows PowerShell: `$env:BBCINEMA_DB_PASSWORD="matkhau_cua_ban"`.

### 3. Chạy backend

```bash
cd BbCinema
./mvnw spring-boot:run
```

Trên Windows: chạy `BbCinema\start.cmd` (script tự tìm JDK rồi gọi `mvnw.cmd spring-boot:run`) hoặc `mvnw.cmd spring-boot:run`.
Khi khởi động xong, trình duyệt tự mở trang đăng nhập. Đặt `BBCINEMA_OPEN_BROWSER=false` nếu không muốn tự mở.

### 4. (Tùy chọn) Build lại giao diện React

Bản build đã có sẵn nên bỏ qua bước này nếu không sửa `frontend/`.

```bash
cd frontend
npm install
npm run build:backend
```

Lệnh trên build React rồi chép vào `BbCinema/src/main/resources/static/customer`. Bản build cũ bị xóa trước khi chép.
Sau đó khởi động lại backend.
Khi phát triển giao diện có thể chạy `npm run dev` (http://127.0.0.1:5173). Vite chuyển tiếp `/api` sang backend ở cổng 8080.

## Địa chỉ truy cập (mặc định http://localhost:8080)

| Đường dẫn | Màn hình | Ai dùng |
| --- | --- | --- |
| `/` → `/login` | Đăng nhập. Sau khi đăng nhập, hệ thống chuyển tới trang theo vai trò | Mọi người |
| `/register` | Đăng ký tài khoản khách hàng | Khách |
| `/home` | Trang khách hàng: phim, lịch chiếu, rạp, ưu đãi, đặt vé, vé của tôi. Xem không cần đăng nhập, chỉ đặt vé mới cần | Khách hàng |
| `/admin.html` | Tổng quan quản trị và báo cáo doanh thu, tỷ lệ lấp đầy (xuất CSV) | Admin |
| `/movie-management.html` | Phim và thể loại | Admin |
| `/cinema-management.html` | Tỉnh/thành, rạp, phòng chiếu, loại ghế (phụ thu), sơ đồ ghế | Admin |
| `/showtime-management.html` | Suất chiếu, định dạng 2D/3D, giá vé theo loại ghế, mở bán/hủy | Admin |
| `/admin-employees.html` | Tài khoản nhân sự | Admin |
| `/admin-offers.html` | Combo, dịch vụ (ảnh nhập địa chỉ hoặc tải từ máy) và voucher khuyến mãi (số lượt đã dùng, còn lại) | Admin |
| `/admin/banners` | Banner trang chủ | Admin |
| `/admin-catalog-approvals.html` | Duyệt đề xuất phim, phòng chiếu của Quản lý | Admin |
| `/manager/operations` | Điều hành rạp: tổng quan, nhân viên, lịch chiếu theo ngày (tạo, kéo để dời suất), phân ca theo ngày, đề xuất phim/phòng, chốt tiền, hoàn tiền, báo cáo… | Quản lý |
| `/manager-seat-layout.html` | Chỉnh sơ đồ ghế các phòng của rạp mình (mở từ tab "Phòng và ghế") | Quản lý |
| `/staff` | Bán vé tại quầy (thanh toán xong tự mở hộp thoại in vé, cùng mẫu ảnh vé online), bán combo, kiểm vé (quét QR), đơn & combo, sự cố, ca làm | Nhân viên |
| `/pay/demo/{token}` | Trang thanh toán mô phỏng (mở từ mã QR, không trừ tiền thật) | Khách hàng |
| `/swagger-ui/index.html` | Tài liệu và thử API (Swagger UI). Đặc tả JSON: `/v3/api-docs` | Lập trình viên |

Gọi API ghi dữ liệu trên Swagger: đăng nhập trên trình duyệt trước để có phiên, rồi gửi kèm CSRF token lấy từ `GET /api/auth/csrf`
(header `X-CSRF-TOKEN`).

## Tài khoản demo

Các tài khoản này được tạo ở lần chạy đầu nếu chưa có. Tài khoản cũ không bị ghi đè.

| Vai trò | Email | Mật khẩu | Trang sau khi đăng nhập |
| --- | --- | --- | --- |
| Quản trị viên (Admin) | `admin@gmail.com` | `12345678` | `/admin.html` |
| Quản lý rạp (Manager) | `quanly@bbcinema.vn` | `12345678` | `/manager/operations` |
| Nhân viên (Staff) | `nhanvien@bbcinema.vn` | `12345678` | `/staff` |
| Khách hàng (Customer) | `khachhang@bbcinema.vn` | `12345678` | `/home` |

Quản lý và Nhân viên demo được gán vào rạp đầu tiên đang hoạt động. Nhân viên demo có sẵn ca làm 08:00–23:30 trong 7 ngày tới.
Đây là mật khẩu demo, cần đổi hoặc tắt (`BBCINEMA_DEMO_ACCOUNTS=false`) nếu đưa lên môi trường thật.

### Tài khoản trong dữ liệu hoạt động mẫu

Các tài khoản sau dùng chung mật khẩu demo ở trên. `<rạp>` là một trong `hoankiem`, `caugiay`, `benthanh`, `thuduc`, `haichau`, `ninhkieu`.

| Vai trò | Email | Ghi chú |
| --- | --- | --- |
| Quản lý rạp | `quanly.<rạp>@bbcinema.vn` | Chỉ tạo cho rạp chưa có Quản lý. Rạp đầu tiên đã có `quanly@bbcinema.vn` |
| Nhân viên | `nhanvien.<rạp>1@bbcinema.vn`, `…2`, `…3` | 3 người mỗi rạp; rạp đã có từ 2 nhân viên khác thì thêm 2 người |
| Khách hàng | `khachmau0001@bbcinema.vn` … `khachmau1200@bbcinema.vn` | Có đơn đã mua, vé, điểm và hạng thành viên |

Mỗi ngày có ca sáng 08:00–15:45 và ca chiều 15:15–00:30 (sang hôm sau), nhân viên mẫu luân phiên nhau.
Ca đã qua được xác nhận, bàn giao tiền mặt và kết ca như khi nhân viên làm trên ứng dụng; ca trong 7 ngày tới ở trạng thái đã xếp lịch.
Mỗi lần khởi động, ứng dụng bổ sung đơn bán từ lần chạy trước đến hiện tại, soát vé cho các suất đã chiếu và kết thúc các ca đã hết giờ.
Dữ liệu đã có không bị xóa hay sửa. Tắt bằng `BBCINEMA_SAMPLE_ACTIVITY=false`.

## Một số quy tắc nghiệp vụ chính

- **Giữ ghế và chống đặt trùng.** Ghế được giữ 5 phút trong phiên đặt vé. Mọi thao tác giữ ghế và thanh toán của cùng một suất
  được xử lý lần lượt nhờ khóa dòng (`SELECT … FOR UPDATE`). CSDL còn chặn thêm bằng ràng buộc `UNIQUE(showtime_id, seat_id)` trên vé
  và chỉ mục duy nhất `ux_seat_holds_active_seat` (mỗi ghế chỉ có một lượt giữ đang hiệu lực).
- **Giá vé gợi ý** (`TicketPricing`, nút "Tính theo bảng giá" trên trang suất chiếu):
  - Suất trước 12:00: 65.000đ.
  - Thứ Hai – Thứ Năm: 80.000đ.
  - Thứ Sáu – Chủ nhật và ngày lễ (01/01, 30/04, 01/05, 02/09): 95.000đ.
  - Suất từ 22:00: giảm 10.000đ.
  - Phim 3D: cộng 30.000đ.
  - Ghế VIP/ghế đôi: giá ghế thường × số ô + phụ thu của loại ghế.

  Giá cuối cùng lưu theo từng suất nên vé đã bán không đổi giá. Các mức giá đổi được bằng thuộc tính `bbcinema.pricing.*`
  (ví dụ `--bbcinema.pricing.weekday-price=85000`).
- **Thanh toán và soát vé mô phỏng.** Đơn trực tuyến thanh toán qua mã QR mở trang `/pay/demo/{token}` và không trừ tiền thật.
  Có thể tắt bằng `BBCINEMA_DEMO_PAYMENT=false` và `BBCINEMA_DEMO_CHECKIN=false`.
- **Quên mật khẩu.** Khi chưa cấu hình SMTP, mã OTP được in ra console và hiện trên trang đăng nhập (chế độ demo).
  Mẫu cấu hình SMTP nằm ở `BbCinema/scripts/mail.properties.example`.

## Biến môi trường khác

| Biến | Mặc định | Ý nghĩa |
| --- | --- | --- |
| `BBCINEMA_SHOW_SQL` | `false` | In câu SQL ra console (bật khi cần gỡ lỗi) |
| `BBCINEMA_CATALOG_DATA` | `true` | Nạp danh mục mẫu: rạp, phim, combo, ưu đãi, lịch chiếu tuần hiện tại |
| `BBCINEMA_DEMO_ACCOUNTS` | `true` | Tạo tài khoản demo cho các vai trò |
| `BBCINEMA_SAMPLE_ACTIVITY` | `true` | Thêm dữ liệu hoạt động mẫu: nhân sự và ca làm từng rạp, khách hàng mẫu, đơn bán 30 ngày gần nhất. Chỉ thêm dòng còn thiếu |
| `BBCINEMA_DEMO_DATA` | `false` | Bộ dữ liệu hư cấu "(Mẫu)" cũ |
| `BBCINEMA_DEMO_PAYMENT` / `BBCINEMA_DEMO_CHECKIN` | `true` | Thanh toán QR mô phỏng / soát vé mô phỏng |
| `BBCINEMA_DEMO_OTP` | `true` | OTP quên mật khẩu ở chế độ demo khi chưa có SMTP |
| `BBCINEMA_POSTER_DIR` | `uploads/posters` | Thư mục lưu ảnh tải lên: poster phim, banner, ảnh sản phẩm |
| `BBCINEMA_OPEN_BROWSER` | `true` | Tự mở trình duyệt khi khởi động |

## Cơ sở dữ liệu

- `database/schema.sql`: DDL đầy đủ, gồm 31 bảng, khóa chính, khóa ngoại, UNIQUE, CHECK cho cột enum và chỉ mục.
  File được xuất bằng `pg_dump --schema-only` từ một CSDL trống do chính ứng dụng tạo từ entity.
  Đã khôi phục thử vào CSDL mới rồi chạy ứng dụng với `ddl-auto=validate`, kết quả khớp entity.
- `database/seed.sql`: dữ liệu mẫu do các bộ khởi tạo của ứng dụng sinh ra. Lịch chiếu cố định từ 04/12/2026 đến 10/12/2026.
  Mỗi lần khởi động, ứng dụng tự xếp suất chiếu cho những ngày còn trống trong 7 ngày tới (phòng nào trong ngày đã có suất thì giữ nguyên),
  nên chạy sau ngày 10/12/2026 vẫn có lịch chiếu để đặt vé.
  `seed.sql` không chứa dữ liệu hoạt động mẫu (nhân sự mẫu, ca làm, khách hàng mẫu, đơn hàng). Phần này phụ thuộc ngày chạy,
  nên ứng dụng tự thêm khi khởi động.

```bash
psql -U postgres -c "CREATE DATABASE bbcinema_db"
psql -U postgres -d bbcinema_db -f database/schema.sql
psql -U postgres -d bbcinema_db -f database/seed.sql
```

## Kiểm thử

```bash
cd BbCinema
./mvnw test
```

Lệnh trên chạy kiểm thử đơn vị và MockMvc. Các test cần PostgreSQL tự bỏ qua, trừ khi bật:

```bash
BBCINEMA_DATABASE_TEST=true ./mvnw test
```

Chế độ này cần PostgreSQL đang chạy và `bbcinema_db` đã được ứng dụng tạo bảng (chạy ứng dụng ít nhất một lần).
Dữ liệu test nằm trong transaction và được rollback. Riêng `BookingDatabaseTest` dùng một schema tạm riêng và tự xóa khi xong.
Có test cho tình huống nhiều khách cùng tranh một ghế: chỉ đúng một người giữ và thanh toán được.

```bash
cd frontend
npm test
```

## Khi nộp bài

Không cần nộp `BbCinema/target/` và `frontend/node_modules/`: hai thư mục này sinh lại được bằng `mvnw` và `npm install`,
và đã có trong `.gitignore`.
