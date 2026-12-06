package com.example.bbcinema.service;

import com.example.bbcinema.dto.BookingDtos.ProductLine;
import com.example.bbcinema.enums.FnbStatus;
import com.example.bbcinema.enums.OrderChannel;
import com.example.bbcinema.enums.PaymentStatus;
import com.example.bbcinema.model.booking.BookingSession;
import com.example.bbcinema.model.booking.Order;
import com.example.bbcinema.model.booking.Payment;
import com.example.bbcinema.model.booking.Refund;
import com.example.bbcinema.model.booking.Ticket;
import com.example.bbcinema.model.management.AuditLog;
import com.example.bbcinema.model.movie.Showtime;
import com.example.bbcinema.model.user.User;
import com.example.bbcinema.repository.*;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.persistence.EntityManager;
import jakarta.persistence.LockModeType;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.math.BigDecimal;
import java.text.NumberFormat;
import java.time.Clock;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.*;

/**
 * Refunds paid orders: a customer cancelling online (on {@link RefundPolicy} terms), a manager settling a complaint
 * (in full) and a showtime the cinema cancels (every order in full). A refund voids the tickets so the seats can be
 * sold again, returns the voucher use, the redeemed points and, unless they were handed over, the products, takes back
 * the earned points, records a negative payment and tells the customer.
 */
@Service
@Transactional
public class RefundService {
    public enum Kind { CUSTOMER_CANCEL, SHOWTIME_CANCELLED, MANAGER }

    public record RefundView(Kind kind, int percent, BigDecimal amount, BigDecimal fee, String paymentMethod,
                             String reason, String requestedBy, LocalDateTime createdAt) {}
    /** What a manager sees when looking up an order to refund. */
    public record RefundCase(String orderCode, OrderChannel channel, PaymentStatus status, String customer,
                             String contact, String film, String room, LocalDateTime start, String showtimeStatus,
                             List<String> seats, List<ProductLine> products, BigDecimal total, String paymentMethod,
                             LocalDateTime paidAt, long checkedIn, FnbStatus fnbStatus, RefundView refund,
                             boolean refundable, String blockedReason) {}

    private static final DateTimeFormatter WHEN = DateTimeFormatter.ofPattern("HH:mm dd/MM/yyyy");

    private final EntityManager em;
    private final UserRepository users;
    private final OrderRepository orders;
    private final TicketRepository tickets;
    private final PaymentRepository payments;
    private final RefundRepository refunds;
    private final BookingSessionRepository sessions;
    private final SeatHoldRepository holds;
    private final AuditoriumRepository auditoriums;
    private final ShowtimeRepository showtimes;
    private final CustomerCart cart;
    private final LoyaltyService loyalty;
    private final CustomerMessages messages;
    private final BookingService bookings;
    private final ObjectMapper json;
    private final Clock clock;

    public RefundService(EntityManager em, UserRepository users, OrderRepository orders, TicketRepository tickets,
                         PaymentRepository payments, RefundRepository refunds, BookingSessionRepository sessions,
                         SeatHoldRepository holds, AuditoriumRepository auditoriums, ShowtimeRepository showtimes,
                         CustomerCart cart, LoyaltyService loyalty, CustomerMessages messages, BookingService bookings,
                         ObjectMapper json, Clock clock) {
        this.em = em;
        this.users = users;
        this.orders = orders;
        this.tickets = tickets;
        this.payments = payments;
        this.refunds = refunds;
        this.sessions = sessions;
        this.holds = holds;
        this.auditoriums = auditoriums;
        this.showtimes = showtimes;
        this.cart = cart;
        this.loyalty = loyalty;
        this.messages = messages;
        this.bookings = bookings;
        this.json = json;
        this.clock = clock;
    }

    /** A customer cancels their own online booking. */
    public Refund cancelByCustomer(String email, String code) {
        User customer = users.findByEmailIgnoreCase(email).orElseThrow(() -> missing("Không tìm thấy đơn của bạn"));
        UUID sessionId = sessions.findCustomerOrderId(customer.getId(), code).orElseThrow(() -> missing("Không tìm thấy đơn của bạn"));
        Long showtimeId = sessions.findShowtimeId(sessionId).orElseThrow(() -> missing("Không tìm thấy đơn của bạn"));
        Showtime showtime = lockShowtime(showtimeId);
        BookingSession session = sessions.findById(sessionId).orElseThrow(() -> missing("Không tìm thấy đơn của bạn"));
        Order order = lock(session.getOrder());
        List<Ticket> issued = tickets.lockByOrderId(order.getId());
        LocalDateTime now = LocalDateTime.now(clock);
        var quote = RefundPolicy.quote(order, showtime, issued.stream().anyMatch(t -> t.getCheckedInAt() != null), now);
        if (!quote.allowed()) throw conflict(quote.blockedReason());
        return refund(order, showtime, issued, Kind.CUSTOMER_CANCEL, quote.percent(), "Khách hủy vé online", customer, now);
    }

