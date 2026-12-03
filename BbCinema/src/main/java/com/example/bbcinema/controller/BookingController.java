package com.example.bbcinema.controller;

import com.example.bbcinema.dto.BookingDtos.*;
import com.example.bbcinema.service.BookingService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;

import java.util.UUID;

@RestController
@RequestMapping("/api")
@Tag(name = "Đặt vé - Chọn và giữ ghế", description = "Đăng nhập trước. Mở phiên → chọn ghế → chốt đơn chờ thanh toán. Swagger tự gửi cookie và CSRF.")
@ApiResponses({
        @ApiResponse(responseCode = "200", description = "Thành công", useReturnTypeSchema = true),
        @ApiResponse(responseCode = "400", description = "Ghế trùng, khác phòng hoặc không liền nhau; dữ liệu không hợp lệ",
                content = @Content(schema = @Schema(implementation = ErrorResponse.class))),
        @ApiResponse(responseCode = "401", description = "Chưa đăng nhập",
                content = @Content(schema = @Schema(implementation = ErrorResponse.class))),
        @ApiResponse(responseCode = "403", description = "CSRF token không hợp lệ",
                content = @Content(schema = @Schema(implementation = ErrorResponse.class))),
        @ApiResponse(responseCode = "404", description = "Không tìm thấy suất chiếu hoặc phiên thuộc tài khoản hiện tại",
                content = @Content(schema = @Schema(implementation = ErrorResponse.class))),
        @ApiResponse(responseCode = "409", description = "Ghế không còn trống hoặc suất chiếu/phiên không cho phép thao tác",
                content = @Content(schema = @Schema(implementation = ErrorResponse.class))),
        @ApiResponse(responseCode = "410", description = "Phiên hoặc thời gian giữ ghế đã hết; mở phiên/chọn ghế lại",
                content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
})
public class BookingController {
    private final BookingService service;

    public BookingController(BookingService service) { this.service = service; }

    @GetMapping("/showtimes/{showtimeId}/seat-map")
    @Operation(summary = "1. Xem vị trí và trạng thái ghế của suất chiếu",
            description = "Dùng showtimeId lấy từ API lịch chiếu. Trả tọa độ, lối đi, ghế đôi, giá và trạng thái theo đúng suất; thao tác này chưa bắt đầu đếm giờ.")
    public SeatMapResponse seatMap(@PathVariable Long showtimeId, Authentication auth) {
        return service.getSeatMap(showtimeId, auth.getName());
    }

    @PostMapping("/showtimes/{showtimeId}/booking-sessions")
    @Operation(summary = "2. Mở màn hình chọn ghế và bắt đầu phiên 10 phút",
            description = "Frontend gọi khi bấm giờ chiếu để mở chọn ghế. Gọi lại trong phiên đang còn hạn trả cùng sessionId và hạn cũ, kể cả ở tab khác. Hạn không vượt giờ bắt đầu chiếu.")
    public SessionResponse start(@PathVariable Long showtimeId, Authentication auth) {
        return service.startSession(showtimeId, auth.getName());
    }

    @GetMapping("/booking-sessions/{sessionId}")
    @Operation(summary = "3. Cập nhật sơ đồ ghế và hai bộ đếm thời gian",
            description = "Không gia hạn phiên/giữ ghế. Sau khi hết giờ vẫn trả trạng thái EXPIRED để kiểm tra trên Swagger. Mốc thời gian có múi giờ +07:00; frontend đếm từ serverTime và các expiresAt.")
    public SessionResponse get(@PathVariable UUID sessionId, Authentication auth) {
        return service.getSession(sessionId, auth.getName());
    }

    @PutMapping("/booking-sessions/{sessionId}/seats")
    @Operation(summary = "4. Chọn hoặc thay toàn bộ nhóm ghế liền nhau, giữ tối đa 5 phút",
            description = "Gửi toàn bộ seatIds mới. Kiểm tra ghế sát nhau trong từng hàng, không qua lối đi và tối thiểu 2 ghế mỗi hàng nếu chọn nhiều hàng; tất cả ghế phải trống. Đổi ghế thành công mới nhả nhóm cũ. Đổi ghế/gọi lại khi đang giữ không đặt lại bộ đếm 5 phút. Ghế đôi là một ghế, tính một giá.")
    public SessionResponse select(@PathVariable UUID sessionId, @Valid @RequestBody SelectSeatsRequest body,
                                  Authentication auth) {
        return service.selectSeats(sessionId, body, auth.getName());
    }

    @DeleteMapping("/booking-sessions/{sessionId}/seats")
    @Operation(summary = "5. Bỏ chọn và nhả ngay toàn bộ ghế đang giữ",
            description = "Giữ nguyên hạn phiên 10 phút. Nếu đã tạo đơn, dùng API hủy phiên để hủy đơn và nhả ghế.")
    public SessionResponse release(@PathVariable UUID sessionId, Authentication auth) {
        return service.releaseSeats(sessionId, auth.getName());
    }

    @PostMapping("/booking-sessions/{sessionId}/checkout")
    @Operation(summary = "6. Chốt ghế và tạo đơn PENDING",
            description = "Tính tiền từ giá suất chiếu tại máy chủ. Cần ghế còn trong hạn giữ. Hạn thanh toán bằng hạn giữ ghế còn lại, không cộng thêm 5 phút; gọi lại trả cùng đơn. Chưa phát hành vé hay đánh dấu đã thanh toán.")
    public SessionResponse checkout(@PathVariable UUID sessionId, Authentication auth,
                                    @Valid @RequestBody(required = false) CheckoutInput input) {
        return service.checkout(sessionId, auth.getName(), input);
    }

    @DeleteMapping("/booking-sessions/{sessionId}")
    @Operation(summary = "7. Hủy phiên, nhả ghế và hết hạn đơn chờ thanh toán",
            description = "Có thể gọi lại an toàn. Chỉ chủ phiên được xem hoặc thay đổi phiên.")
    public SessionResponse cancel(@PathVariable UUID sessionId, Authentication auth) {
        return service.cancelSession(sessionId, auth.getName());
    }
}
