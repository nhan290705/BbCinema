package com.example.bbcinema.service;

import com.example.bbcinema.enums.FnbStatus;
import com.example.bbcinema.enums.OrderChannel;
import com.example.bbcinema.enums.PaymentStatus;
import com.example.bbcinema.enums.ShowtimeStatus;
import com.example.bbcinema.model.booking.Order;
import com.example.bbcinema.model.movie.Showtime;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.LocalDateTime;

import static org.junit.jupiter.api.Assertions.*;

class RefundPolicyTest {
    private static final LocalDateTime START = LocalDateTime.of(2026, 12, 10, 19, 0);

    @Test
    void fullRefundUntilADayBeforeThenSeventyPercentUntilTwoHoursBefore() {
        var order = order("185000");
        var full = RefundPolicy.quote(order, show(), false, START.minusHours(24).minusMinutes(1));
        assertTrue(full.allowed());
        assertEquals(100, full.percent());
        assertEquals(0, full.amount().compareTo(new BigDecimal("185000")));
        assertEquals(0, full.fee().signum());

        var late = RefundPolicy.quote(order, show(), false, START.minusHours(24));
        assertEquals(70, late.percent());
        assertEquals(new BigDecimal("129500"), late.amount());
        assertEquals(0, late.fee().compareTo(new BigDecimal("55500")));
        assertTrue(RefundPolicy.quote(order, show(), false, START.minusHours(2).minusSeconds(1)).allowed());

        var closed = RefundPolicy.quote(order, show(), false, START.minusHours(2));
        assertFalse(closed.allowed());
        assertEquals(START.minusHours(2), closed.deadline());
        assertEquals(START.minusHours(24), closed.fullRefundUntil());
    }

    @Test
    void seventyPercentIsRoundedDownToWholeDong() {
        assertEquals(new BigDecimal("6999"), RefundPolicy.share(new BigDecimal("9999.00"), 70));
        assertEquals(new BigDecimal("9999.00"), RefundPolicy.share(new BigDecimal("9999.00"), 100));
    }

    @Test
    void onlyUnusedPaidOnlineOrdersOfALiveShowCanBeCancelled() {
        var early = START.minusDays(3);
        var unpaid = order("90000");
        unpaid.setPaymentStatus(PaymentStatus.PENDING);
        assertFalse(RefundPolicy.quote(unpaid, show(), false, early).allowed());

        var counter = order("90000");
        counter.setOrderChannel(OrderChannel.POS_COUNTER);
        assertFalse(RefundPolicy.quote(counter, show(), false, early).allowed());

        var served = order("90000");
        served.setFnbFulfillmentStatus(FnbStatus.SERVED);
        assertFalse(RefundPolicy.quote(served, show(), false, early).allowed());

        assertFalse(RefundPolicy.quote(order("90000"), show(), true, early).allowed(), "a checked-in ticket was used");

        var cancelled = show();
        cancelled.setStatus(ShowtimeStatus.CANCELLED);
        var quote = RefundPolicy.quote(order("90000"), cancelled, false, early);
        assertFalse(quote.allowed());
        assertTrue(quote.blockedReason().contains("tự động"));
    }

    private static Order order(String amount) {
        var order = new Order();
        order.setPaymentStatus(PaymentStatus.PAID);
        order.setOrderChannel(OrderChannel.ONLINE_APP);
        order.setFinalAmount(new BigDecimal(amount));
        return order;
    }

    private static Showtime show() {
        var show = new Showtime();
        show.setStartTime(START);
        show.setEndTime(START.plusHours(2));
        show.setStatus(ShowtimeStatus.OPEN_FOR_SALE);
        return show;
    }
}
