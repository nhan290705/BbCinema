# 4. Kiểm thử

## 4.1. Chiến lược và môi trường

Hệ thống được kiểm thử tự động ở ba mức. Mọi test case dưới đây đều ứng với một test có thật trong mã nguồn.

| Mức | Công cụ | Phạm vi | Vị trí |
| --- | --- | --- | --- |
| Đơn vị (unit) | JUnit 5, Mockito | Quy tắc nghiệp vụ thuần: giá vé, chính sách hoàn tiền, điểm thành viên, chọn và giữ ghế, báo cáo, OTP | `service/*`, `LoyaltyServiceTest`, `BookingFlowTest`, `config/BrowserLauncherTest`, `validation/PosterUrlValidatorTest` |
| Tích hợp web (MockMvc) | Spring Boot Test, Spring Security Test | API + bảo mật (phiên, CSRF, vai trò) + kiểm tra dữ liệu vào, với repository giả lập | `AuthFlowTest`, `AuthPageTest`, `*ManagementTest`, `SeatLayoutTest`, `AdminOverviewTest`, `Manager*ApiTest`, `AdminOffersImageTest` |
| Tích hợp CSDL | Spring Boot Test + PostgreSQL thật | Khóa dòng, ràng buộc UNIQUE, tranh chấp đồng thời, giao dịch, tác vụ nhả ghế quá hạn (gọi trực tiếp `BookingExpiryJob.releaseExpired()`) | `*DatabaseTest.java` (chỉ chạy khi `BBCINEMA_DATABASE_TEST=true`) |
| Giao diện | `node --test` | Logic phía React: chọn ghế, tính tiền, đồng hồ, gọi API | `frontend/tests/*.test.mjs` |

Test CSDL chạy trong transaction và được rollback sau khi chạy. Riêng `BookingDatabaseTest` tạo một schema tạm ngẫu nhiên,
dùng `ddl-auto=create` trong đó và xóa schema khi xong, nên không ảnh hưởng dữ liệu thật.

Môi trường chạy: macOS, JDK 17 (OpenJDK 17.0.21), Maven Wrapper 3.9.9, PostgreSQL 17.12, Node.js 26.14.

Lệnh chạy:

```bash
cd BbCinema && ./mvnw test                                # không cần CSDL
cd BbCinema && BBCINEMA_DATABASE_TEST=true ./mvnw test    # gồm cả test CSDL
cd frontend && npm test
```

## 4.2. Kết quả chạy (06/12/2026)

| Lệnh | Số test | Đạt | Lỗi | Bỏ qua | Thời gian |
| --- | --- | --- | --- | --- | --- |
| `./mvnw test` | 182 | 136 | 0 | 46 (test CSDL, khi không bật cờ) | ≈ 5 giây |
| `BBCINEMA_DATABASE_TEST=true ./mvnw test` | 182 | **182** | 0 | 0 | ≈ 48 giây |
| `npm test` (frontend) | 12 | **12** | 0 | 0 | < 1 giây |

Trích phần tổng kết của Maven (lần chạy có CSDL):

```
[INFO] Tests run: 182, Failures: 0, Errors: 0, Skipped: 0
[INFO] BUILD SUCCESS
```

Chi tiết theo lớp test (lần chạy có CSDL):