    @Transactional(readOnly = true)
    public RefundCase managerOrder(String email, String code) {
        Scope scope = manager(email);
        Order order = managedOrder(scope, code);
        return view(order, showtimeOf(order));
    }

    /** A manager refunds an order of their cinema in full, for example after a complaint. */
    public RefundCase refundByManager(String email, String code, String reason) {
        Scope scope = manager(email);
        Order order = managedOrder(scope, code);
        Showtime showtime = showtimeOf(order);
        if (showtime != null) showtime = lockShowtime(showtime.getId());
        order = lock(order);
        if (order.getPaymentStatus() == PaymentStatus.REFUNDED) throw conflict("Đơn đã được hoàn tiền");
        if (order.getPaymentStatus() != PaymentStatus.PAID) throw conflict("Chỉ hoàn tiền đơn đã thanh toán");
        Refund refund = refund(order, showtime, tickets.lockByOrderId(order.getId()), Kind.MANAGER, 100, reason.trim(),
                scope.actor(), LocalDateTime.now(clock));
        audit(scope, order, refund);
        return view(order, showtime);
    }

    /**
     * The showtime has just been set to CANCELLED (its room and row are locked by the caller): refunds every paid
     * order in full and ends the bookings still waiting for payment. Returns how many orders were refunded.
     */
    public int showtimeCancelled(Showtime showtime) {
        LocalDateTime now = LocalDateTime.now(clock);
        int refunded = 0;
        for (Long orderId : tickets.findOrderIdsByShowtimeId(showtime.getId())) {
            Order order = em.find(Order.class, orderId, LockModeType.PESSIMISTIC_WRITE);
            em.refresh(order);
            if (order.getPaymentStatus() != PaymentStatus.PAID) continue;
            refund(order, showtime, tickets.lockByOrderId(orderId), Kind.SHOWTIME_CANCELLED, 100,
                    "Rạp hủy suất chiếu", null, now);
            refunded++;
        }
        bookings.expireShowtime(showtime.getId());
        return refunded;
    }

    private Refund refund(Order order, Showtime showtime, List<Ticket> issued, Kind kind, int percent, String reason,
                          User actor, LocalDateTime now) {
        BigDecimal paid = order.getFinalAmount() == null ? BigDecimal.ZERO : order.getFinalAmount();
        BigDecimal amount = RefundPolicy.share(paid, percent);
        String method = payments.findByOrderIdOrderById(order.getId()).stream()
                .filter(p -> "SUCCESS".equals(p.getStatus())).map(Payment::getPaymentMethod).findFirst().orElse("UNKNOWN");

        Refund refund = new Refund();
        refund.setOrder(order);
        refund.setKind(kind.name());
        refund.setPercent(percent);
        refund.setAmount(amount);
        refund.setFee(paid.subtract(amount));
        refund.setPaymentMethod(method);
        refund.setReason(reason);
        refund.setRequestedBy(actor);
        refund.setCreatedAt(now);
        refund.setDetailsJson(details(showtime, issued));
        refunds.save(refund);

        // The tickets go so the seats can be sold again; the refund keeps what they were.
        if (!issued.isEmpty()) {
            tickets.deleteAll(issued);
            tickets.flush();
        }
        boolean handedOver = order.getFnbFulfillmentStatus() == FnbStatus.SERVED;
        cart.release(order, !handedOver);
        if (order.getFnbFulfillmentStatus() == FnbStatus.UNCLAIMED) order.setFnbFulfillmentStatus(FnbStatus.NONE);
        order.setPaymentStatus(PaymentStatus.REFUNDED);
        if (order.getShift() != null && order.getShift().getClosedAt() == null && order.getShift().getTotalPosRevenue() != null) {
            order.getShift().setTotalPosRevenue(order.getShift().getTotalPosRevenue().subtract(paid).max(BigDecimal.ZERO));
        }
        if (amount.signum() > 0) {
            Payment back = new Payment();
            back.setOrder(order);
            back.setTransactionRef("RF-" + order.getOrderCode());
            back.setPaymentMethod(method);
            back.setAmount(amount.negate());
            back.setStatus("REFUNDED");
            back.setPaidAt(now);
            payments.save(back);
        }
        loyalty.refund(order);
        int revoked = loyalty.revokeEarned(order);
        notifyCustomer(order, showtime, kind, refund, revoked);
        return refund;
    }

