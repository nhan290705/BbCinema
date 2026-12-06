# 2. Phân tích yêu cầu

Các yêu cầu trong chương này được tổng hợp từ mã nguồn hiện có, nên mỗi chức năng liệt kê đều đã được cài đặt.
Mã yêu cầu (FR-…) được dùng lại ở chương thiết kế và kiểm thử.

## 2.1. Tác nhân

| Tác nhân | Loại | Mô tả |
| --- | --- | --- |
| Khách vãng lai | Người | Chưa đăng nhập. Xem thông tin công khai, đăng ký, đăng nhập, khôi phục mật khẩu |
| Khách hàng | Người (vai trò `CUSTOMER`) | Kế thừa mọi quyền của khách vãng lai, thêm đặt vé, thanh toán, quản lý vé và tài khoản |
| Nhân viên | Người (vai trò `STAFF`) | Làm việc tại **một rạp được gán**. Bán tại quầy, soát vé, giao combo, ca làm, báo sự cố |
| Quản lý rạp | Người (vai trò `MANAGER`) | Điều hành **một rạp được gán**: tự xếp, sửa lịch chiếu và phân ca. Gửi đề xuất phim, phòng chiếu mới lên Admin |
| Admin | Người (vai trò `ADMIN`) | Quản trị dữ liệu dùng chung toàn chuỗi, duyệt đề xuất phim/phòng, xem báo cáo toàn chuỗi |
| Điện thoại quét QR | Hệ thống ngoài | Mở trang thanh toán mô phỏng `/pay/demo/{token}` từ mã QR. Không cần đăng nhập |
| Máy chủ email (SMTP) | Hệ thống ngoài, tùy chọn | Gửi OTP và vé điện tử khi được cấu hình |
| Bộ hẹn giờ | Hệ thống nội bộ | `BookingExpiryJob` chạy 15 giây/lần, nhả ghế và hủy đơn chờ đã hết hạn |

Quyền của Nhân viên và Quản lý luôn bị giới hạn trong rạp được gán. Tài khoản phải đang hoạt động và rạp được gán cũng phải
đang hoạt động (`StaffScope`). Sai vai trò hoặc tài khoản không hoạt động thì hệ thống trả 403 "Tài khoản không có quyền thực hiện";
chưa được gán rạp hoặc rạp ngừng hoạt động thì trả 403 "Tài khoản chưa được gán rạp đang hoạt động".

## 2.2. Yêu cầu chức năng

### 2.2.1. Khách vãng lai

| Mã | Chức năng | Ghi chú |
| --- | --- | --- |
| FR-KV-01 | Xem trang chủ: banner, phim đang chiếu, phim sắp chiếu, ưu đãi | Banner do Admin quản lý |
| FR-KV-02 | Tìm phim, xem danh sách phim đang chiếu / sắp chiếu | |
| FR-KV-03 | Xem chi tiết phim: poster, trailer, thời lượng, thể loại, phân loại độ tuổi (P, K, T13, T16, T18), lịch chiếu | |
| FR-KV-04 | Xem lịch chiếu của từng phim theo rạp và ngày, nhóm theo định dạng 2D/3D, kèm số ghế còn trống | Chỉ hiện suất đang mở bán và chưa bắt đầu |
| FR-KV-05 | Xem danh sách rạp, chọn "Rạp của bạn" | |
| FR-KV-06 | Xem trang ưu đãi | Các thẻ ưu đãi giới thiệu là nội dung cố định trên giao diện (có mã `BBCINEMA10`) |
| FR-KV-07 | Mua vé nhanh: chọn Phim → Rạp → Ngày → Suất ngay trên trang chủ | Khi vào bước chọn ghế thì được mời đăng nhập |
| FR-KV-08 | Đăng ký tài khoản khách hàng | Họ tên ≤ 100 ký tự; email duy nhất; SĐT `0` + 9 chữ số, duy nhất; mật khẩu ≥ 8 ký tự. Không tự đăng nhập sau khi đăng ký |
| FR-KV-09 | Đăng nhập (dùng chung cho mọi vai trò), chuyển đến trang làm việc theo vai trò | |
| FR-KV-10 | Quên mật khẩu bằng OTP 6 số qua email | OTP hiệu lực 10 phút, tối đa 5 lần nhập sai, gửi lại sau 60 giây. Chưa có SMTP thì OTP hiện trên màn hình (chế độ demo) |

### 2.2.2. Khách hàng

| Mã | Chức năng | Ghi chú |
| --- | --- | --- |
| FR-KH-01 | Mở phiên đặt vé cho một suất chiếu | Phiên 10 phút, không vượt giờ chiếu. Nếu khách còn phiên chưa thanh toán cho suất này (đang chọn ghế, hoặc đơn đang chờ thanh toán) thì dùng lại phiên đó; đã thanh toán thì mở phiên mới để mua thêm |
| FR-KH-02 | Xem sơ đồ ghế: ghế thường/VIP/đôi, lối đi, ghế đã bán, đang giữ, hỏng/khóa, giá từng loại | |
| FR-KH-03 | Chọn và giữ ghế 5 phút | Tối đa 8 ghế trên giao diện. Ghế liền nhau trong hàng, không qua lối đi. Chọn nhiều hàng thì mỗi hàng ≥ 2 ghế |
| FR-KH-04 | Bỏ chọn ghế hoặc hủy phiên, ghế được nhả ngay | |
| FR-KH-05 | Chọn bắp nước/combo theo thực đơn của rạp | Mỗi món 0–10, kiểm tra tồn kho |
| FR-KH-06 | Áp dụng mã giảm giá (voucher) | Phần trăm (có thể có mức giảm tối đa) hoặc số tiền cố định; điều kiện đơn tối thiểu, rạp áp dụng, thời hạn, số lượt |
| FR-KH-07 | Dùng điểm thành viên để giảm giá | 1 điểm = 50 đ, tối thiểu 100 điểm, tối đa 50% giá trị đơn sau voucher. Chỉ dùng khi đặt online |
| FR-KH-08 | Nhập thông tin người nhận vé (họ tên, SĐT, email) và tạo đơn chờ thanh toán | Hạn đơn bằng hạn giữ ghế |
| FR-KH-09 | Thanh toán bằng QR mô phỏng | Quét bằng điện thoại, xác nhận trên trang `/pay/demo/{token}` |
| FR-KH-10 | Nhận vé điện tử: mã QR, ảnh PNG, email | Email chỉ gửi khi có SMTP |
| FR-KH-11 | Xem danh sách vé/đơn (10 đơn mỗi trang), chi tiết đơn, gửi lại vé qua email | |
| FR-KH-12 | Hủy đơn chưa thanh toán, hoặc hủy vé đã thanh toán theo chính sách hoàn tiền | Xem UC03 |
| FR-KH-13 | Xem hạng thành viên, số điểm, lịch sử điểm | Tích điểm tự động sau thanh toán |
| FR-KH-14 | Xem và đánh dấu đã đọc thông báo (15 mục mỗi trang) | Thông báo đặt vé, thanh toán, điểm/hạng, đổi/hủy suất |
| FR-KH-15 | Sửa hồ sơ (họ tên, SĐT), đổi mật khẩu | Đổi mật khẩu cần mật khẩu cũ, xong thì phải đăng nhập lại |