| Lớp test | Số test | Nội dung |
| --- | --- | --- |
| `AuthFlowTest` | 7 | Đăng ký, đăng nhập, đăng xuất, tạo tài khoản nhân sự |
| `AuthPageTest` | 6 | Định tuyến trang, quyền theo vai trò, chuyển về `/login` |
| `PasswordResetDemoModeTest` | 4 | Quên mật khẩu: chế độ demo và SMTP |
| `BookingFlowTest` | 14 | Sơ đồ ghế, giữ ghế, quy tắc chọn ghế, đồng hồ, đơn chờ |
| `BookingDatabaseTest` | 25 | Luồng đặt vé – thanh toán – soát vé – hoàn tiền trên CSDL thật, tranh chấp ghế; thêm banner, Swagger, OTP, điều hành của Quản lý (sửa/dời suất, giao ca, sơ đồ ghế), đề xuất phim/phòng, Admin tạo phim/suất |
| `LoyaltyServiceTest` | 9 | Tích điểm, lên hạng, dùng điểm, hoàn điểm |
| `RefundPolicyTest` | 3 | Chính sách hoàn vé theo thời gian |
| `TicketPricingTest` | 5 | Bảng giá vé gợi ý |
| `ShowtimeManagementTest` | 15 | Tạo/sửa/đổi trạng thái suất chiếu |
| `ShowtimeDatabaseTest` | 4 | Trùng lịch qua nửa đêm, giá theo suất, sửa suất đang mở bán |
| `CinemaManagementTest` | 15 | Tỉnh, rạp, phòng, sinh sơ đồ ghế |
| `CinemaDatabaseTest` | 2 | Rạp/phòng/ghế trên CSDL thật |
| `SeatLayoutTest` | 10 | Trình thiết kế sơ đồ ghế |
| `SeatLayoutDatabaseTest` | 3 | Khóa sửa cấu trúc khi đã có vé/suất |
| `MovieManagementTest` | 18 | Phim, thể loại, tải poster |
| `MovieDatabaseTest` | 4 | Phim trên CSDL thật |
| `AdminOverviewTest` | 3 | Tổng quan Admin |
| `AdminReportServiceTest` | 3 | Báo cáo doanh thu (đơn vị) |
| `AdminReportDatabaseTest` | 1 | Báo cáo khớp đơn đã thanh toán |
| `CatalogDataServiceTest` | 5 | Dữ liệu mẫu, ảnh của từng món trong thực đơn |
| `CatalogDataDatabaseTest` | 2 | Nạp dữ liệu mẫu không nhân đôi |
| `DemoDataDatabaseTest` | 3 | Tài khoản demo đủ vai trò; nạp dữ liệu mẫu không nhân đôi và giữ chỉnh sửa |
| `SampleActivityDatabaseTest` | 2 | Dữ liệu hoạt động mẫu: tiền đơn, vé, điểm, hạng, ca và tiền mặt khớp nhau; mọi suất sắp chiếu có người trực; không đổi dữ liệu cũ; chạy lại không nhân đôi; lần chạy sau kết ca và soát vé đúng |
| `BrowserLauncherTest` | 6 | Tự mở trình duyệt khi khởi động |
| `PosterUrlValidatorTest` | 2 | Kiểm tra đường dẫn poster an toàn |
| `ManagerShowtimeEditApiTest` | 5 | API Quản lý sửa/dời suất, giao ca; quyền, CSRF, dữ liệu sai; không còn đề xuất suất chiếu |
| `ManagerSeatLayoutApiTest` | 2 | API sơ đồ ghế của Quản lý: mở, lưu, nhân bản; quyền, CSRF |
| `AdminOffersImageTest` | 4 | Ảnh sản phẩm tải từ máy (JPG/PNG), giữ địa chỉ ảnh khi không chọn tệp |
| **Tổng** | **182** | |

## 4.3. Bảng test case các luồng chính

Cột "Kết quả thực tế" ghi kết quả của lần chạy ngày 06/12/2026. Cột cuối là test tự động tương ứng, dạng `Lớp#phương_thức`.

### Tài khoản và phân quyền

| Mã | Mô tả | Dữ liệu vào | Kết quả mong đợi | Kết quả thực tế | Test tự động |
| --- | --- | --- | --- | --- | --- |
| TC-TK-01 | Đăng ký hợp lệ, dữ liệu được chuẩn hóa | Họ tên, email có chữ hoa và khoảng trắng, SĐT `0xxxxxxxxx`, mật khẩu ≥ 8 ký tự và nhập lại khớp; sau đó đăng ký lại cùng SĐT | 201; email lưu chữ thường, họ tên/SĐT bỏ khoảng trắng, tài khoản ACTIVE, 0 điểm; đăng ký lại cùng SĐT → 409 | Đạt | `AuthFlowTest#normalizedRegistrationAndDuplicatePhone` |
| TC-TK-02 | Đăng ký sai dữ liệu hoặc trùng | Body rỗng; mật khẩu nhập lại không khớp; email đã tồn tại | 400; 400; 409 (test kiểm mã HTTP, nội dung thông báo nằm trong `AuthService`) | Đạt | `AuthFlowTest#registrationValidationAndDuplicate` |
| TC-TK-03 | Đăng nhập theo vai trò và đăng xuất | Email + mật khẩu đúng của từng vai trò | 200, trả trang đích theo vai trò; dashboard của vai trò mình → 200, của vai trò khác → 403; đăng xuất 204; gọi `/api/users/me` không có phiên → 401 | Đạt | `AuthFlowTest#loginSessionRolesAndLogout` |
| TC-TK-04 | Sai mật khẩu, tài khoản bị khóa, thiếu CSRF | Mật khẩu sai; tài khoản không ACTIVE; `POST /api/auth/register` không có token | 401 (thông báo "Email hoặc mật khẩu không đúng, hoặc tài khoản bị khóa" do `ApiExceptionHandler` trả); 403 khi thiếu CSRF | Đạt | `AuthFlowTest#badPasswordDisabledAndCsrf` |
| TC-TK-05 | Quên mật khẩu ở chế độ demo (chưa có SMTP) | Email đã đăng ký (test mức service) | Service trả mã demo 6 số, hiệu lực 10 phút, CSDL chỉ lưu mã băm; mã chỉ xác minh được một lần (API tương ứng trả 200) | Đạt | `PasswordResetDemoModeTest#withoutSmtpTheOtpIsReturnedForTheScreenAndStillVerifiesOnce` |
| TC-TK-06 | Quên mật khẩu khi có SMTP | Email đã đăng ký (test mức service) | Không trả mã về, OTP được gửi qua email (API tương ứng trả 204) | Đạt | `PasswordResetDemoModeTest#withSmtpTheCodeIsEmailedAndNeverReturned` |
| TC-TK-07 | OTP hết hạn hoặc nhập sai quá số lần | OTP sau 10 phút; nhập sai 5 lần | 400, không cho đặt lại mật khẩu | Đạt | `BookingDatabaseTest#expiredAndExhaustedOtpCannotAuthorizePasswordReset` |
| TC-TK-08 | Trang theo vai trò | Mở `/admin/banners`, `/staff` với vai trò khác nhau | Chưa đăng nhập: 401 (API) hoặc chuyển về `/login` (trình duyệt); sai vai trò: 403; đúng vai trò: 200 | Đạt | `AuthPageTest#roleWorkspacesRequireTheirOwnRole`, `AuthPageTest#browserOpeningAProtectedPageIsSentToLoginWhileApisKeepJson401` |
| TC-TK-09 | Khách vãng lai xem trang khách hàng | GET `/home` khi chưa đăng nhập | 200, trả giao diện khách hàng | Đạt | `AuthPageTest#customerHomeIsOpenToGuestsAndCustomers` |
| TC-TK-10 | Admin tạo tài khoản nhân sự | Vai trò STAFF/MANAGER/ADMIN + thông tin tài khoản | Tài khoản tạo được và đăng nhập được; vai trò CUSTOMER bị từ chối; không phải Admin → 403 | Đạt | `AuthFlowTest#adminCanCreateAdminManagerAndStaffAccountsThatCanLogIn`, `AuthFlowTest#employeeCreationRejectsNonAdminsMissingCsrfDisallowedRolesAndDuplicates` |

