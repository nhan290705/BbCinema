# 1. Mô tả bài toán

## 1.1. Bối cảnh

Ngày càng nhiều khán giả mua vé xem phim trực tuyến. Họ muốn tự xem lịch chiếu, chọn đúng ghế trên sơ đồ phòng, mua kèm bắp nước,
dùng mã giảm giá hoặc điểm thành viên và nhận vé điện tử có mã QR, thay vì xếp hàng ở quầy.

Phía rạp cũng có nhiều việc cần phối hợp: xếp lịch chiếu sao cho không trùng phòng, định giá vé theo loại ghế và khung giờ,
bán vé tại quầy, soát vé ở cửa phòng chiếu, phân ca cho nhân viên, chốt tiền cuối ca, xử lý hoàn vé và theo dõi doanh thu.
Nếu làm thủ công hoặc dùng các công cụ rời rạc thì dễ bán trùng ghế, sai tiền, khó đối soát và khó biết rạp nào, phim nào đang bán tốt.

**BB Cinema** là một chuỗi rạp giả định dùng cho đồ án. Dữ liệu mẫu gồm 6 cụm rạp ở Hà Nội, TP. Hồ Chí Minh, Đà Nẵng và Cần Thơ
(BB Cinema Hoàn Kiếm, Cầu Giấy, Bến Thành, Thủ Đức, Hải Châu, Ninh Kiều). Hệ thống được xây dựng để phục vụ cả khách hàng lẫn
nhân sự vận hành của chuỗi rạp này.

## 1.2. Mục tiêu

1. Khách hàng đặt vé trực tuyến trọn vẹn trên một trang web: xem phim, chọn rạp/ngày/suất, chọn ghế, mua thêm bắp nước,
   áp dụng ưu đãi và điểm, thanh toán, nhận vé QR, xem lại vé và hủy vé theo chính sách.
2. Không bao giờ bán trùng một ghế, kể cả khi nhiều người bấm giữ cùng một ghế cùng lúc.
3. Nhân viên có công cụ tại quầy: bán vé và bắp nước, soát vé bằng mã QR, giao combo, báo sự cố, nhận và bàn giao ca.
4. Quản lý điều hành rạp mình phụ trách: nhân viên, ca làm, chốt tiền, hoàn tiền, kho bắp nước, phòng và ghế, sự cố, bảo trì, báo cáo.
   Quản lý tự tạo, sửa, dời, mở bán và hủy suất chiếu tại rạp mình mà không cần Admin duyệt; chỉ khi cần thêm phim hoặc phòng chiếu mới thì gửi đề xuất để Admin duyệt.
5. Admin quản lý dữ liệu dùng chung của cả chuỗi: phim, thể loại, rạp, phòng, sơ đồ ghế, suất chiếu, giá vé, combo, voucher,
   banner, tạo tài khoản nhân sự, duyệt đề xuất phim, phòng chiếu của Quản lý, đồng thời xem báo cáo doanh thu và tỷ lệ lấp đầy.
6. Mã nguồn rõ ràng, có kiểm thử tự động, có tài liệu API (Swagger) và dễ cài đặt để demo.

## 1.3. Phạm vi

**Trong phạm vi**

| Nhóm chức năng | Nội dung chính |
| --- | --- |
| Tài khoản | Đăng ký, đăng nhập theo phiên, quên mật khẩu bằng OTP (có chế độ demo khi chưa cấu hình SMTP), hồ sơ cá nhân, đổi mật khẩu, thông báo |
| Danh mục công khai | Phim đang chiếu/sắp chiếu (trailer, độ tuổi), rạp, lịch chiếu của từng phim theo rạp và ngày, trang ưu đãi (thẻ giới thiệu cố định), banner trang chủ, ô "Mua vé nhanh" |
| Đặt vé trực tuyến | Phiên đặt vé, sơ đồ ghế (thường/VIP/đôi, lối đi, ghế đã bán/đang giữ), giữ ghế có đếm ngược, bắp nước (thực đơn có ảnh từng món), voucher, điểm thành viên, thanh toán QR mô phỏng, vé điện tử (ảnh PNG có mã QR, gửi email), hủy vé theo thời gian |
| Thành viên | Hạng thành viên, tích điểm khi thanh toán, dùng điểm để giảm giá, lịch sử điểm |
| Tại quầy (Nhân viên) | Bán vé và bắp nước (tiền mặt hoặc QR), soát vé bằng QR/mã vé, giao combo, in/gửi lại vé, báo sự cố, nhận và bàn giao ca |
| Điều hành rạp (Quản lý) | Nhân viên, lịch chiếu của rạp (lịch theo ngày từng phòng: tạo suất, kéo để dời giờ/đổi phòng, sửa suất, mở bán, hủy), phân ca theo ngày (kéo để dời ca hoặc giao cho nhân viên khác), chốt tiền quầy, hoàn tiền đơn, kho sản phẩm, phòng và sơ đồ ghế, sự cố, bảo trì, báo cáo và xuất CSV, nhật ký thao tác, đề xuất phim/phòng chiếu mới |
| Quản trị (Admin) | Phim và thể loại (tải poster), rạp/phòng/sơ đồ ghế, loại ghế và phụ thu, suất chiếu (chặn trùng phòng, 15 phút dọn phòng), giá vé theo loại ghế và bảng giá gợi ý, combo (kèm ảnh)/voucher, banner, tạo tài khoản nhân sự, duyệt đề xuất phim/phòng, báo cáo doanh thu |