### 2.2.3. Nhân viên

| Mã | Chức năng | Ghi chú |
| --- | --- | --- |
| FR-NV-01 | Xem tổng quan rạp được gán và lịch chiếu trong ngày | |
| FR-NV-02 | Nhận ca: xác nhận bắt đầu ca, nhập tiền đầu ca | Từ 30 phút trước giờ bắt đầu ca. Nếu ca trước đã bàn giao cho ca này thì tiền đầu ca lấy theo tiền cuối ca trước |
| FR-NV-03 | Bàn giao ca: nhập tiền mặt thực tế, ghi chú chênh lệch, chọn ca nhận bàn giao | Tiền dự kiến = tiền đầu ca + tiền mặt bán được. Lệch thì bắt buộc ghi chú |
| FR-NV-04 | Bán vé tại quầy: chọn suất, chọn ghế, thêm combo, thu tiền mặt hoặc QR mô phỏng; thanh toán xong tự mở hộp thoại in vé | Cần ca đang làm. Không dùng điểm thành viên. Số tiền nhận phải khớp tổng đơn. Vé in là ảnh vé PNG cùng mẫu với vé điện tử của đơn online |
| FR-NV-05 | Bán combo/dịch vụ không kèm vé (tiền mặt hoặc QR) | Đơn QR chờ 5 phút, hủy được |
| FR-NV-06 | Soát vé: quét QR bằng camera hoặc nhập mã đơn/mã vé, xem trước rồi xác nhận | Xem UC05 |
| FR-NV-07 | Tra cứu đơn, giao combo cho khách, in lại vé, gửi lại vé qua email | Giao combo, in lại và gửi lại vé được ghi nhật ký |
| FR-NV-08 | Báo sự cố: ghế, thanh toán, combo, vận hành, bàn giao; có thể gắn suất chiếu/đơn | Yêu cầu bảo trì do Quản lý tiếp nhận |

### 2.2.4. Quản lý rạp

| Mã | Chức năng | Ghi chú |
| --- | --- | --- |
| FR-QL-01 | Xem tổng quan rạp: suất trong ngày, vé đã bán/đã soát, combo chưa giao, sự cố mở, doanh thu ngày/tháng | |
| FR-QL-02 | Quản lý nhân viên của rạp: tạo tài khoản STAFF, sửa thông tin, khóa/mở khóa, xem hoạt động | Không xóa tài khoản |
| FR-QL-03 | Xem lịch chiếu theo ngày (mỗi phòng một hàng trên trục giờ, có 15 phút dọn phòng) và lịch 7 ngày kèm cảnh báo (trùng giờ, thiếu 15 phút dọn phòng, không có nhân viên trực) | |
| FR-QL-04 | Tạo suất chiếu cho rạp mình (trạng thái "đã lên lịch"; nhập giá ghế thường, có nút điền giá gợi ý theo bảng giá; bấm khoảng trống trên lịch theo ngày để điền sẵn phòng, giờ), mở bán, hủy suất | Hủy suất đã bán thì hoàn tiền tự động |
| FR-QL-05 | Sửa, dời suất chưa bắt đầu của rạp mình, áp dụng ngay không cần Admin duyệt: kéo khối suất trên lịch theo ngày (bước 5 phút) để dời giờ, đổi phòng, hoặc mở biểu mẫu sửa phim, phòng, giờ, giá, định dạng | Suất đã có vé hoặc ghế đang giữ: chỉ dời giờ trong cùng phòng, bắt buộc ghi lý do, khách đã đặt nhận thông báo |
| FR-QL-06 | Đề xuất phim hoặc phòng chiếu mới, chờ Admin duyệt | Suất chiếu không qua đề xuất (xem FR-QL-04, FR-QL-05) |
| FR-QL-07 | Xem danh sách lượt soát vé | Chỉ xem |
| FR-QL-08 | Phân ca theo ngày (mỗi nhân viên một hàng, hàng "Suất cần người" chỉ ra khoảng giờ có suất chưa ai trực), dời ca chưa bắt đầu hoặc giao ca cho nhân viên khác của rạp (ghi lý do), chốt tiền ca khi nhân viên chưa bàn giao, đánh dấu vắng | Ca ≤ 24 giờ, không trùng ca của cùng nhân viên. Không đổi người nhận ca khi ca trước đã chọn bàn giao tiền cho ca này |
| FR-QL-09 | Tra cứu đơn và hoàn tiền 100% cho đơn đã thanh toán của rạp | Lý do 5–500 ký tự |
| FR-QL-10 | Quản lý tồn kho sản phẩm và trạng thái bán; xem danh sách giao combo | |
| FR-QL-11 | Tạo phòng (sinh sơ đồ ghế tự động), đổi tên phòng, chuyển phòng sang bảo trì / hoạt động, đổi tình trạng ghế (trống/khóa/hỏng); chỉnh sơ đồ ghế phòng của rạp mình bằng trình thiết kế sơ đồ ghế và nhân bản sơ đồ sang phòng mới | Cùng quy tắc khóa sửa cấu trúc như FR-AD-08. Loại ghế mới do Admin tạo |
| FR-QL-12 | Xem và xử lý sự cố do nhân viên báo | Bắt buộc ghi chú xử lý |
| FR-QL-13 | Quản lý yêu cầu bảo trì (mở, đang xử lý, đóng; chi phí) | |
| FR-QL-14 | Báo cáo rạp (tối đa 31 ngày; lọc theo ca, phim, phòng, kênh bán), doanh thu quầy theo nhân viên, xuất CSV | |
| FR-QL-15 | Xem nhật ký thao tác (tối đa 31 ngày, 250 dòng, lọc theo loại thao tác) | |

### 2.2.5. Admin

