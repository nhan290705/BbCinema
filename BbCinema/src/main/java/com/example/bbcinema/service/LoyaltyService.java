package com.example.bbcinema.service;

import com.example.bbcinema.dto.BookingDtos.Quote;
import com.example.bbcinema.enums.PaymentStatus;
import com.example.bbcinema.model.booking.Order;
import com.example.bbcinema.model.user.MembershipTier;
import com.example.bbcinema.model.user.PointHistory;
import com.example.bbcinema.model.user.User;
import com.example.bbcinema.repository.MembershipTierRepository;
import com.example.bbcinema.repository.PointHistoryRepository;
import com.example.bbcinema.repository.UserRepository;
import jakarta.persistence.EntityManager;
import jakarta.persistence.LockModeType;
import org.springframework.data.domain.PageRequest;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDateTime;
import java.util.List;

/**
 * Membership points: every {@value #VND_PER_POINT} VND actually paid earns 1 point, multiplied by the
 * customer's tier rate. Tiers follow lifetime earned points, so spending points later never demotes anyone.
 * Online bookings may redeem points: each point is worth {@value #POINT_VALUE_VND} VND, at least
 * {@value #MIN_REDEEM_POINTS} points per order and at most half of the amount left after vouchers. Redeemed points
 * are taken when the order is created and given back if it expires, is cancelled before payment or is refunded. A
 * refund also takes back the points the order earned, and they stop counting towards the tier.
 */
@Service
// Validation errors (409) must not mark the caller's booking transaction rollback-only, matching BookingService.
@Transactional(noRollbackFor = ResponseStatusException.class)
public class LoyaltyService {
    public static final int VND_PER_POINT = 1_000;
    public static final int POINT_VALUE_VND = 50;
    public static final int MIN_REDEEM_POINTS = 100;
    public static final int MAX_REDEEM_PERCENT = 50;
    public static final String EARN_FROM_ORDER = "EARN_FROM_ORDER";
    public static final String REDEEM_DISCOUNT = "REDEEM_DISCOUNT";
    public static final String REFUND_REDEEM = "REFUND_REDEEM";
    public static final String REVOKE_EARN = "REVOKE_EARN";
    private static final int PAGE_SIZE = 10;

    private final UserRepository users;
    private final MembershipTierRepository tiers;
    private final PointHistoryRepository history;
    private final CustomerMessages messages;
    private final EntityManager entityManager;

    public LoyaltyService(UserRepository users, MembershipTierRepository tiers, PointHistoryRepository history,
                          CustomerMessages messages, EntityManager entityManager) {
        this.users = users;
        this.tiers = tiers;
        this.history = history;
        this.messages = messages;
        this.entityManager = entityManager;
    }

    public record TierView(String name, int minPoints, BigDecimal earnRate) {}
    public record Summary(int points, long lifetimePoints, TierView tier, TierView nextTier,
                          long pointsToNextTier, int vndPerPoint, List<TierView> tiers,
                          int pointValueVnd, int minRedeemPoints, int maxRedeemPercent) {}
    public record Entry(Long id, int change, int balanceAfter, String reason, String orderCode, LocalDateTime createdAt) {}
    public record EntryPage(List<Entry> items, int page, int totalPages) {}

    /** Awards points for a paid online order. Safe to call more than once for the same order. */
    public int earnFromOrder(Order order) {
        User customer = order.getCustomer();
        if (customer == null || order.getId() == null || order.getPaymentStatus() != PaymentStatus.PAID) return 0;
        BigDecimal paid = order.getFinalAmount();
        if (paid == null || paid.signum() <= 0) return 0;
        if (history.existsByOrderIdAndReason(order.getId(), EARN_FROM_ORDER)) return 0;

        // Re-read under a row lock so concurrent payments for the same customer cannot lose points.
        entityManager.refresh(customer, LockModeType.PESSIMISTIC_WRITE);
        List<MembershipTier> active = tiers.findByIsActiveTrueOrderByMinPointsRequiredAsc();
        long lifetimeBefore = history.lifetimeEarned(customer.getId());
        MembershipTier current = tierFor(active, lifetimeBefore);
        int points = points(paid, current);
        if (points <= 0) return 0;

        int balance = (customer.getCurrentPoints() == null ? 0 : customer.getCurrentPoints()) + points;
        customer.setCurrentPoints(balance);
        record(customer, order, points, balance, EARN_FROM_ORDER);

        MembershipTier reached = tierFor(active, lifetimeBefore + points);
        customer.setTier(reached);
        boolean upgraded = reached != null && (current == null || !reached.getId().equals(current.getId()));
        messages.pointsEarned(customer, order, points, balance, upgraded ? reached.getTierName() : null);
        return points;
    }

