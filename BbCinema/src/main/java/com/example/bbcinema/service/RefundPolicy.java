package com.example.bbcinema.service;

import com.example.bbcinema.enums.FnbStatus;
import com.example.bbcinema.enums.OrderChannel;
import com.example.bbcinema.enums.PaymentStatus;
import com.example.bbcinema.enums.ShowtimeStatus;
import com.example.bbcinema.model.booking.Order;
import com.example.bbcinema.model.movie.Showtime;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Duration;
import java.time.LocalDateTime;

/**
 * When a customer may cancel an online booking themselves, and how much comes back: everything up to
 * {@link #FULL_REFUND_BEFORE} before the show, {@value #LATE_REFUND_PERCENT}% until {@link #CANCEL_CLOSES_BEFORE}
 * before it, then no more online cancellation. A showtime the cinema cancels, or a refund a manager grants, always
 * gives back everything and does not go through this policy.
 */
public final class RefundPolicy {
    public static final Duration FULL_REFUND_BEFORE = Duration.ofHours(24);
    public static final Duration CANCEL_CLOSES_BEFORE = Duration.ofHours(2);
    public static final int LATE_REFUND_PERCENT = 70;

    public record Quote(boolean allowed, int percent, BigDecimal amount, BigDecimal fee,
                        LocalDateTime fullRefundUntil, LocalDateTime deadline, String blockedReason) {}

    private RefundPolicy() {}

    public static Quote quote(Order order, Showtime showtime, boolean checkedIn, LocalDateTime now) {
        LocalDateTime start = showtime.getStartTime();
        LocalDateTime fullUntil = start.minus(FULL_REFUND_BEFORE), deadline = start.minus(CANCEL_CLOSES_BEFORE);
        String blocked = null;
        if (order.getPaymentStatus() != PaymentStatus.PAID) blocked = "Chỉ hủy được đơn đã thanh toán";
        else if (order.getOrderChannel() != OrderChannel.ONLINE_APP) blocked = "Vé mua tại quầy được hỗ trợ hủy tại quầy vé của rạp";
        else if (showtime.getStatus() == ShowtimeStatus.CANCELLED) blocked = "Suất chiếu đã hủy, đơn được hoàn tiền tự động";
        else if (checkedIn) blocked = "Vé đã được soát nên không thể hủy";
        else if (order.getFnbFulfillmentStatus() == FnbStatus.SERVED) blocked = "Bắp nước đã được nhận nên không thể hủy online";
        else if (!now.isBefore(deadline)) blocked = "Đã quá hạn hủy: chỉ hủy được trước giờ chiếu "
                + CANCEL_CLOSES_BEFORE.toHours() + " tiếng";
        if (blocked != null) return new Quote(false, 0, BigDecimal.ZERO, BigDecimal.ZERO, fullUntil, deadline, blocked);
        int percent = now.isBefore(fullUntil) ? 100 : LATE_REFUND_PERCENT;
        BigDecimal paid = order.getFinalAmount() == null ? BigDecimal.ZERO : order.getFinalAmount();
        BigDecimal amount = share(paid, percent);
        return new Quote(true, percent, amount, paid.subtract(amount), fullUntil, deadline, null);
    }

    /** The refunded part of a payment, rounded down to whole đồng. */
    public static BigDecimal share(BigDecimal paid, int percent) {
        if (percent >= 100) return paid;
        return paid.multiply(BigDecimal.valueOf(percent)).divide(BigDecimal.valueOf(100), 0, RoundingMode.DOWN);
    }
}