| Mã | Chức năng | Ghi chú |
| --- | --- | --- |
| FR-AD-01 | Tổng quan toàn chuỗi và báo cáo doanh thu, số vé, tỷ lệ lấp đầy theo ngày/tuần/tháng, theo phim và theo rạp | Mặc định 30 ngày gần nhất |
| FR-AD-02 | Tạo tài khoản nhân sự (Admin, Quản lý, Nhân viên), gán rạp | Chỉ tạo mới |
| FR-AD-03 | Quản lý phim: thêm, sửa, đổi trạng thái (sắp chiếu, đang chiếu, ngừng chiếu, ẩn), tải poster, trailer | Poster JPEG/PNG ≤ 5 MB. Không xóa phim |
| FR-AD-04 | Quản lý thể loại: thêm, sửa, xóa | Không xóa thể loại đang gán cho phim |
| FR-AD-05 | Quản lý tỉnh/thành và rạp (hoạt động, bảo trì, lưu trữ) | |
| FR-AD-06 | Quản lý phòng chiếu và sinh sơ đồ ghế theo số hàng/cột, hàng ghế VIP/đôi | |
| FR-AD-07 | Quản lý loại ghế và phụ thu | Ghế đôi chiếm 2 ô |
| FR-AD-08 | Thiết kế sơ đồ ghế (đặt lối đi, đổi loại ghế, khóa ghế), sao chép sơ đồ sang phòng mới | Khóa sửa cấu trúc khi phòng đã từng có vé hoặc dữ liệu giữ ghế, hoặc còn suất đã lên lịch/đang mở bán chưa kết thúc |
| FR-AD-09 | Quản lý suất chiếu: tạo (mở bán ngay), sửa, đổi trạng thái, hủy | Xem UC04 |
| FR-AD-10 | Thiết lập giá vé theo từng loại ghế cho mỗi suất, có bảng giá gợi ý | |
| FR-AD-11 | Quản lý sản phẩm bắp nước/combo (thêm, sửa; ảnh nhập địa chỉ hoặc tải từ máy) và voucher (thêm; xem số lượt đã dùng và còn lại) | Ảnh JPEG/PNG ≤ 5 MB |
| FR-AD-12 | Quản lý banner trang chủ: thêm, sửa, xóa, sắp xếp, tải ảnh | |
| FR-AD-13 | Duyệt hoặc từ chối đề xuất phim, phòng chiếu mới của Quản lý | Duyệt bằng cách tạo nội dung từ đề xuất |

### 2.2.6. Chức năng tự động của hệ thống

| Mã | Chức năng |
| --- | --- |
| FR-HT-01 | Nhả ghế giữ quá hạn, kết thúc phiên đặt vé quá hạn, chuyển đơn chờ quá hạn sang "hết hạn" và trả lại voucher, tồn kho, điểm (15 giây/lần) |
| FR-HT-02 | Tích điểm sau khi đơn được thanh toán, xét lên hạng (Member, Silver từ 2.000 điểm, Gold từ 5.000 điểm) |
| FR-HT-03 | Hoàn tiền 100% cho mọi đơn đã thanh toán khi suất chiếu bị hủy, gửi thông báo cho khách |
| FR-HT-04 | Nạp dữ liệu mẫu (rạp, phòng, ghế, phim, suất chiếu 7 ngày, tài khoản demo) khi khởi động; thêm dữ liệu hoạt động mẫu: nhân sự và ca làm từng rạp, khách hàng mẫu, đơn bán tối đa 30 ngày gần nhất |

## 2.3. Yêu cầu phi chức năng

| Mã | Nhóm | Yêu cầu | Cách đáp ứng trong hệ thống |
| --- | --- | --- | --- |
| NFR-01 | Bảo mật | Mật khẩu không lưu dạng rõ | BCrypt (`BCryptPasswordEncoder`), mật khẩu ≤ 72 byte |
| NFR-02 | Bảo mật | Chống giả mạo yêu cầu (CSRF) | Mọi request thay đổi dữ liệu phải gửi header `X-CSRF-TOKEN`. Token đổi mới sau khi đăng nhập |
| NFR-03 | Bảo mật | Phân quyền theo vai trò | Spring Security theo tiền tố URL `/api/admin`, `/api/manager`, `/api/staff`, `/api/customer`. Nhân viên/Quản lý bị giới hạn theo rạp. API trả 401/403 dạng JSON, trình duyệt được chuyển về `/login` |
| NFR-04 | Bảo mật | Phiên đăng nhập an toàn | Phiên phía máy chủ (cookie `JSESSIONID`), đổi mã phiên khi đăng nhập |
| NFR-05 | Bảo mật | Tệp tải lên an toàn | Poster được kiểm tra định dạng thật, kích thước, số điểm ảnh, mã hóa lại và lưu bằng tên ngẫu nhiên |
| NFR-06 | Toàn vẹn dữ liệu | Không bán trùng ghế | Khóa dòng phòng chiếu và suất chiếu khi giữ ghế; ràng buộc `UNIQUE(showtime_id, seat_id)` trên vé; chỉ mục duy nhất một phần cho lượt giữ ghế đang hiệu lực |
| NFR-07 | Toàn vẹn dữ liệu | Không thanh toán / phát vé hai lần | Tạo đơn và xác nhận thanh toán có tính lũy đẳng (gọi lại trả cùng kết quả) |
| NFR-08 | Toàn vẹn dữ liệu | Không trùng lịch phòng | Kiểm tra chồng giờ kèm 15 phút dọn phòng, kể cả suất qua nửa đêm |
| NFR-09 | Thời gian | Thống nhất múi giờ | Đồng hồ máy chủ `Asia/Ho_Chi_Minh`. Đồng hồ đếm ngược trên giao diện lấy hạn từ máy chủ |
| NFR-10 | Hiệu năng | Danh sách lớn không tải một lần | Phân trang (đơn 10/trang, thông báo 15/trang, suất chiếu Admin ≤ 100/trang); báo cáo giới hạn khoảng ngày |
| NFR-11 | Khả dụng | Dễ dùng cho người Việt | Giao diện và thông báo lỗi tiếng Việt; số tiền hiển thị kiểu Việt Nam (ví dụ 130.000 ₫) |
| NFR-12 | Khả dụng | Dùng được trên điện thoại | Giao diện web responsive; trang thanh toán QR `/pay/demo/{token}` được thiết kế cho màn hình điện thoại |
| NFR-13 | Khả năng bảo trì | Mã nguồn dễ đọc, dễ kiểm thử | Kiến trúc phân lớp controller – service – repository; 167 test tự động phía máy chủ, 12 test phía giao diện |
| NFR-14 | Khả năng bảo trì | Có tài liệu API | Swagger UI tại `/swagger-ui/index.html` (springdoc) |
| NFR-15 | Triển khai | Cài đặt đơn giản | Một ứng dụng Spring Boot phục vụ cả API và giao diện; cấu hình CSDL qua biến môi trường; tự tạo bảng và dữ liệu mẫu |

## 2.4. Biểu đồ Use Case

### 2.4.1. Biểu đồ Use Case tổng quát