    /**
     * Prices a redemption on top of a voucher-discounted quote. With {@code lock}, the customer row is locked so
     * the balance checked here is the one {@link #redeem} will deduct from in the same transaction.
     */
    public Quote applyPoints(User customer, Quote quote, int requested, boolean lock) {
        if (requested <= 0) return quote;
        if (lock) entityManager.refresh(customer, LockModeType.PESSIMISTIC_WRITE);
        if (requested < MIN_REDEEM_POINTS) throw conflict("Cần dùng tối thiểu " + MIN_REDEEM_POINTS + " điểm");
        int balance = customer.getCurrentPoints() == null ? 0 : customer.getCurrentPoints();
        if (requested > balance) throw conflict("Bạn chỉ còn " + balance + " điểm");
        int max = maxRedeemable(quote.total());
        if (requested > max) {
            throw conflict(max < MIN_REDEEM_POINTS ? "Đơn này chưa đủ giá trị để dùng điểm"
                    : "Đơn này dùng tối đa " + max + " điểm (" + MAX_REDEEM_PERCENT + "% giá trị đơn)");
        }
        return quote.withPoints(requested, BigDecimal.valueOf((long) requested * POINT_VALUE_VND));
    }

    /** Deducts the points priced by {@link #applyPoints} once the order row exists. */
    public void redeem(Order order) {
        int points = order.getPointsUsed() == null ? 0 : order.getPointsUsed();
        if (points <= 0 || order.getCustomer() == null || order.getId() == null) return;
        if (history.existsByOrderIdAndReason(order.getId(), REDEEM_DISCOUNT)) return;
        User customer = order.getCustomer();
        int balance = (customer.getCurrentPoints() == null ? 0 : customer.getCurrentPoints()) - points;
        if (balance < 0) throw conflict("Số điểm không còn đủ. Vui lòng kiểm tra lại");
        customer.setCurrentPoints(balance);
        record(customer, order, -points, balance, REDEEM_DISCOUNT);
    }

    /** Gives redeemed points back for an order that will never be paid, or was refunded. Safe to call more than once. */
    public void refund(Order order) {
        int points = order.getPointsUsed() == null ? 0 : order.getPointsUsed();
        if (points <= 0 || order.getCustomer() == null || order.getId() == null) return;
        if (order.getPaymentStatus() == PaymentStatus.PAID) return;
        if (!history.existsByOrderIdAndReason(order.getId(), REDEEM_DISCOUNT)
                || history.existsByOrderIdAndReason(order.getId(), REFUND_REDEEM)) return;
        User customer = order.getCustomer();
        entityManager.refresh(customer, LockModeType.PESSIMISTIC_WRITE);
        int balance = (customer.getCurrentPoints() == null ? 0 : customer.getCurrentPoints()) + points;
        customer.setCurrentPoints(balance);
        record(customer, order, points, balance, REFUND_REDEEM);
    }