    private void notifyCustomer(Order order, Showtime showtime, Kind kind, Refund refund, int revoked) {
        String film = showtime == null ? "bắp nước" : showtime.getMovie().getTitle() + " lúc " + WHEN.format(showtime.getStartTime());
        String title = switch (kind) {
            case CUSTOMER_CANCEL -> "Đã hủy vé và hoàn tiền";
            case SHOWTIME_CANCELLED -> "Suất chiếu bị hủy – BB Cinema đã hoàn tiền";
            case MANAGER -> "BB Cinema đã hoàn tiền đơn của bạn";
        };
        var body = new StringBuilder(switch (kind) {
            case CUSTOMER_CANCEL -> "Bạn đã hủy vé " + film + ".";
            case SHOWTIME_CANCELLED -> "Rất tiếc, suất " + film + " tại " + order.getCinema().getCinemaName() + " đã bị hủy.";
            case MANAGER -> "Rạp đã hoàn tiền đơn " + film + ". Lý do: " + refund.getReason();
        });
        body.append("\nSố tiền hoàn: ").append(money(refund.getAmount())).append(" (").append(refund.getPercent()).append("%), ")
                .append("CASH_AT_COUNTER".equals(refund.getPaymentMethod())
                        ? "vui lòng nhận lại tiền mặt tại quầy vé của rạp." : "hoàn về phương thức thanh toán ban đầu.");
        if (refund.getFee().signum() > 0) body.append("\nPhí hủy: ").append(money(refund.getFee())).append('.');
        int pointsUsed = order.getPointsUsed() == null ? 0 : order.getPointsUsed();
        if (pointsUsed > 0) body.append("\nĐã trả lại ").append(pointsUsed).append(" điểm bạn dùng cho đơn.");
        if (revoked > 0) body.append("\nĐã thu hồi ").append(revoked).append(" điểm được cộng từ đơn.");
        messages.orderRefunded(order, title, body.toString());
    }

    private RefundCase view(Order order, Showtime showtime) {
        List<Ticket> issued = order.getPaymentStatus() == PaymentStatus.PAID ? tickets.findByOrderIdOrderById(order.getId()) : List.of();
        Refund refund = refunds.findByOrderId(order.getId()).orElse(null);
        List<String> seats = !issued.isEmpty()
                ? issued.stream().map(t -> t.getSeat().getRowLabel() + t.getSeat().getColNumber()).toList()
                : holds.findByOrderIdOrderById(order.getId()).stream().map(h -> h.getSeat().getRowLabel() + h.getSeat().getColNumber()).toList();
        Payment paid = payments.findByOrderIdOrderById(order.getId()).stream().filter(p -> "SUCCESS".equals(p.getStatus())).findFirst().orElse(null);
        String blocked = switch (order.getPaymentStatus()) {
            case PAID -> null;
            case REFUNDED -> "Đơn đã được hoàn tiền";
            default -> "Đơn chưa thanh toán nên không có tiền để hoàn";
        };
        String customer = order.getRecipientName() != null ? order.getRecipientName()
                : order.getCustomer() != null ? order.getCustomer().getFullName() : "Khách tại quầy";
        String contact = order.getRecipientPhone() != null ? order.getRecipientPhone()
                : order.getRecipientEmail() != null ? order.getRecipientEmail()
                : order.getCustomer() != null ? order.getCustomer().getEmail() : null;
        return new RefundCase(order.getOrderCode(), order.getOrderChannel(), order.getPaymentStatus(), customer, contact,
                showtime == null ? null : showtime.getMovie().getTitle(),
                showtime == null ? null : showtime.getAuditorium().getName(),
                showtime == null ? null : showtime.getStartTime(),
                showtime == null ? null : showtime.getStatus().name(), seats, cart.lines(order), order.getFinalAmount(),
                paid == null ? null : paid.getPaymentMethod(), paid == null ? null : paid.getPaidAt(),
                issued.stream().filter(t -> t.getCheckedInAt() != null).count(), order.getFnbFulfillmentStatus(),
                refund == null ? null : new RefundView(Kind.valueOf(refund.getKind()), refund.getPercent(), refund.getAmount(),
                        refund.getFee(), refund.getPaymentMethod(), refund.getReason(),
                        refund.getRequestedBy() == null ? null : refund.getRequestedBy().getFullName(), refund.getCreatedAt()),
                blocked == null, blocked);
    }