```plantuml
@startuml
left to right direction
skinparam packageStyle rectangle
actor "Khách vãng lai" as Guest
actor "Khách hàng" as Customer
actor "Nhân viên" as Staff
actor "Quản lý rạp" as Manager
actor "Admin" as Admin
actor "Điện thoại quét QR" as Phone
actor "Bộ hẹn giờ" as Timer
Customer --|> Guest

rectangle "Hệ thống BB Cinema" {
  usecase "Xem phim, lịch chiếu,\nrạp, ưu đãi" as UC_Browse
  usecase "Đăng ký / Đăng nhập /\nQuên mật khẩu" as UC_Auth
  usecase "Đặt vé" as UC01
  usecase "Thanh toán" as UC02
  usecase "Hoàn vé" as UC03
  usecase "Quản lý vé, điểm,\nthông báo, hồ sơ" as UC_Account
  usecase "Bán vé, combo tại quầy" as UC_POS
  usecase "Soát vé" as UC05
  usecase "Giao combo, in/gửi lại vé" as UC_Order
  usecase "Nhận / bàn giao ca" as UC_Shift
  usecase "Báo sự cố" as UC_Incident
  usecase "Điều hành rạp\n(nhân viên, ca, kho,\nphòng, bảo trì, báo cáo)" as UC_Operate
  usecase "Quản lý suất chiếu" as UC04
  usecase "Gửi đề xuất" as UC_Propose
  usecase "Quản lý danh mục\n(phim, rạp, phòng, ghế,\ncombo, voucher, banner)" as UC_Catalog
  usecase "Tạo tài khoản nhân sự" as UC_Employee
  usecase "Duyệt đề xuất" as UC_Review
  usecase "Xem báo cáo doanh thu" as UC_Report
  usecase "Nhả ghế, hủy đơn quá hạn" as UC_Expire
}

Guest --> UC_Browse
Guest --> UC_Auth
Customer --> UC01
Customer --> UC02
Customer --> UC03
Customer --> UC_Account
UC01 ..> UC02 : <<include>>
Phone --> UC02
Staff --> UC_POS
Staff --> UC05
Staff --> UC_Order
Staff --> UC_Shift
Staff --> UC_Incident
Manager --> UC_Operate
Manager --> UC04
Manager --> UC03
Manager --> UC_Propose
Admin --> UC04
Admin --> UC_Catalog
Admin --> UC_Employee
Admin --> UC_Review
Admin --> UC_Report
Timer --> UC_Expire
@enduml
```

### 2.4.2. Phân rã Use Case của Khách hàng

```plantuml
@startuml
left to right direction
actor "Khách hàng" as Customer
actor "Điện thoại quét QR" as Phone
rectangle "Đặt vé và thanh toán" {
  usecase "Đặt vé" as UC01
  usecase "Chọn suất chiếu\n(trang phim / lịch chiếu /\nMua vé nhanh)" as UC0101
  usecase "Chọn và giữ ghế" as UC0102
  usecase "Chọn bắp nước" as UC0103
  usecase "Áp dụng voucher" as UC0104
  usecase "Dùng điểm thành viên" as UC0105
  usecase "Hủy phiên / bỏ chọn ghế" as UC0106
  usecase "Thanh toán QR mô phỏng" as UC02
  usecase "Nhận vé điện tử\n(QR, PNG, email)" as UC0201
}
rectangle "Sau khi mua" {
  usecase "Xem danh sách, chi tiết vé" as UC_Tickets
  usecase "Gửi lại vé qua email" as UC_Resend
  usecase "Hủy đơn chưa thanh toán" as UC_CancelPending
  usecase "Hoàn vé theo chính sách" as UC03
  usecase "Xem điểm, hạng thành viên" as UC_Loyalty
  usecase "Xem thông báo" as UC_Notify
  usecase "Sửa hồ sơ, đổi mật khẩu" as UC_Profile
}
Customer --> UC01
UC01 ..> UC0101 : <<include>>
UC01 ..> UC0102 : <<include>>
UC0103 ..> UC01 : <<extend>>
UC0104 ..> UC01 : <<extend>>
UC0105 ..> UC01 : <<extend>>
UC0106 ..> UC01 : <<extend>>
UC01 ..> UC02 : <<include>>
UC02 ..> UC0201 : <<include>>
Phone --> UC02
Customer --> UC_Tickets
UC_Resend ..> UC_Tickets : <<extend>>
UC_CancelPending ..> UC_Tickets : <<extend>>
UC03 ..> UC_Tickets : <<extend>>
Customer --> UC_Loyalty
Customer --> UC_Notify
Customer --> UC_Profile
@enduml
```

### 2.4.3. Phân rã Use Case của Nhân viên

```plantuml
@startuml
left to right direction
actor "Nhân viên" as Staff
rectangle "Trang nhân viên (/staff)" {
  usecase "Nhận ca" as S1
  usecase "Bàn giao ca" as S2
  usecase "Bán vé tại quầy" as S3
  usecase "Bán combo / dịch vụ" as S4
  usecase "Thu tiền mặt" as S5
  usecase "Thu bằng QR mô phỏng" as S6
  usecase "Soát vé" as UC05
  usecase "Quét QR bằng camera" as S7
  usecase "Nhập mã đơn / mã vé" as S8
  usecase "Tra cứu đơn" as S9
  usecase "Giao combo" as S10
  usecase "In lại / gửi lại vé" as S11
  usecase "Báo sự cố" as S12
}
Staff --> S1
Staff --> S2
Staff --> S3
Staff --> S4
S3 ..> S1 : <<include>>\n(cần ca đang làm)
S4 ..> S1 : <<include>>
S5 ..> S3 : <<extend>>
S6 ..> S3 : <<extend>>
S5 ..> S4 : <<extend>>
S6 ..> S4 : <<extend>>
Staff --> UC05
S7 ..> UC05 : <<extend>>
S8 ..> UC05 : <<extend>>
Staff --> S9
S10 ..> S9 : <<extend>>
S11 ..> S9 : <<extend>>
Staff --> S12
@enduml
```

### 2.4.4. Phân rã Use Case của Quản lý rạp

```plantuml
@startuml
left to right direction
actor "Quản lý rạp" as Manager
actor "Admin" as Admin
rectangle "Trang điều hành (/manager/operations)" {
  usecase "Xem tổng quan rạp" as M1
  usecase "Quản lý nhân viên\n(tạo, sửa, khóa/mở khóa)" as M2
  usecase "Phân ca theo ngày, dời ca,\ngiao ca, đánh dấu vắng" as M3
  usecase "Chốt tiền quầy" as M4
  usecase "Quản lý suất chiếu\n(tạo, sửa, dời, mở bán, hủy)" as UC04
  usecase "Đề xuất phim / phòng mới" as M6
  usecase "Xem lượt soát vé" as M7
  usecase "Hoàn tiền đơn" as UC03
  usecase "Quản lý tồn kho sản phẩm" as M8
  usecase "Quản lý phòng, sơ đồ ghế" as M9
  usecase "Xử lý sự cố" as M10
  usecase "Quản lý bảo trì" as M11
  usecase "Báo cáo, xuất CSV" as M12
  usecase "Xem nhật ký thao tác" as M13
}
Manager --> M1
Manager --> M2
Manager --> M3
Manager --> M4
Manager --> UC04
Manager --> M6
Manager --> M7
Manager --> UC03
Manager --> M8
Manager --> M9
Manager --> M10
Manager --> M11
Manager --> M12
Manager --> M13
M6 --> Admin : chờ duyệt
@enduml
```