### Đặt vé và chọn ghế

| Mã | Mô tả | Dữ liệu vào | Kết quả mong đợi | Kết quả thực tế | Test tự động |
| --- | --- | --- | --- | --- | --- |
| TC-DV-01 | Sơ đồ ghế theo suất | Suất có ghế đã bán, lối đi, ghế hỏng, ghế khóa, ghế đôi | Trạng thái đúng từng ghế; ghế đôi rộng 2 ô, giá 150.000đ; giờ máy chủ +07:00; xem sơ đồ không bắt đầu đếm ngược | Đạt | `BookingFlowTest#mapExposesCoordinatesAislesCouplesAndAvailabilityPerShowtime` |
| TC-DV-02 | Chọn ghế không liền nhau | Ghế cách nhau, qua lối đi, hoặc 2 hàng mỗi hàng 1 ghế | 400, không ghế nào bị giữ | Đạt | `BookingFlowTest#selectionMustBePhysicallyAdjacentInOneRow` |
| TC-DV-03 | Chọn nhiều hàng | Mỗi hàng ≥ 2 ghế liền nhau | Giữ được tất cả ghế | Đạt | `BookingDatabaseTest#customerCanHoldConsecutiveSeatsInMultipleRows` |
| TC-DV-04 | Ghế đôi | Một ghế đôi nằm giữa hai ghế thường, gửi ngược thứ tự | Giữ được (ghế đôi tính theo độ rộng 2 ô), 4 người, tiền vé 330.000đ | Đạt | `BookingFlowTest#adjacentCoupleSeatsUseTheirPhysicalWidthAndRequestOrderDoesNotMatter` |
| TC-DV-05 | Ghế không hợp lệ | Trùng ID, ghế phòng khác, lối đi, ghế hỏng/khóa, ghế đã bán, ghế người khác đang giữ | Trùng ID hoặc ghế phòng khác → 400; các trường hợp còn lại → 409 ("Ghế … không còn trống. Vui lòng chọn lại") | Đạt | `BookingFlowTest#duplicatesForeignRoomAislesBrokenBlockedBookedAndOtherHoldsAreRejected` |
| TC-DV-06 | Hết 5 phút giữ ghế | Khách 1 giữ ghế, đồng hồ tiến 5 phút, khách 2 chọn đúng ghế đó | Ghế trống lại đúng lúc 5 phút, khách 2 giữ được; khách 1 thanh toán → 410 | Đạt | `BookingFlowTest#expiredHoldIsImmediatelyAvailableAndAnotherCustomerCanTakeItAtExactlyFiveMinutes` |
| TC-DV-07 | Tải lại trang không làm mới đồng hồ | Tải lại phiên, chọn lại ghế | Hai bộ đếm (phiên 10 phút, giữ ghế 5 phút) không bị đặt lại; người khác thấy ghế đang giữ | Đạt | `BookingFlowTest#reloadAndReselectDoNotResetEitherCountdownAndOtherUsersSeeHeldSeats` |
| TC-DV-08 | Đồng hồ không vượt giờ chiếu | Mở phiên sát giờ chiếu | Hạn phiên/giữ ghế ≤ giờ bắt đầu suất | Đạt | `BookingFlowTest#showtimeStartCapsCountdown` |
| TC-DV-09 | Suất/phòng/phim không bán | Suất chưa mở bán, phòng bảo trì, phim bị ẩn, ghế chưa có giá | Từ chối, không cho chọn | Đạt | `BookingFlowTest#inactiveResourcesUnpricedSeatsAndNonSellingShowsCannotBeSelected` |
| TC-DV-10 | **Hai khách giành cùng một ghế** | 2 luồng gọi đồng thời thao tác giữ ghế A1 của cùng suất | Đúng 1 thành công và 1 bị từ chối (409); chỉ có 1 lượt giữ HOLDING | Đạt | `BookingDatabaseTest#twoCustomersRacingForTheSameSeatProduceExactlyOneLiveHold` |
| TC-DV-11 | **Tám khách giành một ghế rồi thanh toán** | 8 khách cùng lúc giữ một ghế, người thắng thanh toán | Đúng 1 người giữ được, ghế chỉ bán một lần, 7 người còn lại nhận 409 | Đạt | `BookingDatabaseTest#eightCustomersRacingForOneSeatLeaveExactlyOneHoldAndTheSeatSellsOnce` |
| TC-DV-12 | CSDL tự chặn trùng | Chèn trực tiếp lượt giữ HOLDING thứ hai / vé thứ hai cho cùng ghế | CSDL báo vi phạm chỉ mục `ux_seat_holds_active_seat` / `UNIQUE(showtime_id, seat_id)` | Đạt | `BookingDatabaseTest#databaseItselfRejectsASecondLiveHoldOrTicketForTheSameSeat` |
| TC-DV-13 | Job nhả ghế hết hạn | Giữ ghế rồi để quá hạn, không có request nào | `BookingExpiryJob` nhả ghế, đơn chờ → EXPIRED; suất khác không bị ảnh hưởng | Đạt | `BookingDatabaseTest#jobReleasesExpiredSeatsAndOrdersWithoutAnyBrowserRequestAndASecondShowtimeIsIndependent` |
| TC-DV-14 | Quyền sở hữu phiên | Khách B thao tác phiên của khách A; hủy phiên | B bị từ chối; hủy phiên nhả ghế ngay | Đạt | `BookingFlowTest#ownershipCancellationAndExplicitReleaseAreEnforced` |
| TC-DV-15 | Logic chọn ghế phía giao diện | Các nhóm ghế dựng sẵn trong test | Đúng quy tắc liền nhau, ≥ 2 ghế/hàng khi chọn nhiều hàng | Đạt | `frontend`: "Ghế liền nhau trong từng hàng…" |
| TC-DV-16 | Danh sách phim còn suất bán theo rạp | Hai rạp, mỗi rạp một phim có suất mở bán; sau đó xét thời điểm suất đầu đã bắt đầu và suất sau bị đổi về SCHEDULED | Mỗi rạp chỉ trả đúng phim của rạp đó; khi không còn suất OPEN_FOR_SALE chưa bắt đầu thì danh sách rỗng | Đạt | `BookingDatabaseTest#onlyFutureOpenShowtimesInSelectedCinemaEnableTicketActions` |