**Ngoài phạm vi**

- Không kết nối cổng thanh toán thật (ngân hàng, ví điện tử). Thanh toán trực tuyến là **QR mô phỏng**: quét mã sẽ mở trang
  xác nhận và không trừ tiền.
- Không có ứng dụng di động riêng. Giao diện web được thiết kế responsive để dùng trên điện thoại.
- Không xuất hóa đơn điện tử và không kết nối hệ thống kế toán.
- Gửi email (OTP, vé) chỉ hoạt động khi cấu hình SMTP. Nếu không có SMTP, OTP chạy ở chế độ demo.

## 1.4. Đối tượng sử dụng

| Đối tượng | Mô tả | Giao diện |
| --- | --- | --- |
| Khách vãng lai | Chưa đăng nhập. Xem phim, lịch chiếu, rạp, ưu đãi. Khi bấm đặt vé thì được mời đăng nhập | `/home` (React) |
| Khách hàng (CUSTOMER) | Đã có tài khoản. Đặt vé, thanh toán, xem/hủy vé, tích và dùng điểm | `/home` (React) |
| Nhân viên (STAFF) | Làm việc tại một rạp được gán. Bán vé tại quầy, soát vé, giao combo, ca làm | `/staff` (React) |
| Quản lý (MANAGER) | Điều hành một rạp được gán. Gửi đề xuất phim, phòng chiếu mới lên Admin | `/manager/operations` (React), trang sơ đồ ghế `/manager-seat-layout.html` |
| Quản trị viên (ADMIN) | Quản lý toàn chuỗi | Các trang HTML tĩnh (`/admin.html`…) và trang React `/admin/banners` |

## 1.5. So sánh ngắn với website các rạp thực tế (CGV, Beta)

Bảng dưới đây so sánh ở mức tính năng phổ biến mà khách hàng nhìn thấy trên website các chuỗi rạp lớn tại Việt Nam.
Mục đích là xác định BB Cinema đã đạt được gì và còn khác ở đâu, không phải đánh giá chi tiết từng hệ thống.
BB Cinema dùng thương hiệu và dữ liệu riêng, không dùng logo hay tên của các chuỗi rạp này trong sản phẩm.

| Tiêu chí | Website các rạp thực tế | BB Cinema |
| --- | --- | --- |
| Xem phim, trailer, phân loại độ tuổi | Có | Có (P, K, T13, T16, T18) |
| Đặt vé: chọn rạp → ngày → suất → ghế | Có | Có, kèm ô "Mua vé nhanh" ngay trên trang chủ |
| Sơ đồ ghế thường/VIP/đôi, đếm ngược giữ ghế | Có | Có. Giữ ghế 5 phút, ghế đôi tính theo cặp |
| Mua kèm bắp nước, mã giảm giá | Có | Có (combo theo rạp, voucher phần trăm hoặc số tiền) |
| Chương trình thành viên, tích điểm | Có | Có (hạng thành viên, tích điểm, dùng điểm trừ tiền) |
| Thanh toán | Thẻ, ví điện tử, cổng thanh toán thật | QR mô phỏng (không trừ tiền), tiền mặt tại quầy |
| Vé điện tử có QR | Có | Có (ảnh PNG, gửi email khi có SMTP) |
| Hoàn/hủy vé trực tuyến | Tùy chính sách từng rạp | Có, theo mốc thời gian trước giờ chiếu (xem tài liệu phân tích) |
| Giá vé theo ngày, khung giờ, định dạng | Có | Có bảng giá gợi ý (ngày thường/cuối tuần/lễ, suất sáng/khuya, 2D/3D). Giá cuối lưu theo từng suất |
| Ứng dụng di động riêng | Có | Không, chỉ có web responsive |
| Phân hệ quản trị nội bộ (quầy, điều hành, quản trị) | Có nhưng không công khai | Có, là trọng tâm của đồ án: 3 vai trò nội bộ (Nhân viên, Quản lý, Admin); cùng Khách hàng là 4 vai trò, mỗi vai trò có giao diện riêng |

**Điểm khác biệt chính** nằm ở phần thanh toán và quy mô. BB Cinema mô phỏng thanh toán thay vì kết nối cổng thật, và chỉ chạy
trên web. Bù lại, đồ án xây dựng đầy đủ cả phía vận hành nội bộ, gồm quầy, điều hành rạp và quản trị chuỗi, kèm các cơ chế bảo đảm
dữ liệu đúng như chống bán trùng ghế, chặn trùng lịch phòng và đối soát tiền theo ca.