### 2.4.5. Phân rã Use Case của Admin

```plantuml
@startuml
left to right direction
actor "Admin" as Admin
rectangle "Trang quản trị" {
  usecase "Xem tổng quan,\nbáo cáo doanh thu" as A1
  usecase "Tạo tài khoản nhân sự" as A2
  usecase "Quản lý phim, poster" as A3
  usecase "Quản lý thể loại" as A4
  usecase "Quản lý tỉnh/thành, rạp" as A5
  usecase "Quản lý phòng chiếu" as A6
  usecase "Quản lý loại ghế, phụ thu" as A7
  usecase "Thiết kế sơ đồ ghế" as A8
  usecase "Quản lý suất chiếu" as UC04
  usecase "Thiết lập giá vé" as A9
  usecase "Xem bảng giá gợi ý" as A10
  usecase "Quản lý combo (ảnh), voucher" as A11
  usecase "Quản lý banner trang chủ" as A12
  usecase "Duyệt đề xuất phim, phòng\n(tạo nội dung từ đề xuất)" as A13
}
Admin --> A1
Admin --> A2
Admin --> A3
Admin --> A4
Admin --> A5
Admin --> A6
Admin --> A7
Admin --> A8
Admin --> UC04
UC04 ..> A9 : <<include>>
A10 ..> A9 : <<extend>>
Admin --> A11
Admin --> A12
Admin --> A13
@enduml
```

## 2.5. Đặc tả Use Case

### 2.5.1. UC01 – Đặt vé

| Mục | Nội dung |
| --- | --- |
| Tác nhân chính | Khách hàng |
| Tác nhân phụ | Bộ hẹn giờ (nhả ghế quá hạn) |
| Mô tả | Khách chọn suất chiếu, chọn ghế trên sơ đồ, chọn thêm bắp nước, ưu đãi và tạo đơn chờ thanh toán |
| Tiền điều kiện | Khách đã đăng nhập bằng tài khoản `CUSTOMER` đang hoạt động. Suất chiếu ở trạng thái "đang mở bán" và chưa bắt đầu. Phim, rạp, phòng đang hoạt động |
| Hậu điều kiện (thành công) | Có một đơn ở trạng thái `PENDING` gắn với phiên đặt vé (`CHECKOUT`), các ghế đã chọn đang được giữ (`HOLDING`) cho khách đến hết hạn |
| Hậu điều kiện (thất bại) | Không ghế nào bị giữ thêm. Đơn (nếu có) không được tạo |

**Luồng sự kiện chính**

1. Khách chọn phim, rạp, ngày và suất chiếu (từ trang chi tiết phim, trang lịch chiếu hoặc ô "Mua vé nhanh").
2. Hệ thống mở phiên đặt vé cho suất đó. Phiên có hạn 10 phút và không vượt quá giờ bắt đầu suất chiếu.
   Nếu khách còn phiên chưa thanh toán cho suất này (`ACTIVE`, hoặc `CHECKOUT` với đơn `PENDING`) thì hệ thống trả lại phiên đó,
   không đặt lại đồng hồ. Phiên có đơn đã thanh toán không được dùng lại, nên khách vẫn mua thêm vé cho cùng suất được.
3. Hệ thống hiển thị sơ đồ ghế: vị trí, lối đi, loại ghế (thường/VIP/đôi), giá từng loại và trạng thái từng ghế
   (trống, đang giữ, đã bán, hỏng/khóa), cùng một đồng hồ đếm ngược: hạn giữ ghế ("Giữ ghế"), hoặc hạn phiên ("Phiên đặt")
   khi chưa giữ ghế nào.
4. Khách chọn ghế trên sơ đồ và bấm "Xác nhận ghế". Giao diện kiểm tra trước quy tắc liền nhau; máy chủ khóa phòng chiếu và suất chiếu,
   kiểm tra lại quy tắc chọn ghế, rồi tạo lượt giữ ghế 5 phút.
5. Khách sang bước bắp nước, chọn món theo thực đơn của rạp. Hệ thống tính lại tổng tiền.
6. Khách nhập mã giảm giá và/hoặc số điểm muốn dùng. Hệ thống kiểm tra điều kiện và hiển thị số tiền được giảm.
7. Khách kiểm tra thông tin người nhận vé (họ tên, SĐT, email), tick "Tôi đã kiểm tra thông tin và đồng ý với điều khoản đặt vé."
   và bấm "Tạo mã QR thanh toán".
8. Hệ thống kiểm tra lại ghế còn đang giữ và tồn kho, tạo đơn `PENDING` với hạn bằng hạn giữ ghế sớm nhất,
   trừ lượt dùng voucher, tồn kho và điểm đã dùng, chuyển phiên sang `CHECKOUT`, rồi chuyển sang UC02.

**Luồng thay thế / ngoại lệ**