### Thanh toán, bắp nước, ưu đãi, điểm

| Mã | Mô tả | Dữ liệu vào | Kết quả mong đợi | Kết quả thực tế | Test tự động |
| --- | --- | --- | --- | --- | --- |
| TC-TT-01 | Tạo đơn chờ thanh toán | Phiên có ghế đang giữ, gọi checkout 2 lần | Một đơn PENDING duy nhất (gọi lại trả cùng đơn), không kéo dài thời gian giữ ghế; hết hạn thì không phát vé | Đạt | `BookingFlowTest#pendingOrderIsIdempotentDoesNotExtendHoldAndExpiresWithoutIssuingTickets` |
| TC-TT-02 | Mở phiên/checkout đồng thời | 2 lần mở phiên và 2 lần checkout cùng lúc | Dùng lại cùng phiên và cùng đơn | Đạt | `BookingDatabaseTest#concurrentOpeningAndCheckoutRetriesReuseTheSameSessionAndOrder` |
| TC-TT-03 | Thanh toán QR mô phỏng | Gọi `POST /api/pay/demo/{token}` không đăng nhập: thiếu CSRF; 2 lần xác nhận đồng thời và 1 lần nữa | Thiếu CSRF → 403; cả 3 lần đều trả PAID, chỉ có 1 bản ghi thanh toán; chủ đơn thấy 2 mã vé; mở lại suất đó thì được phiên mới | Đạt | `BookingDatabaseTest#anonymousPhoneCanConfirmDemoPaymentExactlyOnceAndOwnerSeesTickets` |
| TC-TT-04 | Thanh toán đơn đã hết hạn | Xác nhận QR sau khi đơn hết hạn | 410 (thông báo "Đơn đã hết hạn hoặc đã bị hủy"), không phát vé | Đạt | `BookingDatabaseTest#expiredDemoPaymentCannotIssueTickets` |
| TC-TT-05 | Combo, voucher, thông tin người nhận | Checkout kèm bắp nước, mã giảm giá, tên/SĐT/email | Lưu đủ thông tin, trừ tồn kho và lượt dùng voucher; hủy đơn thì trả lại | Đạt | `BookingDatabaseTest#customerCheckoutStoresRecipientComboAndVoucherAndReturnsReservationsOnCancel` |
| TC-TT-06 | Dùng điểm khi thanh toán | Khách có điểm, dùng 400 điểm cho đơn 100.000đ | Giảm 20.000đ (1 điểm = 50đ); tối thiểu 100 điểm; tối đa 50% giá trị đơn; không vượt số dư | Đạt | `LoyaltyServiceTest#pointsDiscountIsPricedWithinBalanceMinimumAndHalfOfTheOrder` |
| TC-TT-07 | Tích điểm sau thanh toán | Đơn đã thanh toán 185.500đ, hạng Member | Cộng 185 điểm (1 điểm/1.000đ × hệ số 1,00), ghi lịch sử EARN_FROM_ORDER | Đạt | `LoyaltyServiceTest#paidOnlineOrderEarnsOnePointPerThousandAtMemberRate` |
| TC-TT-08 | Lên hạng | Khách 1.900 điểm, thanh toán 200.000đ, rồi thêm 100.000đ | Lên Silver (≥ 2.000); đơn sau tích theo hệ số 1,20 (120 điểm) | Đạt | `LoyaltyServiceTest#currentTierRateAppliesAndCrossingThresholdUpgrades` |
| TC-TT-09 | Không cộng điểm hai lần | Gọi tích điểm hai lần cho một đơn | Chỉ cộng một lần | Đạt | `LoyaltyServiceTest#orderIsNeverCreditedTwice` |
| TC-TT-10 | Điểm khi hủy đơn | Dùng điểm khi đặt rồi hủy; đơn đã thanh toán dùng điểm | Hủy trước khi trả tiền: trả lại điểm; được tích điểm trên phần tiền đã trả | Đạt | `BookingDatabaseTest#customerRedeemsPointsAtCheckoutGetsThemBackOnCancelAndEarnsOnThePaidRemainder` |
| TC-TT-11 | Vé điện tử | Đơn đã thanh toán | Tải được 1 ảnh PNG vé, gửi được email; nhân viên soát vé cả đơn; nhân viên in lại được đúng ảnh vé khách tải về | Đạt | `BookingDatabaseTest#customerGetsOnePngAndEmailAndStaffChecksInTheWholeOrder` |
| TC-TT-12 | Tính tổng tiền phía giao diện | Vé + combo + mã giảm có trần | Tổng đúng, giảm giá không vượt trần | Đạt | `frontend`: "Tổng vé, combo và giới hạn mã giảm được tính đúng" |

