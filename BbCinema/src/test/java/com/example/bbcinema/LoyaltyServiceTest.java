package com.example.bbcinema;

import com.example.bbcinema.enums.PaymentStatus;
import com.example.bbcinema.model.booking.Order;
import com.example.bbcinema.model.user.MembershipTier;
import com.example.bbcinema.model.user.PointHistory;
import com.example.bbcinema.model.user.User;
import com.example.bbcinema.repository.MembershipTierRepository;
import com.example.bbcinema.repository.PointHistoryRepository;
import com.example.bbcinema.repository.UserRepository;
import com.example.bbcinema.service.CustomerMessages;
import com.example.bbcinema.service.LoyaltyService;
import jakarta.persistence.EntityManager;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class LoyaltyServiceTest {
    private final UserRepository users = mock(UserRepository.class);
    private final MembershipTierRepository tiers = mock(MembershipTierRepository.class);
    private final PointHistoryRepository history = mock(PointHistoryRepository.class);
    private final CustomerMessages messages = mock(CustomerMessages.class);
    private final LoyaltyService service = new LoyaltyService(users, tiers, history, messages, mock(EntityManager.class));
    private final MembershipTier member = tier(1, "Member", 0, "1.00");
    private final MembershipTier silver = tier(2, "Silver", 2_000, "1.20");
    private final MembershipTier gold = tier(3, "Gold", 5_000, "1.50");
    private User customer;

    @BeforeEach
    void setup() {
        customer = new User();
        customer.setId(7L);
        customer.setEmail("khach@test.vn");
        customer.setCurrentPoints(0);
        when(tiers.findByIsActiveTrueOrderByMinPointsRequiredAsc()).thenReturn(List.of(member, silver, gold));
        when(users.findByEmailIgnoreCase("khach@test.vn")).thenReturn(Optional.of(customer));
    }

    @Test
    void paidOnlineOrderEarnsOnePointPerThousandAtMemberRate() {
        Order order = order(1L, "185500");

        assertEquals(185, service.earnFromOrder(order));

        assertEquals(185, customer.getCurrentPoints());
        assertSame(member, customer.getTier());
        ArgumentCaptor<PointHistory> saved = ArgumentCaptor.forClass(PointHistory.class);
        verify(history).save(saved.capture());
        assertEquals(185, saved.getValue().getPointsChange());
        assertEquals(185, saved.getValue().getBalanceAfter());
        assertEquals(LoyaltyService.EARN_FROM_ORDER, saved.getValue().getReason());
        assertSame(order, saved.getValue().getOrder());
        verify(messages).pointsEarned(customer, order, 185, 185, null);
    }

    @Test
    void currentTierRateAppliesAndCrossingThresholdUpgrades() {
        customer.setCurrentPoints(1_900);
        when(history.lifetimeEarned(7L)).thenReturn(1_900L);

        assertEquals(200, service.earnFromOrder(order(2L, "200000")));

        assertEquals(2_100, customer.getCurrentPoints());
        assertSame(silver, customer.getTier());
        verify(messages).pointsEarned(eq(customer), any(), eq(200), eq(2_100), eq("Silver"));

        when(history.lifetimeEarned(7L)).thenReturn(2_100L);
        assertEquals(120, service.earnFromOrder(order(3L, "100000")));
        assertEquals(2_220, customer.getCurrentPoints());
    }

    @Test
    void orderIsNeverCreditedTwice() {
        when(history.existsByOrderIdAndReason(4L, LoyaltyService.EARN_FROM_ORDER)).thenReturn(true);

        assertEquals(0, service.earnFromOrder(order(4L, "300000")));

        assertEquals(0, customer.getCurrentPoints());
        verify(history, never()).save(any());
    }

    @Test
    void unpaidCounterAndFreeOrdersEarnNothing() {
        Order pending = order(5L, "100000");
        pending.setPaymentStatus(PaymentStatus.PENDING);
        Order counter = order(6L, "100000");
        counter.setCustomer(null);
        Order free = order(7L, "0");
        Order tiny = order(8L, "999");

        for (Order order : List.of(pending, counter, free, tiny)) assertEquals(0, service.earnFromOrder(order));

        verify(history, never()).save(any());
        verifyNoInteractions(messages);
    }

    @Test
    void refundTakesBackEarnedPointsWithoutGoingNegativeAndReranksTheCustomer() {
        Order refunded = order(9L, "300000");
        refunded.setPaymentStatus(PaymentStatus.REFUNDED);
        customer.setCurrentPoints(120);
        customer.setTier(silver);
        when(history.sumByOrderIdAndReason(9L, LoyaltyService.EARN_FROM_ORDER)).thenReturn(300L);
        when(history.lifetimeEarned(7L)).thenReturn(1_800L);

        // 300 were earned but 180 are already spent: only what is left can be taken back.
        assertEquals(120, service.revokeEarned(refunded));

        assertEquals(0, customer.getCurrentPoints());
        assertSame(member, customer.getTier());
        ArgumentCaptor<PointHistory> saved = ArgumentCaptor.forClass(PointHistory.class);
        verify(history).save(saved.capture());
        assertEquals(-120, saved.getValue().getPointsChange());
        assertEquals(LoyaltyService.REVOKE_EARN, saved.getValue().getReason());

        when(history.existsByOrderIdAndReason(9L, LoyaltyService.REVOKE_EARN)).thenReturn(true);
        assertEquals(0, service.revokeEarned(refunded));
        Order stillPaid = order(10L, "300000");
        when(history.sumByOrderIdAndReason(10L, LoyaltyService.EARN_FROM_ORDER)).thenReturn(300L);
        assertEquals(0, service.revokeEarned(stillPaid));
        verify(history, times(1)).save(any());
    }

    @Test
    void summaryReportsTierProgressFromLifetimePoints() {
        customer.setCurrentPoints(2_500);
        when(history.lifetimeEarned(7L)).thenReturn(2_500L);

        LoyaltyService.Summary summary = service.summary("khach@test.vn");

        assertEquals(2_500, summary.points());
        assertEquals("Silver", summary.tier().name());
        assertEquals("Gold", summary.nextTier().name());
        assertEquals(2_500, summary.pointsToNextTier());
        assertEquals(3, summary.tiers().size());

        when(history.lifetimeEarned(7L)).thenReturn(9_000L);
        LoyaltyService.Summary top = service.summary("khach@test.vn");
        assertEquals("Gold", top.tier().name());
        assertNull(top.nextTier());
        assertEquals(0, top.pointsToNextTier());
    }

    @Test
    void pointsDiscountIsPricedWithinBalanceMinimumAndHalfOfTheOrder() {
        customer.setCurrentPoints(1_000);
        var quote = new com.example.bbcinema.dto.BookingDtos.Quote(new BigDecimal("150000"), BigDecimal.ZERO,
                new BigDecimal("50000"), new BigDecimal("100000"), List.of());

        var priced = service.applyPoints(customer, quote, 400, false);
        assertEquals(400, priced.pointsUsed());
        assertEquals(0, priced.pointsDiscount().compareTo(new BigDecimal("20000")));
        assertEquals(0, priced.total().compareTo(new BigDecimal("80000")));
        assertSame(quote, service.applyPoints(customer, quote, 0, false));

        assertEquals(409, status(() -> service.applyPoints(customer, quote, 99, false)));
        assertEquals(409, status(() -> service.applyPoints(customer, quote, 1_001, false)));
        customer.setCurrentPoints(5_000);
        assertEquals(1_000, service.applyPoints(customer, quote, 1_000, false).pointsUsed());
        assertEquals(409, status(() -> service.applyPoints(customer, quote, 1_001, false)));
    }

    @Test
    void redeemDeductsOnceAndRefundReturnsOnlyUnpaidRedemptions() {
        customer.setCurrentPoints(500);
        Order order = order(9L, "80000");
        order.setPaymentStatus(PaymentStatus.PENDING);
        order.setPointsUsed(300);

        service.redeem(order);
        assertEquals(200, customer.getCurrentPoints());
        when(history.existsByOrderIdAndReason(9L, LoyaltyService.REDEEM_DISCOUNT)).thenReturn(true);
        service.redeem(order);
        assertEquals(200, customer.getCurrentPoints());

        order.setPaymentStatus(PaymentStatus.EXPIRED);
        service.refund(order);
        assertEquals(500, customer.getCurrentPoints());
        when(history.existsByOrderIdAndReason(9L, LoyaltyService.REFUND_REDEEM)).thenReturn(true);
        service.refund(order);
        assertEquals(500, customer.getCurrentPoints());

        ArgumentCaptor<PointHistory> saved = ArgumentCaptor.forClass(PointHistory.class);
        verify(history, times(2)).save(saved.capture());
        assertEquals(List.of(-300, 300), saved.getAllValues().stream().map(PointHistory::getPointsChange).toList());
        assertEquals(List.of(LoyaltyService.REDEEM_DISCOUNT, LoyaltyService.REFUND_REDEEM),
                saved.getAllValues().stream().map(PointHistory::getReason).toList());
    }

    @Test
    void paidOrdersKeepTheirRedeemedPoints() {
        customer.setCurrentPoints(100);
        Order order = order(10L, "50000");
        order.setPointsUsed(300);
        when(history.existsByOrderIdAndReason(10L, LoyaltyService.REDEEM_DISCOUNT)).thenReturn(true);

        service.refund(order);

        assertEquals(100, customer.getCurrentPoints());
        verify(history, never()).save(any());
    }

    private static int status(Runnable action) {
        return assertThrows(org.springframework.web.server.ResponseStatusException.class, action::run).getStatusCode().value();
    }

    private Order order(Long id, String amount) {
        Order order = new Order();
        order.setId(id);
        order.setOrderCode("BB-" + id);
        order.setCustomer(customer);
        order.setFinalAmount(new BigDecimal(amount));
        order.setPaymentStatus(PaymentStatus.PAID);
        return order;
    }

    private static MembershipTier tier(int id, String name, int min, String rate) {
        MembershipTier tier = new MembershipTier();
        tier.setId(id);
        tier.setTierName(name);
        tier.setMinPointsRequired(min);
        tier.setPointsEarnRate(new BigDecimal(rate));
        tier.setIsActive(true);
        return tier;
    }
}