| Bước | Điều kiện | Xử lý của hệ thống |
| --- | --- | --- |
| 1a | Khách chưa đăng nhập | Hiện "Vui lòng đăng nhập để chọn ghế và đặt vé." Sau khi đăng nhập, quay về trang chi tiết của phim đã chọn |
| 2a | Suất chưa mở bán, đã bắt đầu, hoặc phim/rạp/phòng ngừng phục vụ | Báo "Suất chiếu chưa mở bán, đã bắt đầu hoặc phim/rạp/phòng đang ngừng phục vụ" |
| 4a | Ghế không liền nhau hoặc qua lối đi | Báo "Phải chọn các ghế liền nhau trong từng hàng, không qua lối đi". Không ghế nào bị giữ |
| 4b | Chọn nhiều hàng nhưng có hàng chỉ 1 ghế | Báo "Khi chọn nhiều hàng, mỗi hàng cần ít nhất 2 ghế liền nhau" |
| 4c | Ghế vừa bị người khác giữ/mua, hoặc ghế hỏng/khóa | Trả 409 "Ghế … không còn trống. Vui lòng chọn lại" và tải lại sơ đồ. Khi hai khách giành cùng một ghế, chỉ một người giữ được |
| 4d | Ghế chưa có giá cho suất này | Báo "Ghế chưa được thiết lập giá cho suất chiếu" |
| 4e | Khách chọn lại ghế khác | Hệ thống thay toàn bộ nhóm ghế. Hạn giữ ghế giữ nguyên mốc sớm nhất, không được gia hạn |
| 4f | Khách bỏ chọn ghế | Ghế được nhả ngay, phiên vẫn `ACTIVE` để chọn lại |
| 4g | Khách hủy phiên | Ghế được nhả ngay, phiên chuyển `CANCELLED` |
| 5a | Món không còn đủ số lượng | Báo "Số lượng bắp nước không còn đủ. Vui lòng chọn lại" |
| 6a | Mã giảm giá sai, hết hạn, hết lượt, sai rạp, chưa đạt giá trị tối thiểu | Báo lỗi tương ứng, ví dụ "Mã ưu đãi đã hết hạn hoặc hết lượt", "Đơn chưa đạt giá trị tối thiểu của mã ưu đãi" |
| 6b | Điểm dùng < 100, vượt số dư hoặc vượt 50% giá trị đơn | Không cho áp dụng số điểm đó |
| 3–7 | Hết 5 phút giữ ghế | Bộ hẹn giờ nhả ghế. Phiên vẫn `ACTIVE` để khách chọn lại (nếu phiên đã `CHECKOUT` thì phiên và đơn chuyển `EXPIRED`) |
| 3–8 | Hết 10 phút phiên | Bộ hẹn giờ nhả ghế, phiên chuyển `EXPIRED`. Khách thao tác tiếp thì nhận "Phiên chọn ghế đã hết hạn. Vui lòng mở phiên mới" |
| 8a | Khách bấm thanh toán nhiều lần | Trả lại đúng đơn đã tạo, không tạo đơn mới, không kéo dài thời gian giữ ghế |

### 2.5.2. UC02 – Thanh toán

| Mục | Nội dung |
| --- | --- |
| Tác nhân chính | Khách hàng |
| Tác nhân phụ | Điện thoại quét QR; Máy chủ email (nếu có); Nhân viên (biến thể thanh toán tại quầy) |
| Mô tả | Khách thanh toán đơn chờ bằng QR mô phỏng. Hệ thống ghi nhận thanh toán và phát vé điện tử |
| Tiền điều kiện | Có đơn `PENDING` chưa hết hạn và các ghế của đơn vẫn đang được giữ. Thanh toán mô phỏng đang bật |
| Hậu điều kiện (thành công) | Đơn `PAID`; có bản ghi thanh toán `DEMO_QR` thành công; mỗi ghế có một vé `VALID`; lượt giữ ghế chuyển `CONVERTED_TO_TICKET`; khách được cộng điểm và nhận thông báo |
| Hậu điều kiện (thất bại) | Không có vé nào được phát. Đơn quá hạn chuyển `EXPIRED`, ghế được nhả |

**Luồng sự kiện chính**

1. Hệ thống hiển thị mã QR thanh toán, số tiền phải trả và thời gian còn lại của đơn.
2. Khách quét QR bằng điện thoại. Điện thoại mở trang `/pay/demo/{token}` (không cần đăng nhập), hiển thị mã đơn,
   số tiền và trạng thái đơn.
3. Khách bấm "Xác nhận thanh toán mô phỏng" trên điện thoại.
4. Hệ thống khóa dòng phòng chiếu rồi suất chiếu, kiểm tra đơn còn `PENDING`, còn hạn, ghế vẫn được giữ và giá ghế không đổi.
5. Hệ thống ghi thanh toán thành công, chuyển đơn sang `PAID`, chuyển lượt giữ ghế thành vé `VALID` (mỗi ghế một mã vé).
6. Hệ thống cộng điểm thành viên theo hạng, tạo thông báo "Đã phát vé mô phỏng BB Cinema" và gửi email kèm ảnh vé nếu có SMTP.
7. Trang đơn trên máy tính (`#/ticket/{mã đơn}`, hỏi trạng thái đơn 2 giây/lần) tự hiển thị thành vé: mã QR của đơn, danh sách ghế,
   combo, nút tải ảnh vé PNG.

**Luồng thay thế / ngoại lệ**

| Bước | Điều kiện | Xử lý của hệ thống |
| --- | --- | --- |
| 3a | Đơn đã hết hạn hoặc đã bị hủy | Trả 410 "Đơn đã hết hạn hoặc đã bị hủy". Không phát vé |
| 3b | Bấm xác nhận lần thứ hai | Không tạo thêm thanh toán hay vé |
| 3c | Mã thanh toán không tồn tại | Báo "Không tìm thấy mã thanh toán" |
| 3d | Thanh toán mô phỏng bị tắt trong cấu hình | Báo "Thanh toán mô phỏng đang tắt" |
| 1a | Khách bấm hủy đơn trước khi trả tiền | Đơn chuyển `EXPIRED`, ghế được nhả, trả lại lượt voucher, tồn kho và điểm đã dùng |
| 1b | Hết hạn mà không thanh toán | Bộ hẹn giờ xử lý như 1a |
| — | **Biến thể tại quầy**: Nhân viên bấm "Ghi nhận tiền mặt" | Sau bước "Giữ ghế và tính tiền", nhân viên bấm "Ghi nhận tiền mặt" và xác nhận "Đã nhận đủ tiền". Hệ thống kiểm tra số tiền ghi nhận khớp tổng đơn, ghi thanh toán `CASH_AT_COUNTER`, phát vé ngay và cộng vào doanh thu ca |
| — | **Biến thể tại quầy**: Nhân viên bấm "Tạo QR thanh toán" | Như luồng chính: khách quét QR trên màn hình quầy và xác nhận |

### 2.5.3. UC03 – Hoàn vé

| Mục | Nội dung |
| --- | --- |
| Tác nhân chính | Khách hàng (tự hủy vé online) |
| Tác nhân khác | Quản lý rạp (hoàn tiền đơn); Admin hoặc Quản lý (khi hủy suất chiếu) |
| Mô tả | Hủy một đơn đã thanh toán, hoàn tiền theo chính sách và mở bán lại ghế |
| Tiền điều kiện | Đơn ở trạng thái `PAID`. Với khách tự hủy: đơn mua online, chưa soát vé, chưa nhận bắp nước, suất chưa bị hủy và còn hơn 2 giờ trước giờ chiếu |
| Hậu điều kiện | Đơn `REFUNDED`; có một bản ghi hoàn tiền; vé bị thu hồi và ghế được bán lại; lượt voucher và tồn kho (nếu combo chưa giao) được trả lại; điểm đã dùng được trả lại, điểm đã tích bị thu hồi |

**Chính sách hoàn tiền khi khách tự hủy**

| Thời điểm hủy | Tiền hoàn |
| --- | --- |
| Trước giờ chiếu hơn 24 giờ | 100% số tiền đã trả |
| Từ 24 giờ đến trước 2 giờ trước giờ chiếu | 70% (làm tròn xuống đồng), rạp giữ 30% làm phí hủy |
| Trong vòng 2 giờ trước giờ chiếu | Không cho hủy online |