### Hoàn vé

| Mã | Mô tả | Dữ liệu vào | Kết quả mong đợi | Kết quả thực tế | Test tự động |
| --- | --- | --- | --- | --- | --- |
| TC-HV-01 | Mốc thời gian hoàn tiền | Đơn 185.000đ, suất 19:00 ngày 10/12/2026; hủy lúc 18:59 ngày 09/12, đúng 19:00 ngày 09/12, 16:59:59 và 17:00 ngày 10/12 | Trước 24 giờ: hoàn 100%; từ 24 giờ đến trước 2 giờ: hoàn 70% (129.500đ, rạp giữ 55.500đ); từ 2 giờ trước giờ chiếu: không cho hủy | Đạt | `RefundPolicyTest#fullRefundUntilADayBeforeThenSeventyPercentUntilTwoHoursBefore` |
| TC-HV-02 | Làm tròn tiền hoàn | 70% của 9.999đ | 6.999đ (làm tròn xuống đồng) | Đạt | `RefundPolicyTest#seventyPercentIsRoundedDownToWholeDong` |
| TC-HV-03 | Đơn không được tự hủy | Đơn chưa thanh toán; đơn tại quầy; đơn đã nhận bắp nước; vé đã soát; suất đã bị hủy | Không cho khách tự hủy (suất bị hủy thì đã được hoàn tự động) | Đạt | `RefundPolicyTest#onlyUnusedPaidOnlineOrdersOfALiveShowCanBeCancelled` |
| TC-HV-04 | Khách hủy theo chính sách, Quản lý hoàn đủ | Khách tự hủy; Quản lý hoàn tiền một đơn khác | Hoàn đúng phần trăm, vé bị thu hồi, ghế trống lại; Quản lý hoàn 100% | Đạt | `BookingDatabaseTest#customerCancelsOnTheTimePolicyAndManagerRefundsInFull` |
| TC-HV-05 | Hủy suất đã bán vé | Admin chuyển suất sang CANCELLED | Mọi vé được hoàn 100%, khách nhận thông báo, các phiên đặt dở bị kết thúc | Đạt | `BookingDatabaseTest#cancellingASoldShowtimeRefundsEveryTicketAndEndsPendingBookings` |
| TC-HV-06 | Thu hồi điểm khi hoàn | Đơn đã tích điểm rồi được hoàn | Trừ lại điểm đã cộng, không âm, xếp lại hạng | Đạt | `LoyaltyServiceTest#refundTakesBackEarnedPointsWithoutGoingNegativeAndReranksTheCustomer` |