    /**
     * Takes back the points a refunded order earned, never below a zero balance (they may already be spent), and
     * re-ranks the customer without that order. Returns the points taken. Safe to call more than once.
     */
    public int revokeEarned(Order order) {
        User customer = order.getCustomer();
        if (customer == null || order.getId() == null || order.getPaymentStatus() == PaymentStatus.PAID) return 0;
        long earned = history.sumByOrderIdAndReason(order.getId(), EARN_FROM_ORDER);
        if (earned <= 0 || history.existsByOrderIdAndReason(order.getId(), REVOKE_EARN)) return 0;
        // Write out the points just given back for the same order before re-reading the row under lock.
        entityManager.flush();
        entityManager.refresh(customer, LockModeType.PESSIMISTIC_WRITE);
        int current = customer.getCurrentPoints() == null ? 0 : customer.getCurrentPoints();
        int taken = (int) Math.min(earned, current);
        customer.setCurrentPoints(current - taken);
        // Recorded even when nothing could be taken: it is what removes the order from the lifetime total.
        record(customer, order, -taken, current - taken, REVOKE_EARN);
        history.flush();
        customer.setTier(tierFor(tiers.findByIsActiveTrueOrderByMinPointsRequiredAsc(), history.lifetimeEarned(customer.getId())));
        return taken;
    }

    static int maxRedeemable(BigDecimal amount) {
        if (amount == null || amount.signum() <= 0) return 0;
        return amount.multiply(BigDecimal.valueOf(MAX_REDEEM_PERCENT))
                .divide(BigDecimal.valueOf(100L * POINT_VALUE_VND), 0, RoundingMode.DOWN).intValueExact();
    }

    private void record(User customer, Order order, int change, int balance, String reason) {
        PointHistory entry = new PointHistory();
        entry.setUser(customer);
        entry.setOrder(order);
        entry.setPointsChange(change);
        entry.setBalanceAfter(balance);
        entry.setReason(reason);
        history.save(entry);
    }

    private static ResponseStatusException conflict(String message) {
        return new ResponseStatusException(HttpStatus.CONFLICT, message);
    }

    @Transactional(readOnly = true)
    public Summary summary(String email) {
        User user = customer(email);
        List<MembershipTier> active = tiers.findByIsActiveTrueOrderByMinPointsRequiredAsc();
        long lifetime = history.lifetimeEarned(user.getId());
        MembershipTier current = tierFor(active, lifetime);
        MembershipTier next = active.stream().filter(t -> t.getMinPointsRequired() > lifetime).findFirst().orElse(null);
        return new Summary(user.getCurrentPoints() == null ? 0 : user.getCurrentPoints(), lifetime,
                view(current), view(next), next == null ? 0 : next.getMinPointsRequired() - lifetime,
                VND_PER_POINT, active.stream().map(LoyaltyService::view).toList(),
                POINT_VALUE_VND, MIN_REDEEM_POINTS, MAX_REDEEM_PERCENT);
    }

    @Transactional(readOnly = true)
    public EntryPage history(String email, int page) {
        User user = customer(email);
        var result = history.findHistory(user.getId(), PageRequest.of(Math.max(page, 0), PAGE_SIZE));
        return new EntryPage(result.map(h -> new Entry(h.getId(), h.getPointsChange(), h.getBalanceAfter(), h.getReason(),
                h.getOrder() == null ? null : h.getOrder().getOrderCode(), h.getCreatedAt())).getContent(),
                result.getNumber(), result.getTotalPages());
    }

    static int points(BigDecimal paid, MembershipTier tier) {
        BigDecimal rate = tier == null || tier.getPointsEarnRate() == null ? BigDecimal.ONE : tier.getPointsEarnRate();
        return paid.multiply(rate).divide(BigDecimal.valueOf(VND_PER_POINT), 0, RoundingMode.DOWN).intValueExact();
    }

    static MembershipTier tierFor(List<MembershipTier> active, long lifetime) {
        MembershipTier match = null;
        for (MembershipTier tier : active) {
            if (tier.getMinPointsRequired() <= lifetime) match = tier;
        }
        return match;
    }

    private static TierView view(MembershipTier tier) {
        return tier == null ? null : new TierView(tier.getTierName(), tier.getMinPointsRequired(), tier.getPointsEarnRate());
    }

    private User customer(String email) {
        return users.findByEmailIgnoreCase(email)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Không tìm thấy tài khoản"));
    }
}