Ví dụ: đơn 185.000 đ hủy lúc còn 10 giờ trước suất chiếu thì được hoàn 129.500 đ, phí hủy 55.500 đ.

**Luồng sự kiện chính (khách tự hủy)**

1. Khách mở "Vé của tôi" và chọn một đơn đã thanh toán.
2. Hệ thống hiển thị chi tiết đơn và số tiền sẽ được hoàn theo thời điểm hiện tại.
3. Khách bấm "Hủy vé và hoàn tiền". Hệ thống hỏi lại ("Hủy vé này?"), nêu số tiền hoàn, phần trăm, phí hủy (nếu có)
   và việc vé không thể khôi phục.
4. Khách xác nhận.
5. Hệ thống kiểm tra lại chính sách theo giờ máy chủ và tính số tiền hoàn.
6. Hệ thống ghi bản ghi hoàn tiền (loại `CUSTOMER_CANCEL`), xóa các vé của đơn để ghế được mở bán lại,
   trả lượt voucher và tồn kho bắp nước, chuyển đơn sang `REFUNDED`, ghi một khoản thanh toán âm (mã `RF-…`).
7. Hệ thống trả lại điểm đã dùng, thu hồi điểm đã tích (không để số dư âm) và xếp lại hạng.
8. Hệ thống gửi thông báo trong ứng dụng cho khách (và email nếu có SMTP). Màn hình hiện "Đã hủy vé. Hoàn … ₫".

**Luồng thay thế / ngoại lệ**

| Bước | Điều kiện | Xử lý của hệ thống |
| --- | --- | --- |
| 5a | Đơn chưa thanh toán | Báo "Chỉ hủy được đơn đã thanh toán" |
| 5b | Đơn mua tại quầy | Báo "Vé mua tại quầy được hỗ trợ hủy tại quầy vé của rạp" |
| 5c | Suất chiếu đã bị hủy | Báo "Suất chiếu đã hủy, đơn được hoàn tiền tự động" |
| 5d | Đã soát vé | Báo "Vé đã được soát nên không thể hủy" |
| 5e | Đã nhận bắp nước | Báo "Bắp nước đã được nhận nên không thể hủy online" |
| 5f | Còn dưới 2 giờ trước giờ chiếu | Báo "Đã quá hạn hủy: chỉ hủy được trước giờ chiếu 2 tiếng" |
| — | **Quản lý hoàn tiền**: Quản lý tra cứu mã đơn của rạp mình, nhập lý do (5–500 ký tự) | Hoàn 100% cho đơn đã thanh toán bất kể kênh bán, đã soát vé hay đã nhận combo. Ghi bản ghi loại `MANAGER` và nhật ký `REFUND_ORDER`. Đơn đã hoàn thì báo "Đơn đã được hoàn tiền" |
| — | **Hủy suất chiếu**: Admin hoặc Quản lý chuyển suất sang "đã hủy" | Mọi đơn đã thanh toán của suất được hoàn 100% (loại `SHOWTIME_CANCELLED`, lý do "Rạp hủy suất chiếu"), các phiên và lượt giữ ghế đang dở bị kết thúc, khách nhận thông báo |

### 2.5.4. UC04 – Quản lý suất chiếu

| Mục | Nội dung |
| --- | --- |
| Tác nhân chính | Admin |
| Tác nhân khác | Quản lý rạp (tạo, sửa, dời suất của rạp mình, mở bán, hủy; không cần Admin duyệt) |
| Mô tả | Tạo, sửa, đổi trạng thái suất chiếu và thiết lập giá vé theo loại ghế |
| Tiền điều kiện | Đăng nhập vai trò Admin (hoặc Quản lý với rạp được gán). Có phim ở trạng thái sắp chiếu/đang chiếu, rạp và phòng đang hoạt động, phòng đã có sơ đồ ghế |
| Hậu điều kiện | Suất chiếu được lưu với giờ kết thúc = giờ bắt đầu + thời lượng phim, mỗi loại ghế trong phòng có đúng một mức giá, không trùng lịch phòng |

**Trạng thái suất chiếu**: `SCHEDULED` (đã lên lịch) → `OPEN_FOR_SALE` (đang mở bán) → `COMPLETED` (đã chiếu) hoặc `CANCELLED` (đã hủy).
Không thể quay lại `SCHEDULED`, không thể rời `CANCELLED`/`COMPLETED`.

**Luồng sự kiện chính (Admin tạo suất)**

1. Admin mở trang Suất chiếu (`/showtime-management.html`) và mở biểu mẫu tạo suất chiếu.
2. Admin chọn phim, rạp, phòng, giờ bắt đầu và định dạng (2D/3D).
3. Hệ thống tính giá gợi ý cho từng loại ghế của phòng theo bảng giá: suất trước 12 giờ 65.000 đ; thứ 2–5 80.000 đ;
   thứ 6–CN và ngày lễ 95.000 đ; suất từ 22 giờ giảm 10.000 đ; 3D cộng 30.000 đ; ghế VIP/đôi cộng phụ thu, ghế đôi tính theo 2 chỗ.
4. Admin giữ hoặc chỉnh giá rồi bấm lưu.
5. Hệ thống kiểm tra: phim sắp/đang chiếu; rạp, phòng đang hoạt động và phòng thuộc rạp; giờ bắt đầu ở tương lai (giờ Việt Nam);
   không chồng giờ với suất khác cùng phòng và cách nhau ít nhất 15 phút dọn phòng; giá đủ cho mọi loại ghế, mỗi loại một mức.
6. Hệ thống lưu suất chiếu, tính giờ kết thúc, rồi chuyển ngay sang "đang mở bán". Suất xuất hiện trên lịch chiếu của khách.

**Luồng thay thế / ngoại lệ**