### Nhân viên tại quầy và soát vé

| Mã | Mô tả | Dữ liệu vào | Kết quả mong đợi | Kết quả thực tế | Test tự động |
| --- | --- | --- | --- | --- | --- |
| TC-NV-01 | Bán vé tại quầy, soát vé, giao combo, bàn giao ca | Nhân viên được gán rạp; bán vé tiền mặt; lấy ảnh vé để in; quét mã; giao combo; bàn giao ca | Chỉ thao tác trên rạp được gán; ảnh vé có QR đúng mã đơn, nhân viên rạp khác nhận 404, Quản lý nhận 403; vé soát thành CHECKED_IN; combo thành SERVED; ca được bàn giao | Đạt | `BookingDatabaseTest#staffCounterCheckInComboAndHandoffUseAssignedCinemaAndSharedBooking` |
| TC-NV-02 | Soát vé cả đơn | Đơn 2 ghế (A1, A2) thanh toán bằng QR mô phỏng; quét mã đơn khi tắt rồi bật chế độ kiểm vé mô phỏng | Tắt chế độ mô phỏng → DEMO_ONLY; bật → xem trước "A1, A2", xác nhận → cả đơn CHECKED_IN; quét lại → USED | Đạt | `BookingDatabaseTest#customerGetsOnePngAndEmailAndStaffChecksInTheWholeOrder` |

### Quản lý rạp và Admin