    private String details(Showtime showtime, List<Ticket> issued) {
        var details = new LinkedHashMap<String, Object>();
        if (showtime != null) {
            details.put("showtimeId", showtime.getId());
            details.put("film", showtime.getMovie().getTitle());
            details.put("start", showtime.getStartTime().toString());
        }
        details.put("tickets", issued.stream().map(t -> {
            var ticket = new LinkedHashMap<String, Object>();
            ticket.put("code", t.getTicketCode());
            ticket.put("seat", t.getSeat().getRowLabel() + t.getSeat().getColNumber());
            ticket.put("price", t.getPrice());
            ticket.put("checkedInAt", t.getCheckedInAt() == null ? null : t.getCheckedInAt().toString());
            return ticket;
        }).toList());
        try { return json.writeValueAsString(details); }
        catch (com.fasterxml.jackson.core.JsonProcessingException error) { throw new IllegalStateException("Không lưu được chi tiết hoàn tiền", error); }
    }

    private void audit(Scope scope, Order order, Refund refund) {
        var log = new AuditLog();
        log.setActorUser(scope.actor());
        log.setCinema(scope.actor().getAssignedCinema());
        log.setAction("REFUND_ORDER");
        log.setEntityName("Order");
        log.setEntityId(order.getId());
        var detail = new LinkedHashMap<String, Object>();
        detail.put("order", order.getOrderCode());
        detail.put("amount", refund.getAmount());
        detail.put("reason", refund.getReason());
        try { log.setNewValueJson(json.writeValueAsString(detail)); }
        catch (com.fasterxml.jackson.core.JsonProcessingException error) { throw new IllegalStateException(error); }
        em.persist(log);
    }

    private record Scope(User actor, Long cinemaId) {}

    private Scope manager(String email) {
        User user = users.findByEmailIgnoreCase(email).orElseThrow(() -> forbidden("Tài khoản không có quyền thực hiện"));
        return new Scope(user, StaffScope.require(user, "MANAGER").getId());
    }

    private Order managedOrder(Scope scope, String code) {
        Order order = orders.findByOrderCode(code == null ? "" : code.trim())
                .filter(o -> o.getCinema() != null && scope.cinemaId().equals(o.getCinema().getId()))
                .orElseThrow(() -> missing("Không tìm thấy đơn tại rạp"));
        return order;
    }

    private Showtime showtimeOf(Order order) {
        return sessions.findByOrderId(order.getId()).stream().map(BookingSession::getShowtime).findFirst().orElse(null);
    }

    /** Room, then showtime: the lock order every booking and schedule change uses. */
    private Showtime lockShowtime(Long id) {
        Long roomId = showtimes.findAuditoriumIdById(id).orElseThrow(() -> missing("Không tìm thấy suất chiếu"));
        auditoriums.findByIdForUpdate(roomId).orElseThrow(() -> missing("Không tìm thấy phòng chiếu"));
        return showtimes.findByIdForUpdate(id).orElseThrow(() -> missing("Không tìm thấy suất chiếu"));
    }

    private Order lock(Order order) {
        em.refresh(order, LockModeType.PESSIMISTIC_WRITE);
        return order;
    }

    private static String money(BigDecimal amount) {
        return NumberFormat.getIntegerInstance(Locale.forLanguageTag("vi-VN")).format(amount) + " đ";
    }

    private static ResponseStatusException missing(String message) { return new ResponseStatusException(HttpStatus.NOT_FOUND, message); }
    private static ResponseStatusException conflict(String message) { return new ResponseStatusException(HttpStatus.CONFLICT, message); }
    private static ResponseStatusException forbidden(String message) { return new ResponseStatusException(HttpStatus.FORBIDDEN, message); }
}
