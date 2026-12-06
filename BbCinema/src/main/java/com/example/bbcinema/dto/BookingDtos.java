package com.example.bbcinema.dto;

import com.example.bbcinema.enums.BookingSessionStatus;
import com.example.bbcinema.enums.PaymentStatus;
import com.example.bbcinema.enums.SeatStatus;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Map;
import java.util.UUID;

public final class BookingDtos {
    private BookingDtos() {}

    public enum Availability { AVAILABLE, HELD, HELD_BY_YOU, BOOKED, UNAVAILABLE, AISLE }

    public record ErrorResponse(String message, Map<String, String> errors) {}

    public record SelectSeatsRequest(
            @Schema(description = "Toàn bộ ghế muốn chọn, liền nhau trong từng hàng theo gridX/widthUnits, tối thiểu 2 ghế mỗi hàng nếu chọn nhiều hàng; ghế đôi gửi một ID.",
                    example = "[101,102]")
            @NotEmpty @Size(max = 100) List<@NotNull @Positive Long> seatIds) {}

    public record ShowtimeInfo(Long showtimeId, Long movieId, String movieTitle, Long cinemaId,
                               String cinemaName, Long auditoriumId, String auditoriumName,
                               LocalDateTime startTime, LocalDateTime endTime, String format) {}

    public record SeatView(Long seatId, String label, String rowLabel, Integer colNumber, Integer gridX,
                           Integer gridY, Integer widthUnits, Integer seatTypeId, String seatTypeName,
                           Integer seatSpan, SeatStatus physicalStatus, Availability availability,
                           boolean selectable,
                           @Schema(description = "Giá cuối cùng cho cả ghế, kể cả ghế đôi; không cộng lại phụ thu.")
                           BigDecimal price,
                           OffsetDateTime holdExpiresAt) {}

    public record SeatMapResponse(ShowtimeInfo showtime, Integer totalRows, Integer totalCols,
                                  SeatLayoutDtos.Settings settings, OffsetDateTime serverTime,
                                  List<SeatView> seats) {}

    public record PendingOrder(Long orderId, String orderCode, PaymentStatus paymentStatus,
                               BigDecimal ticketSubtotal, BigDecimal finalAmount, OffsetDateTime expiresAt,
                               UUID demoPaymentToken, String demoPaymentOrigin, List<String> ticketCodes) {}

    public record Recipient(@NotBlank @Size(max = 100) String fullName,
                            @NotBlank @Email @Size(max = 120) String email,
                            @NotBlank @Pattern(regexp = "0[0-9]{9}") String phone) {}
    /** {@code points}: membership points the customer wants to redeem (online bookings only). */
    public record CartInput(@Size(max = 30) Map<@Positive Long, @NotNull @Min(0) @Max(10) Integer> quantities,
                            @Size(max = 50) String promo,
                            @Min(0) @Max(1_000_000) Integer points) {
        public CartInput(Map<Long, Integer> quantities, String promo) { this(quantities, promo, null); }
        public int requestedPoints() { return points == null ? 0 : points; }
    }
    public record CheckoutInput(@NotNull @Valid Recipient recipient, @Valid CartInput cart) {}
    public record MenuItem(Long id, String name, String category, BigDecimal price, int stock, String imageUrl) {}
    public record ProductLine(Long id, String name, int quantity, BigDecimal unitPrice, BigDecimal total) {}
    public record Quote(BigDecimal ticketSubtotal, BigDecimal comboSubtotal, BigDecimal discount, BigDecimal total,
                        List<ProductLine> products, int pointsUsed, BigDecimal pointsDiscount) {
        public Quote(BigDecimal ticketSubtotal, BigDecimal comboSubtotal, BigDecimal discount, BigDecimal total,
                     List<ProductLine> products) {
            this(ticketSubtotal, comboSubtotal, discount, total, products, 0, BigDecimal.ZERO);
        }

        public Quote withPoints(int points, BigDecimal value) {
            return new Quote(ticketSubtotal, comboSubtotal, discount, total.subtract(value), products, points, value);
        }
    }
    public record Film(Long id, String title, String posterUrl, Integer durationMinutes, String ageRating) {}
    public record CinemaInfo(Long id, String cinemaName) {}
    public record TicketSeat(Long seatId, String label) {}
    public record AdmissionTicket(String code, String seat, boolean demo) {}
    public record CustomerOrder(String orderCode, UUID sessionId, PaymentStatus status, Film movie, CinemaInfo cinema,
                                ShowtimeInfo showtime, Recipient contact, List<TicketSeat> seats, List<ProductLine> products,
                                BigDecimal ticketSubtotal, BigDecimal comboSubtotal, BigDecimal discount, BigDecimal total,
                                OffsetDateTime createdAt, OffsetDateTime expiresAt, OffsetDateTime serverTime,
                                UUID demoPaymentToken, String demoPaymentOrigin, List<String> ticketCodes,
                                List<AdmissionTicket> admissionTickets, int pointsUsed, BigDecimal pointsDiscount,
                                RefundInfo refund) {}
    /** Self-cancellation terms for a paid order and, once refunded, what was given back. */
    public record RefundInfo(boolean allowed, int percent, BigDecimal amount, BigDecimal fee,
                             OffsetDateTime fullRefundUntil, OffsetDateTime deadline, String blockedReason,
                             RefundRecord refunded) {}
    public record RefundRecord(String kind, int percent, BigDecimal amount, BigDecimal fee, String paymentMethod,
                               String reason, OffsetDateTime createdAt) {}
    public record OrderPage(List<CustomerOrder> items, int page, int totalPages, long totalItems) {}

    public record DemoPaymentView(String orderCode, BigDecimal amount, PaymentStatus status) {}
    public record CounterPayment(String orderCode, BigDecimal amount, PaymentStatus status,
                                 UUID token, LocalDateTime expiresAt, String paymentOrigin) {}

    public record SessionResponse(UUID sessionId, BookingSessionStatus status,
                                  OffsetDateTime serverTime, OffsetDateTime startedAt,
                                  OffsetDateTime sessionExpiresAt,
                                  @Schema(description = "Số giây còn lại của phiên 10 phút, tính từ máy chủ. Tải lại không gia hạn.")
                                  long sessionRemainingSeconds,
                                  OffsetDateTime holdExpiresAt,
                                  @Schema(description = "Số giây giữ ghế còn lại, tối đa 300 giây và không vượt quá hạn phiên/giờ chiếu.")
                                  long holdRemainingSeconds,
                                  List<Long> selectedSeatIds, int occupantCount, BigDecimal ticketSubtotal,
                                  PendingOrder order, SeatMapResponse seatMap) {}
}