| Mã | Mô tả | Dữ liệu vào | Kết quả mong đợi | Kết quả thực tế | Test tự động |
| --- | --- | --- | --- | --- | --- |
| TC-QL-01 | Quản lý điều hành rạp mình, tự sửa/dời suất và giao ca | Quản lý thao tác trên rạp được gán và rạp khác; dời suất chưa có vé và suất đã có ghế giữ; kéo ca sang đồng nghiệp, người rạp khác | Thao tác được trên rạp mình, bị chặn ở rạp khác; suất đổi ngay, không qua Admin; giờ mới thiếu 15 phút dọn phòng → 409; suất đã có ghế giữ chỉ dời giờ trong cùng phòng và cần lý do; giao ca được cho nhân viên cùng rạp không trùng ca, không đổi người khi ca trước đã chọn bàn giao tiền cho ca này | Đạt | `BookingDatabaseTest#managerCanOperateItsCinemaAndEditsShowtimesWithoutAdminApproval` |
| TC-QL-02 | Đề xuất phim/phòng chỉ có hiệu lực khi Admin duyệt | Quản lý gửi đề xuất phòng mới; Admin duyệt/từ chối; Quản lý gửi đề xuất suất chiếu | Trước khi duyệt không thay đổi dữ liệu; sau khi duyệt mới áp dụng; đề xuất suất chiếu → 400 | Đạt | `BookingDatabaseTest#managerProposalsTakeEffectOnlyWhenAdminApproves`, `ManagerShowtimeEditApiTest#managersNoLongerProposeShowtimesToTheAdmin` |
| TC-QL-03 | API sửa/dời suất và dời/giao ca | `PUT /api/manager/management/showtimes/{id}` và `/shifts/{id}` (có/không `staffId`); vai trò khác, thiếu CSRF, giá âm, định dạng `4D`, lý do > 1000 ký tự | Quản lý gọi được, giá/định dạng để trống thì giữ như cũ; vai trò khác hoặc thiếu CSRF → 403; dữ liệu sai → 400; API đề xuất đổi giờ cũ → 404 | Đạt | `ManagerShowtimeEditApiTest` (5 test) |
| TC-QL-04 | Quản lý chỉnh sơ đồ ghế phòng của rạp mình | Mở, lưu, nhân bản sơ đồ phòng rạp mình; phòng rạp khác; phòng có suất sắp chiếu | Lưu và nhân bản được, ghi nhật ký; phòng rạp khác → 404; phòng có suất sắp chiếu chỉ đổi được tình trạng ghế, đổi cấu trúc → 409; vai trò khác hoặc thiếu CSRF → 403 | Đạt | `BookingDatabaseTest#managerEditsSeatMapsOnlyInItsOwnCinemaWithTheSameLockAsAdmin`, `ManagerSeatLayoutApiTest` (2 test) |
| TC-SC-01 | Tạo suất chiếu | Phim 120 phút, giờ bắt đầu, giá từng loại ghế | Giờ kết thúc = bắt đầu + thời lượng; lưu đúng giá đã nhập | Đạt | `ShowtimeManagementTest#creationDerivesEndFromDurationAndSavesExplicitPrices` |
| TC-SC-02 | Chặn trùng lịch phòng | Suất mới chồng giờ hoặc cách suất trước < 15 phút; suất qua nửa đêm | 409 (thông báo "Trùng lịch phòng chiếu hoặc không đủ 15 phút dọn phòng…"), không lưu; trên CSDL thật: phòng khác, suất đã hủy, cách đúng 15 phút thì được | Đạt | `ShowtimeManagementTest#overlappingScheduleReturnsConflictWithoutSaving`, `ShowtimeDatabaseTest#midnightOverlapIsRejectedWhileAdjacencyOtherRoomsAndCancelledSlotsAreAllowed` |
| TC-SC-03 | Giá phải đủ mọi loại ghế | Thiếu giá một loại ghế, hoặc trùng loại | 400, không lưu | Đạt | `ShowtimeManagementTest#pricesMustCoverEveryPhysicalTypeExactlyOnce`, `ShowtimeDatabaseTest#incompletePricingDoesNotPersistAndFutureShowCannotBeCompleted` |
| TC-SC-04 | Vòng đời trạng thái suất | SCHEDULED → OPEN_FOR_SALE → CANCELLED/COMPLETED | Không mở lại suất đã hủy/hoàn thành; chỉ hoàn thành sau giờ kết thúc | Đạt | `ShowtimeManagementTest#scheduledShowCanOpenAndTerminalStatesCannotReopen`, `ShowtimeManagementTest#completionOnlyAllowedAfterEndAndCannotBeReopened` |
| TC-SC-05 | Sửa suất đang mở bán | Suất OPEN_FOR_SALE chưa có vé; sau đó có khách giữ ghế | Sửa được, vẫn mở bán; khi đã có ghế giữ → 409 | Đạt | `ShowtimeDatabaseTest#openShowtimeCanBeEditedOnlyWhileNoSeatIsSoldOrHeld`, `ShowtimeManagementTest#editOnlyScheduledOrOpenAndProtectExistingTicketsAndActiveHolds` |
| TC-SC-06 | Bảng giá gợi ý | Suất sáng/tối/khuya, thứ 2–5, thứ 6–CN, ngày lễ, 2D/3D, ghế VIP/đôi | 65.000 / 80.000 / 95.000đ; khuya −10.000đ; 3D +30.000đ; VIP/đôi = giá thường × số ô + phụ thu | Đạt | `TicketPricingTest` (5 test) |
| TC-AD-01 | Sinh sơ đồ ghế | Phòng 3 × 4 (hàng A thường, B VIP, C ghế đôi); phòng 27 × 1 | 10 ghế, tọa độ đúng, ghế đôi chiếm 2 ô; hàng thứ 27 là AA | Đạt | `CinemaManagementTest#generatesMixedRowsWithCorrectCoordinatesAndCoupleSpan`, `CinemaManagementTest#rowsBeyondZUseAaWithCorrectGridPosition` |
| TC-AD-02 | Khóa sửa sơ đồ khi đã bán vé | Phòng có suất tương lai; phòng có lịch sử vé/giữ ghế | Chặn thay đổi cấu trúc; vẫn cho đổi tình trạng ghế (hỏng/khóa) và thiết lập hiển thị | Đạt | `SeatLayoutTest#futureShowtimesBlockStructuralChangesButPermitPhysicalStatusAndDisplaySettings`, `SeatLayoutTest#historicalTicketsAndHoldsProtectTheLayoutAndAisleConversions` |
| TC-AD-03 | Tải poster | Ảnh JPEG thật; PNG giả, SVG, file rỗng, file > 5 MB | Lưu ảnh, chỉ lưu đường dẫn công khai; PNG giả/SVG/rỗng → 400, > 5 MB → 413, không lưu | Đạt | `MovieManagementTest#multipartStoresRealImageAndSavesOnlyPublicPathWithNormalizedTrailer`, `MovieManagementTest#rejectsFakeEmptyActiveAndOversizedImagesWithoutSaving` |
| TC-AD-04 | Thể loại | Tạo trùng tên, đổi tên trùng thể loại khác, xóa thể loại đang dùng | Cả ba trường hợp → 409 | Đạt | `MovieManagementTest#duplicateGenresAndDeletingAssignedGenreReturnConflict` |
| TC-AD-05 | Báo cáo doanh thu | Dữ liệu đơn đang có trong CSDL | Số đơn và doanh thu khớp truy vấn SQL trên đơn PAID (theo thanh toán thành công); tổng các mốc ngày/tuần/tháng bằng tổng chung; số vé theo mốc/phim/rạp cộng lại khớp; lọc theo rạp khớp | Đạt | `AdminReportDatabaseTest#reportMatchesPaidOrdersAndItsPartsAddUp` |
| TC-AD-06 | Báo cáo theo ngày/tuần/tháng | Khoảng 28/11–04/12; khoảng ngày sai | Chia đủ 7 ngày, 2 tuần, 2 tháng kể cả khi không có doanh thu; khoảng sai → thông báo tiếng Việt | Đạt | `AdminReportServiceTest#everyDayWeekAndMonthOfTheRangeIsABucketEvenWithoutSales`, `AdminReportServiceTest#invalidRangesAreRefusedInVietnamese` |
| TC-AD-08 | Ảnh sản phẩm bắp nước/combo | Tạo/sửa sản phẩm kèm tệp JPG/PNG; tệp không phải ảnh; tài khoản Nhân viên; lưu không chọn tệp | Ảnh được lưu và gắn vào sản phẩm, các trường khác giữ nguyên; tệp sai → 400; không phải Admin → 403; không chọn tệp thì dùng địa chỉ ảnh đã nhập | Đạt | `AdminOffersImageTest` (4 test) |
| TC-AD-07 | Quyền Admin và CSRF | Gọi API quản trị khi chưa đăng nhập, không phải Admin, hoặc thiếu CSRF | Chưa đăng nhập → 401; không phải Admin hoặc thiếu CSRF → 403 | Đạt | `CinemaManagementTest#managementRequiresAdminAndCsrfWhileAuthenticatedUsersCanView`, `ShowtimeManagementTest#adminAndCsrfRequiredForChanges` |