| Bước | Điều kiện | Xử lý của hệ thống |
| --- | --- | --- |
| 5a | Trùng lịch hoặc không đủ 15 phút dọn phòng | Báo "Trùng lịch phòng chiếu hoặc không đủ 15 phút dọn phòng giữa hai suất. Hãy chọn giờ hoặc phòng khác." |
| 5b | Giờ bắt đầu ở quá khứ | Báo "Giờ bắt đầu phải ở tương lai (giờ Việt Nam)" |
| 5c | Thiếu giá một loại ghế hoặc một loại có hai giá | Báo "Cần giá cho đúng tất cả loại ghế trong phòng, không tính lối đi" / "Mỗi loại ghế chỉ được có một mức giá" |
| 5d | Phim ẩn/ngừng chiếu, rạp hoặc phòng không hoạt động | Báo "Cần phim sắp/đang chiếu và rạp, phòng đang hoạt động" |
| A1 | **Sửa suất**: suất "đã lên lịch" hoặc "đang mở bán" chưa có vé và không có ghế đang giữ | Cho sửa phim, phòng, giờ, giá, định dạng; kiểm tra lại như bước 5. Suất đang mở bán vẫn mở bán sau khi sửa |
| A1a | Suất đã có vé hoặc ghế đang giữ | Báo "Suất đã có vé hoặc ghế đang giữ; cần xử lý đặt vé trước khi sửa/hủy" |
| A2 | **Mở bán** suất "đã lên lịch" | Chỉ khi suất chưa bắt đầu, giá hợp lệ và phòng có ghế hoạt động |
| A3 | **Hủy suất** trước giờ kết thúc | Hoàn tiền tự động mọi đơn đã thanh toán (UC03), kết thúc các phiên đặt dở, gửi thông báo cho khách. Sau giờ kết thúc thì báo "Suất chiếu đã kết thúc nên không thể hủy" |
| A4 | **Đánh dấu hoàn thành** | Chỉ sau giờ kết thúc, nếu không báo "Chỉ đánh dấu hoàn thành sau giờ kết thúc" |
| B1 | **Quản lý tạo suất** cho rạp mình (nút "Tạo suất chiếu" hoặc bấm khoảng trống trên lịch theo ngày để điền sẵn phòng, giờ) | Quản lý nhập giá ghế thường (có nút "Tính theo bảng giá" để điền gợi ý). Suất được lưu ở trạng thái "đã lên lịch"; giá từng loại ghế được tính tự động = giá ghế thường × số ô + phụ thu. Quản lý bấm "Mở bán" khi sẵn sàng |
| B2 | **Quản lý sửa / dời suất** chưa bắt đầu của rạp mình: kéo khối suất trên lịch theo ngày (trái/phải để dời giờ, lên/xuống để đổi phòng) hoặc bấm "Sửa / dời giờ" | Lưu ngay, không cần Admin duyệt; kiểm tra lại như bước 5. Suất chưa có vé sửa như A1: nếu chỉ dời trong cùng phòng và không nhập giá mới thì giữ bảng giá cũ, đổi phòng hoặc nhập giá mới thì tính lại giá như B1. Ghi nhật ký thao tác "Sửa / dời suất chiếu" |
| B2a | Suất đã có vé hoặc ghế đang giữ | Chỉ dời giờ trong cùng phòng, giữ nguyên phim, định dạng và giá; bắt buộc nhập lý do. Khách đã đặt nhận thông báo đổi giờ. Đổi phim, phòng, định dạng hoặc giá thì báo "Suất đã có vé hoặc ghế đang giữ nên chỉ dời được giờ trong cùng phòng; không đổi phim, phòng, định dạng hay giá" |

### 2.5.5. UC05 – Soát vé

| Mục | Nội dung |
| --- | --- |
| Tác nhân chính | Nhân viên |
| Mô tả | Kiểm tra vé của khách tại cửa phòng chiếu và ghi nhận khách đã vào |
| Tiền điều kiện | Nhân viên đăng nhập, tài khoản và rạp được gán đang hoạt động. Khách có mã QR của đơn hoặc mã vé |
| Hậu điều kiện (thành công) | Mọi vé chưa dùng của đơn (hoặc vé được quét) chuyển `CHECKED_IN`, lưu thời điểm soát và nhân viên soát, ghi nhật ký `CHECK_IN` cho từng vé |
| Hậu điều kiện (thất bại) | Trạng thái vé không đổi |

**Luồng sự kiện chính**

1. Nhân viên mở tab "Kiểm vé" trên trang `/staff`. Ngày kiểm mặc định là hôm nay.
2. Nhân viên quét mã QR của khách bằng camera, hoặc nhập mã đơn / mã vé (không phân biệt hoa thường).
3. Hệ thống tìm vé theo mã (mã đơn thì lấy tất cả vé của đơn) và kiểm tra lần lượt các điều kiện ở bảng dưới.
4. Hệ thống hiển thị kết quả xem trước "Vé hợp lệ. Kiểm tra các ghế rồi xác nhận." kèm phim, suất chiếu, phòng, danh sách ghế.
   Chưa thay đổi dữ liệu.
5. Nhân viên bấm xác nhận cho khách vào.
6. Hệ thống chuyển các vé chưa dùng sang `CHECKED_IN`, lưu thời điểm và nhân viên soát, ghi nhật ký,
   rồi hiện "Đã xác nhận cho khách vào rạp".

**Luồng thay thế / ngoại lệ** (theo thứ tự hệ thống kiểm tra; bỏ qua mã `WRONG_SHOWTIME` vì giao diện không gửi mã suất chiếu)

| Mã kết quả | Điều kiện | Thông báo |
| --- | --- | --- |
| `NOT_FOUND` | Không có vé/đơn với mã này (kể cả vé đã hoàn, vì vé hoàn bị xóa) | "Mã vé không tồn tại" |
| `WRONG_CINEMA` | Vé thuộc rạp khác | "Vé thuộc rạp khác" |
| `WRONG_DATE` | Suất chiếu không thuộc ngày đang kiểm | "Vé không thuộc ngày đang kiểm" |
| `DEMO_ONLY` / `LIVE_ONLY` | Vé mô phỏng khi đang kiểm vé thật, hoặc ngược lại | Báo loại vé không khớp chế độ kiểm |
| `CANCELLED` | Suất chiếu đã bị hủy | "Suất chiếu đã bị hủy" |
| `REFUNDED` | Đơn đã hoàn tiền (ít gặp, vì vé đã hoàn bị xóa nên thường ra `NOT_FOUND`) | "Đơn đã được hoàn tiền" |
| `UNPAID` | Đơn chưa thanh toán | "Đơn chưa thanh toán" |
| `USED` | Vé đã được soát trước đó | "Vé đã được kiểm" |
| `EXPIRED` | Suất đã kết thúc | "Suất chiếu đã kết thúc" |
| `TOO_EARLY` | Còn hơn 45 phút mới đến giờ chiếu (vé thật) | "Mở kiểm vé trước giờ chiếu 45 phút" |
| `VALID` | Đạt mọi điều kiện | Cho phép xác nhận (bước 5) |

Ghi chú về **chế độ kiểm vé mô phỏng**: vé được thanh toán bằng QR mô phỏng là "vé mô phỏng" (ảnh vé có dòng
"VÉ MÔ PHỎNG · KHÔNG CÓ GIÁ TRỊ VÀO RẠP"). Để demo trọn luồng, trang nhân viên có ô chọn "Chế độ kiểm vé mô phỏng".
Ô này chỉ hiện khi cấu hình `bbcinema.staff.demo-checkin.enabled=true` (mặc định) và nhân viên phải tick để bật. Ở chế độ này vé mô phỏng được kiểm không cần chờ mốc 45 phút.