## 4.4. Kiểm tra thủ công trên giao diện

Ngoài test tự động, các luồng dưới đây đã được chạy thử trên trình duyệt ngày 04/12/2026, với bản build hiện tại và một bản sao CSDL:

| Mã | Thao tác | Kết quả |
| --- | --- | --- |
| TC-UI-01 | Khách chưa đăng nhập mở trang phim, chọn suất | Hiện "Vui lòng đăng nhập để chọn ghế và đặt vé." Đăng nhập xong quay về đúng trang phim |
| TC-UI-02 | Chọn 2 ghế ở suất 11:15 | Khung tóm tắt hiện "Tiền vé (2 ghế) 130.000 ₫" (giá suất sáng 65.000đ) |
| TC-UI-03 | Admin mở trang tổng quan | Biểu đồ doanh thu, tooltip, xếp hạng phim/rạp hiển thị đúng. Tooltip không hiện dòng ưu đãi khi bằng 0 |
| TC-UI-04 | Admin sửa giờ một suất đang mở bán | Giờ trùng suất sau bị chặn kèm thông báo tiếng Việt. Giờ hợp lệ thì lưu được, suất vẫn mở bán |
| TC-UI-05 | Mở `/staff` khi chưa đăng nhập | Chuyển về trang đăng nhập |

Các luồng của Quản lý dưới đây được chạy thử ngày 06/12/2026 bằng tài khoản Quản lý demo trên CSDL demo, thao tác qua giao diện;
dữ liệu bị đổi khi thử đã được trả lại như cũ (nhật ký thao tác vẫn giữ các dòng ghi nhận):

| Mã | Thao tác | Kết quả |
| --- | --- | --- |
| TC-UI-06 | Tab Lịch chiếu, lịch theo ngày: kéo một suất chưa có vé chồng lên suất khác, rồi kéo tới giờ trống | Lần đầu báo lỗi trùng lịch, không lưu. Lần sau lưu ngay giờ mới, không qua Admin; nhật ký ghi "Sửa / dời suất chiếu" |
| TC-UI-07 | Kéo một suất đã có vé | Mở biểu mẫu sửa: phim, phòng, giá, định dạng bị khóa, phải nhập lý do mới lưu được |
| TC-UI-08 | Bấm vào khoảng trống trên lịch theo ngày | Biểu mẫu tạo suất mở ra, điền sẵn phòng và giờ bắt đầu đã bấm |
| TC-UI-09 | Tab Ca làm, phân ca theo ngày: kéo một ca sang hàng nhân viên khác; thả vào hàng "Suất cần người" | Ca được giao cho người mới sau khi ghi lý do, nhật ký ghi "Điều chỉnh ca" kèm tên người cũ → người mới; hàng "Suất cần người" không nhận ca thả vào |
| TC-UI-10 | Tab Gửi đề xuất | Chỉ còn hai loại "Phim mới" và "Phòng chiếu mới". Gọi thẳng API với loại suất chiếu bị từ chối (400) |
