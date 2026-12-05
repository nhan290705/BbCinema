package com.example.bbcinema.service;

import com.example.bbcinema.dto.BookingDtos.*;
import com.example.bbcinema.enums.*;
import com.example.bbcinema.model.booking.BookingSession;
import com.example.bbcinema.model.booking.Order;
import com.example.bbcinema.model.booking.Payment;
import com.example.bbcinema.model.booking.Ticket;
import com.example.bbcinema.model.booking.SeatHold;
import com.example.bbcinema.model.cinema.Seat;
import com.example.bbcinema.model.movie.Showtime;
import com.example.bbcinema.model.user.User;
import com.example.bbcinema.repository.*;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.math.BigDecimal;
import java.net.DatagramSocket;
import java.net.InetAddress;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.*;
import java.util.*;

@Service
@Transactional(noRollbackFor = ResponseStatusException.class)
public class BookingService {
    public static final Duration SESSION_DURATION = Duration.ofMinutes(10);
    public static final Duration HOLD_DURATION = Duration.ofMinutes(5);
    public static final List<BookingSessionStatus> LIVE_STATUSES =
            List.of(BookingSessionStatus.ACTIVE, BookingSessionStatus.CHECKOUT);

    private final BookingSessionRepository sessions;
    private final ShowtimeRepository showtimes;
    private final AuditoriumRepository auditoriums;
    private final SeatRepository seats;
    private final SeatHoldRepository holds;
    private final TicketRepository tickets;
    private final ShowtimePriceRepository prices;
    private final UserRepository users;
    private final OrderRepository orders;
    private final Clock clock;
    private final PaymentRepository payments;
    private final CustomerCart cart;
    private final CustomerMessages messages;
    private final LoyaltyService loyalty;

    @jakarta.persistence.PersistenceContext
    private jakarta.persistence.EntityManager entityManager;

    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private RefundRepository refunds;

    @Value("${bbcinema.payment-demo.enabled:${bbcinema.demo-data.enabled:true}}")
    private boolean demoPaymentEnabled = true;

    @Value("${BBCINEMA_DEMO_PAYMENT_ORIGIN:}")
    private String configuredDemoOrigin = "";

    @Value("${server.port:8080}")
    private int serverPort = 8080;

    public BookingService(BookingSessionRepository sessions, ShowtimeRepository showtimes,
                          AuditoriumRepository auditoriums, SeatRepository seats, SeatHoldRepository holds,
                          TicketRepository tickets, ShowtimePriceRepository prices, UserRepository users,
                          OrderRepository orders, Clock clock, PaymentRepository payments,
                          CustomerCart cart, CustomerMessages messages, LoyaltyService loyalty) {
        this.sessions = sessions;
        this.showtimes = showtimes;
        this.auditoriums = auditoriums;
        this.seats = seats;
        this.holds = holds;
        this.tickets = tickets;
        this.prices = prices;
        this.users = users;
        this.orders = orders;
        this.clock = clock;
        this.payments = payments;
        this.cart = cart;
        this.messages = messages;
        this.loyalty = loyalty;
    }

    @Transactional(readOnly = true)
    public SeatMapResponse getSeatMap(Long showtimeId, String email) {
        User user = user(email);
        Showtime showtime = showtimes.findById(positive(showtimeId))
                .orElseThrow(() -> missing("Không tìm thấy suất chiếu"));
        LocalDateTime now = LocalDateTime.now(clock);
        requireBookable(showtime, now);
        return seatMap(showtime, user.getId(), now, holding(showtimeId));
    }

    public SessionResponse startSession(Long showtimeId, String email) {
        User user = user(email);
        Showtime showtime = lockShowtime(showtimeId);
        StaffScope.checkIfStaff(user, showtime);
        LocalDateTime now = LocalDateTime.now(clock);
        List<SeatHold> current = cleanup(showtime, now);
        requireBookable(showtime, now);
        Optional<BookingSession> existing = sessions
                .findFirstByShowtimeIdAndUserIdAndStatusInOrderByStartedAtDesc(showtimeId, user.getId(), LIVE_STATUSES);
        if (existing.isPresent()) return response(existing.get(), now, current);

        BookingSession session = new BookingSession();
        session.setUser(user);
        session.setShowtime(showtime);
        session.setStartedAt(now);
        session.setExpiresAt(earlier(now.plus(SESSION_DURATION), showtime.getStartTime()));
        session = sessions.save(session);
        return response(session, now, current);
    }

    public SessionResponse getSession(UUID sessionId, String email) {
        Context ctx = ownedSession(sessionId, email);
        ensureDemoToken(ctx.session());
        return response(ctx.session(), ctx.now(), ctx.holds());
    }

    public SessionResponse selectSeats(UUID sessionId, SelectSeatsRequest body, String email) {
        Context ctx = ownedSession(sessionId, email);
        BookingSession session = ctx.session();
        requireSelecting(session);
        requireBookable(session.getShowtime(), ctx.now());
        List<Seat> selected = validateSelection(session, body.seatIds(), ctx.now(), ctx.holds());
        List<SeatHold> previous = selectedHolds(session, ctx.now(), ctx.holds());
        LocalDateTime deadline = previous.stream().map(SeatHold::getExpiresAt).min(Comparator.naturalOrder())
                .orElse(earlier(ctx.now().plus(HOLD_DURATION), session.getExpiresAt()));
        Map<Long, SeatHold> previousBySeat = new HashMap<>();
        previous.forEach(h -> previousBySeat.put(h.getSeat().getId(), h));
        Set<Long> nextIds = new HashSet<>(body.seatIds());

        // All validation precedes replacement so a conflict leaves the old selection intact.
        previous.stream().filter(h -> !nextIds.contains(h.getSeat().getId()))
                .forEach(h -> h.setStatus(HoldStatus.EXPIRED_RELEASED));
        holds.flush();
        for (Seat seat : selected) {
            if (previousBySeat.containsKey(seat.getId())) continue;
            SeatHold hold = new SeatHold();
            hold.setShowtime(session.getShowtime());
            hold.setBookingSession(session);
            hold.setUser(session.getUser());
            hold.setSeat(seat);
            hold.setHeldAt(ctx.now());
            hold.setExpiresAt(deadline);
            ctx.holds().add(holds.save(hold));
        }
        return response(session, ctx.now(), ctx.holds());
    }

    public SessionResponse releaseSeats(UUID sessionId, String email) {
        Context ctx = ownedSession(sessionId, email);
        requireSelecting(ctx.session());
        release(ctx.session(), ctx.holds());
        return response(ctx.session(), ctx.now(), ctx.holds());
    }

    public SessionResponse checkout(UUID sessionId, String email) {
        return checkout(sessionId, email, null);
    }

    public SessionResponse checkout(UUID sessionId, String email, CheckoutInput input) {
        return checkout(ownedSession(sessionId, email), input, null, false);
    }

    @Transactional
    public SessionResponse counterCheckout(UUID id, String email, Recipient recipient, CartInput input, BigDecimal cash) {
        Context context = ownedSession(id, email);
        StaffScope.require(context.session().getUser(), "STAFF");
        var order = context.session().getOrder();
        if (order != null && order.getOrderChannel() == OrderChannel.POS_COUNTER && paid(context.session())) {
            return response(context.session(), context.now(), context.holds());
        }
        var checkout = recipient == null ? null : new CheckoutInput(recipient, input);
        return checkout(context, checkout, new CounterCharge(input, cash, false), true);
    }

    public SessionResponse counterQrCheckout(UUID id, String email, Recipient recipient, CartInput input, BigDecimal amount) {
        if (!demoPaymentEnabled) throw conflict("QR thanh toán mô phỏng đang tắt");
        Context context = ownedSession(id, email);
        StaffScope.require(context.session().getUser(), "STAFF");
        var checkout = recipient == null ? null : new CheckoutInput(recipient, input);
        return checkout(context, checkout, new CounterCharge(input, amount, true), true);
    }

    private record CounterCharge(CartInput cart, BigDecimal amount, boolean qr) {}

    private SessionResponse checkout(Context ctx, CheckoutInput input, CounterCharge charge, boolean counter) {
        BookingSession session = ctx.session();
        if (session.getStatus() == BookingSessionStatus.CHECKOUT) {
            if (counter) throw conflict("Phiên này đã có đơn");
            ensureDemoToken(session);
            return response(session, ctx.now(), ctx.holds());
        }
        requireSelecting(session);
        requireBookable(session.getShowtime(), ctx.now());
        List<SeatHold> selected = selectedHolds(session, ctx.now(), ctx.holds());
        if (selected.isEmpty()) throw gone("Chưa chọn ghế hoặc thời gian giữ ghế đã hết. Vui lòng chọn ghế lại");
        List<Seat> valid = validateSelection(session, selected.stream().map(h -> h.getSeat().getId()).toList(),
                ctx.now(), ctx.holds());
        BigDecimal total = subtotal(valid, priceMap(session.getShowtime().getId()));
        LocalDateTime deadline = selected.stream().map(SeatHold::getExpiresAt).min(Comparator.naturalOrder()).orElseThrow();
        Order order = new Order();
        order.setOrderCode("BB-" + UUID.randomUUID().toString().replace("-", "").toUpperCase(Locale.ROOT));
        if (counter) {
            order.setStaff(session.getUser());
            order.setShift(findActiveShift(session.getUser(), ctx.now()));
        } else {
            order.setCustomer(session.getUser());
        }
        order.setCinema(session.getShowtime().getAuditorium().getCinema());
        order.setOrderChannel(counter ? OrderChannel.POS_COUNTER : OrderChannel.ONLINE_APP);
        order.setTicketSubtotal(total);
        order.setFinalAmount(total);
        Recipient recipient = input != null ? input.recipient() : counter
                ? new Recipient("Khách tại quầy", null, null)
                : new Recipient(session.getUser().getFullName(), session.getUser().getEmail(), session.getUser().getPhone());
        order.setRecipientName(recipient.fullName().trim());
        order.setRecipientEmail(recipient.email() == null ? null : recipient.email().trim());
        order.setRecipientPhone(recipient.phone() == null ? null : recipient.phone().trim());
        CartInput cartInput = counter ? charge.cart() : input == null ? null : input.cart();
        CustomerCart.Selection selection = cartInput == null ? null
                : cart.price(order.getCinema().getId(), cartInput, total, ctx.now(), true);
        int points = cartInput == null ? 0 : cartInput.requestedPoints();
        if (counter && points > 0) throw conflict("Chỉ dùng điểm thành viên khi đặt vé online");
        if (selection != null) {
            Quote priced = loyalty.applyPoints(session.getUser(), selection.quote(), points, true);
            order.setPromotion(selection.promotion());
            order.setProductSubtotal(priced.comboSubtotal());
            order.setDiscountAmount(priced.discount());
            order.setPointsUsed(priced.pointsUsed());
            order.setPointsDiscountAmount(priced.pointsDiscount());
            order.setFinalAmount(priced.total());
            if (!priced.products().isEmpty()) order.setFnbFulfillmentStatus(FnbStatus.UNCLAIMED);
        }
        order.setExpiresAt(deadline);
        if (counter && charge.amount().compareTo(order.getFinalAmount()) != 0) {
            throw conflict("Số tiền ghi nhận không khớp tổng đơn hiện tại. Vui lòng xem lại giá");
        }
        if (counter && charge.qr()) order.setDemoPaymentToken(UUID.randomUUID());
        if (!counter && demoPaymentEnabled) order.setDemoPaymentToken(UUID.randomUUID());
        order = orders.save(order);
        if (selection != null) cart.reserve(order, selection);
        loyalty.redeem(order);
        session.setOrder(order);
        session.setStatus(BookingSessionStatus.CHECKOUT);
        for (SeatHold hold : selected) hold.setOrder(order);
        if (counter && !charge.qr()) {
            issueTickets(order, session.getShowtime(), selected, priceMap(session.getShowtime().getId()), ctx.now(), false);
            if (order.getShift() != null) {
                addShiftRevenue(order.getShift(), order.getFinalAmount());
            }
        }
        return response(session, ctx.now(), ctx.holds());
    }

    private com.example.bbcinema.model.management.StaffShift findActiveShift(User user, LocalDateTime now) {
        return entityManager.createQuery("""
                from StaffShift s where s.staff.id = :staff and s.cinema.id = :cinema
                    and s.status = :status and s.actualStart is not null and s.actualStart <= :now and s.closedAt is null
                order by s.actualStart desc
                """, com.example.bbcinema.model.management.StaffShift.class)
                .setParameter("staff", user.getId()).setParameter("cinema", user.getAssignedCinema().getId())
                .setParameter("now", now).setParameter("status", ShiftStatus.IN_PROGRESS)
                .setLockMode(jakarta.persistence.LockModeType.PESSIMISTIC_WRITE)
                .setMaxResults(1).getResultList().stream().findFirst()
                .orElseThrow(() -> conflict("Xác nhận bắt đầu ca trước khi bán vé hoặc dịch vụ tại quầy"));
    }

    private static void addShiftRevenue(com.example.bbcinema.model.management.StaffShift shift, BigDecimal amount) {
        BigDecimal current = shift.getTotalPosRevenue() == null ? BigDecimal.ZERO : shift.getTotalPosRevenue();
        shift.setTotalPosRevenue(current.add(amount));
    }

    private void ensureDemoToken(BookingSession session) {
        Order order = session.getOrder();
        if (demoPaymentEnabled && order != null && order.getOrderChannel() == OrderChannel.ONLINE_APP && order.getPaymentStatus() == PaymentStatus.PENDING
                && order.getDemoPaymentToken() == null) {
            order.setDemoPaymentToken(UUID.randomUUID());
        }
    }

    @Transactional(readOnly = true)
    public DemoPaymentView demoPayment(UUID token) {
        Order order = orders.findByDemoPaymentToken(token)
                .orElseThrow(() -> missing("Không tìm thấy mã thanh toán"));
        return demoView(order, LocalDateTime.now(clock));
    }

    public DemoPaymentView confirmDemoPayment(UUID token) {
        Optional<UUID> counterSession = sessions.findDemoSessionId(token);
        if (counterSession.isEmpty()) return confirmCounterProductQr(token);
        UUID sessionId = demoSessionId(token);
        Long showtimeId = sessions.findShowtimeId(sessionId)
                .orElseThrow(() -> missing("Không tìm thấy mã thanh toán"));
        Showtime showtime = lockShowtime(showtimeId);
        BookingSession session = sessions.findById(sessionId)
                .orElseThrow(() -> missing("Không tìm thấy mã thanh toán"));
        Order order = session.getOrder();
        LocalDateTime now = LocalDateTime.now(clock);
        if (order.getPaymentStatus() == PaymentStatus.PAID) return demoView(order, now);
        List<SeatHold> current = cleanup(showtime, now);
        if (session.getStatus() != BookingSessionStatus.CHECKOUT
                || demoView(order, now).status() != PaymentStatus.PENDING) {
            throw gone("Đơn đã hết hạn hoặc đã bị hủy");
        }

        List<SeatHold> selected = selectedHolds(session, now, current);
        List<Seat> valid = validateSelection(session, selected.stream().map(h -> h.getSeat().getId()).toList(), now, current);
        Map<Integer, BigDecimal> seatPrices = priceMap(showtimeId);
        if (subtotal(valid, seatPrices).compareTo(order.getTicketSubtotal()) != 0) {
            throw conflict("Giá ghế vừa thay đổi. Vui lòng tạo đơn mới");
        }

        boolean counter = order.getOrderChannel() == OrderChannel.POS_COUNTER;
        issueTickets(order, showtime, selected, seatPrices, now, !counter, "DEMO_QR");
        if (counter && order.getShift() != null) {
            addShiftRevenue(order.getShift(), order.getFinalAmount());
        }
        return demoView(order, now);
    }

    private DemoPaymentView confirmCounterProductQr(UUID token) {
        Order order = orders.lockByDemoPaymentToken(token)
                .orElseThrow(() -> missing("Không tìm thấy mã thanh toán"));
        LocalDateTime now = LocalDateTime.now(clock);
        if (order.getOrderChannel() != OrderChannel.POS_COUNTER || order.getTicketSubtotal().signum() != 0) {
            throw missing("Không tìm thấy mã thanh toán");
        }
        if (order.getPaymentStatus() == PaymentStatus.PAID) return demoView(order, now);
        if (order.getPaymentStatus() != PaymentStatus.PENDING) return demoView(order, now);
        if (order.getExpiresAt() == null || !order.getExpiresAt().isAfter(now)) {
            cart.release(order);
            order.setPaymentStatus(PaymentStatus.EXPIRED);
            return demoView(order, now);
        }

        Payment payment = new Payment();
        payment.setOrder(order);
        payment.setTransactionRef("POS-QR-" + order.getOrderCode());
        payment.setPaymentMethod("DEMO_QR");
        payment.setAmount(order.getFinalAmount());
        payment.setStatus("SUCCESS");
        payment.setPaidAt(now);
        payments.save(payment);
        order.setPaymentStatus(PaymentStatus.PAID);
        if (order.getShift() != null) {
            addShiftRevenue(order.getShift(), order.getFinalAmount());
        }
        return demoView(order, now);
    }

    private void issueTickets(Order order, Showtime showtime, List<SeatHold> selected,
                              Map<Integer, BigDecimal> seatPrices, LocalDateTime now, boolean demo) {
        issueTickets(order, showtime, selected, seatPrices, now, demo, demo ? "DEMO_QR" : "CASH_AT_COUNTER");
    }

    private void issueTickets(Order order, Showtime showtime, List<SeatHold> selected,
                              Map<Integer, BigDecimal> seatPrices, LocalDateTime now, boolean demo, String paymentMethod) {
        Payment payment = new Payment();
        payment.setOrder(order);
        payment.setTransactionRef((demo ? "DEMO-" : "POS-") + order.getOrderCode());
        payment.setPaymentMethod(paymentMethod);
        payment.setAmount(order.getFinalAmount());
        payment.setStatus("SUCCESS");
        payment.setPaidAt(now);
        payments.save(payment);

        for (SeatHold hold : selected) {
            Seat seat = hold.getSeat();
            Ticket ticket = new Ticket();
            ticket.setTicketCode((demo ? "BB-DEMO-" : "BB-TKT-") + UUID.randomUUID());
            ticket.setQrCodeHash(hashTicket(ticket.getTicketCode()));
            ticket.setOrder(order);
            ticket.setShowtime(showtime);
            ticket.setSeat(seat);
            ticket.setPrice(seatPrices.get(seat.getSeatType().getId()));
            tickets.save(ticket);
            hold.setStatus(HoldStatus.CONVERTED_TO_TICKET);
        }
        order.setPaymentStatus(PaymentStatus.PAID);
        messages.ticketIssued(order, showtime);
        loyalty.earnFromOrder(order);
    }

    private UUID demoSessionId(UUID token) {
        if (!demoPaymentEnabled) throw missing("Thanh toán mô phỏng đang tắt");
        return sessions.findDemoSessionId(token).orElseThrow(() -> missing("Không tìm thấy mã thanh toán"));
    }

    private DemoPaymentView demoView(Order order, LocalDateTime now) {
        PaymentStatus status = order.getPaymentStatus();
        if (status == PaymentStatus.PENDING && !order.getExpiresAt().isAfter(now)) status = PaymentStatus.EXPIRED;
        return new DemoPaymentView(order.getOrderCode(), order.getFinalAmount(), status);
    }

    private static String hashTicket(String code) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256")
                    .digest(code.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException error) {
            throw new IllegalStateException(error);
        }
    }

    private String demoOrigin() {
        if (!configuredDemoOrigin.isBlank()) return configuredDemoOrigin;
        // UDP connect chooses the outbound interface without sending network traffic.
        try (DatagramSocket socket = new DatagramSocket()) {
            socket.connect(InetAddress.getByName("192.0.2.1"), 9);
            InetAddress address = socket.getLocalAddress();
            if (address.isSiteLocalAddress()) return "http://" + address.getHostAddress() + ":" + serverPort;
        } catch (IOException ignored) {
            // The checkout permits entering a LAN address manually.
        }
        return null;
    }

    private boolean paid(BookingSession session) {
        return session.getOrder() != null && session.getOrder().getPaymentStatus() == PaymentStatus.PAID;
    }

    @Transactional(readOnly = true)
    public List<MenuItem> menu(Long cinemaId) {
        return cart.menu(positive(cinemaId));
    }

    @Transactional(readOnly = true)
    public Quote counterProductsQuote(String email, CartInput input) {
        User actor = user(email);
        var cinema = StaffScope.require(actor, "STAFF");
        return cart.price(cinema.getId(), input, BigDecimal.ZERO, LocalDateTime.now(clock), false).quote();
    }

    public String counterProductsCheckout(String email, CartInput input, BigDecimal cash) {
        User actor = user(email);
        var cinema = StaffScope.require(actor, "STAFF");
        LocalDateTime now = LocalDateTime.now(clock);
        var selection = cart.price(cinema.getId(), input, BigDecimal.ZERO, now, true);
        Quote quote = selection.quote();
        if (quote.products().isEmpty()) throw conflict("Chọn ít nhất một combo hoặc dịch vụ trước khi thanh toán");
        if (cash == null || cash.compareTo(quote.total()) != 0) {
            throw conflict("Số tiền ghi nhận không khớp tổng đơn hiện tại. Vui lòng xem lại giá");
        }

        Order order = new Order();
        order.setOrderCode("BB-" + UUID.randomUUID().toString().replace("-", "").toUpperCase(Locale.ROOT));
        order.setStaff(actor);
        order.setShift(findActiveShift(actor, now));
        order.setCinema(cinema);
        order.setOrderChannel(OrderChannel.POS_COUNTER);
        order.setPromotion(selection.promotion());
        order.setTicketSubtotal(BigDecimal.ZERO);
        order.setProductSubtotal(quote.comboSubtotal());
        order.setDiscountAmount(quote.discount());
        order.setFinalAmount(quote.total());
        order.setRecipientName("Khách mua dịch vụ");
        order.setFnbFulfillmentStatus(FnbStatus.UNCLAIMED);
        order = orders.save(order);
        cart.reserve(order, selection);

        Payment payment = new Payment();
        payment.setOrder(order);
        payment.setTransactionRef("POS-" + order.getOrderCode());
        payment.setPaymentMethod("CASH_AT_COUNTER");
        payment.setAmount(order.getFinalAmount());
        payment.setStatus("SUCCESS");
        payment.setPaidAt(now);
        payments.save(payment);
        order.setPaymentStatus(PaymentStatus.PAID);
        if (order.getShift() != null) {
            addShiftRevenue(order.getShift(), order.getFinalAmount());
        }
        return order.getOrderCode();
    }

    public CounterPayment counterProductsQrCheckout(String email, CartInput input, BigDecimal expectedAmount) {
        if (!demoPaymentEnabled) throw conflict("QR thanh toán mô phỏng đang tắt");
        User actor = user(email);
        var cinema = StaffScope.require(actor, "STAFF");
        LocalDateTime now = LocalDateTime.now(clock);
        var selection = cart.price(cinema.getId(), input, BigDecimal.ZERO, now, true);
        Quote quote = selection.quote();
        if (quote.products().isEmpty()) throw conflict("Chọn ít nhất một combo hoặc dịch vụ trước khi thanh toán");
        if (expectedAmount == null || expectedAmount.compareTo(quote.total()) != 0) {
            throw conflict("Số tiền ghi nhận không khớp tổng đơn hiện tại. Vui lòng xem lại giá");
        }

        Order order = new Order();
        order.setOrderCode("BB-" + UUID.randomUUID().toString().replace("-", "").toUpperCase(Locale.ROOT));
        order.setStaff(actor);
        order.setShift(findActiveShift(actor, now));
        order.setCinema(cinema);
        order.setOrderChannel(OrderChannel.POS_COUNTER);
        order.setPromotion(selection.promotion());
        order.setTicketSubtotal(BigDecimal.ZERO);
        order.setProductSubtotal(quote.comboSubtotal());
        order.setDiscountAmount(quote.discount());
        order.setFinalAmount(quote.total());
        order.setRecipientName("Khách mua dịch vụ");
        order.setFnbFulfillmentStatus(FnbStatus.UNCLAIMED);
        order.setDemoPaymentToken(UUID.randomUUID());
        order.setExpiresAt(now.plusMinutes(5));
        order = orders.save(order);
        cart.reserve(order, selection);
        return new CounterPayment(order.getOrderCode(), order.getFinalAmount(), PaymentStatus.PENDING,
                order.getDemoPaymentToken(), order.getExpiresAt(), demoOrigin());
    }

    public void cancelCounterProductsQr(String email, String orderCode) {
        User actor = user(email);
        var cinema = StaffScope.require(actor, "STAFF");
        Order order = entityManager.createQuery("""
                from Order o where o.cinema.id = :cinema and o.staff.id = :staff
                    and o.orderChannel = :channel and upper(o.orderCode) = :code
                """, Order.class).setParameter("cinema", cinema.getId()).setParameter("staff", actor.getId())
                .setParameter("channel", OrderChannel.POS_COUNTER).setParameter("code", orderCode.trim().toUpperCase(Locale.ROOT))
                .setLockMode(jakarta.persistence.LockModeType.PESSIMISTIC_WRITE).getResultList().stream().findFirst()
                .orElseThrow(() -> missing("Không tìm thấy đơn tại quầy của bạn"));
        if (order.getPaymentStatus() == PaymentStatus.PAID) {
            throw conflict("Đơn đã thanh toán. Vui lòng tra cứu đơn hàng");
        }
        if (order.getPaymentStatus() == PaymentStatus.PENDING && order.getDemoPaymentToken() != null
                && order.getTicketSubtotal().signum() == 0) {
            cart.release(order);
            order.setPaymentStatus(PaymentStatus.EXPIRED);
        }
    }

    public void expireCounterProductQrOrders() {
        LocalDateTime now = LocalDateTime.now(clock);
        List<Long> expired = entityManager.createQuery("""
                select o.id from Order o where o.orderChannel = :channel and o.paymentStatus = :pending
                    and o.demoPaymentToken is not null and o.ticketSubtotal = 0 and o.expiresAt <= :now
                order by o.expiresAt, o.id
                """, Long.class).setParameter("channel", OrderChannel.POS_COUNTER)
                .setParameter("pending", PaymentStatus.PENDING).setParameter("now", now)
                .setMaxResults(100).getResultList();
        for (Long id : expired) {
            Order order = entityManager.find(Order.class, id, jakarta.persistence.LockModeType.PESSIMISTIC_WRITE);
            if (order != null && order.getPaymentStatus() == PaymentStatus.PENDING
                    && order.getExpiresAt() != null && !order.getExpiresAt().isAfter(now)) {
                cart.release(order);
                order.setPaymentStatus(PaymentStatus.EXPIRED);
            }
        }
    }

    public Quote quote(UUID id, String email, CartInput input) {
        Context ctx = ownedSession(id, email);
        requireSelecting(ctx.session());
        var selected = selectedHolds(ctx.session(), ctx.now(), ctx.holds());
        if (selected.isEmpty()) throw gone("Ghế đã hết thời gian giữ");
        var showtime = ctx.session().getShowtime();
        BigDecimal total = subtotal(selected.stream().map(SeatHold::getSeat).toList(), priceMap(showtime.getId()));
        Quote quote = cart.price(showtime.getAuditorium().getCinema().getId(), input, total, ctx.now(), false).quote();
        int points = input == null ? 0 : input.requestedPoints();
        if (points > 0 && !StaffScope.hasRole(ctx.session().getUser(), "Customer")) {
            throw conflict("Chỉ dùng điểm thành viên khi đặt vé online");
        }
        return loyalty.applyPoints(ctx.session().getUser(), quote, points, false);
    }

    @Transactional(readOnly = true)
    public OrderPage customerOrders(String email, PaymentStatus status, int page) {
        var found = sessions.findCustomerOrders(user(email).getId(), status, LocalDateTime.now(clock),
                org.springframework.data.domain.PageRequest.of(Math.max(0, page), 10));
        return new OrderPage(found.stream().map(this::customerOrder).toList(), found.getNumber(),
                found.getTotalPages(), found.getTotalElements());
    }

    public CustomerOrder customerOrder(String email, String code) {
        UUID id = sessions.findCustomerOrderId(user(email).getId(), code)
                .orElseThrow(() -> missing("Không tìm thấy đơn của bạn"));
        Context context = ownedSession(id, email);
        ensureDemoToken(context.session());
        return customerOrder(context.session());
    }

    @Transactional(readOnly = true)
    public byte[] customerTicketImage(String email, String code) {
        UUID id = sessions.findCustomerOrderId(user(email).getId(), code)
                .orElseThrow(() -> missing("Không tìm thấy đơn của bạn"));
        BookingSession session = sessions.findById(id).orElseThrow(() -> missing("Không tìm thấy đơn của bạn"));
        if (!paid(session)) throw conflict("Đơn chưa có vé");
        return messages.ticketImage(session.getOrder(), session.getShowtime());
    }

    public void resendTicket(String email, String code) {
        UUID id = sessions.findCustomerOrderId(user(email).getId(), code)
                .orElseThrow(() -> missing("Không tìm thấy đơn của bạn"));
        Context context = ownedSession(id, email);
        if (!paid(context.session())) throw conflict("Đơn chưa có vé");
        messages.resend(context.session().getOrder(), context.session().getShowtime());
    }

    private CustomerOrder customerOrder(BookingSession session) {
        Order order = session.getOrder();
        var showtime = session.getShowtime();
        var room = showtime.getAuditorium();
        var movie = showtime.getMovie();
        var cinema = order.getCinema();
        var now = LocalDateTime.now(clock);
        PaymentStatus status = demoView(order, now).status();
        UUID token = status == PaymentStatus.PENDING && demoPaymentEnabled ? order.getDemoPaymentToken() : null;
        var held = holds.findByOrderIdOrderById(order.getId()).stream()
                .map(h -> new TicketSeat(h.getSeat().getId(), h.getSeat().getRowLabel() + h.getSeat().getColNumber())).toList();
        var issued = status == PaymentStatus.PAID ? tickets.findByOrderIdOrderById(order.getId()) : List.<Ticket>of();
        var contact = new Recipient(order.getRecipientName() == null ? session.getUser().getFullName() : order.getRecipientName(),
                order.getRecipientEmail() == null ? session.getUser().getEmail() : order.getRecipientEmail(),
                order.getRecipientPhone() == null ? session.getUser().getPhone() : order.getRecipientPhone());
        return new CustomerOrder(order.getOrderCode(), session.getId(), status,
                new Film(movie.getId(), movie.getTitle(), movie.getPosterUrl(), movie.getDurationMinutes(), movie.getAgeRating()),
                new CinemaInfo(cinema.getId(), cinema.getCinemaName()),
                new ShowtimeInfo(showtime.getId(), movie.getId(), movie.getTitle(), cinema.getId(), cinema.getCinemaName(),
                    room.getId(), room.getName(), showtime.getStartTime(), showtime.getEndTime(), formatOf(showtime)), contact,
                held.isEmpty() ? issued.stream().map(t -> new TicketSeat(t.getSeat().getId(), t.getSeat().getRowLabel() + t.getSeat().getColNumber())).toList() : held,
                cart.lines(order), order.getTicketSubtotal(), order.getProductSubtotal(), order.getDiscountAmount(),
                order.getFinalAmount(), stamp(order.getCreatedAt()), stamp(order.getExpiresAt()), stamp(now), token,
                token == null ? null : demoOrigin(), issued.isEmpty() ? List.of() : List.of(order.getOrderCode()),
                issued.isEmpty() ? List.of() : List.of(new AdmissionTicket(order.getOrderCode(),
                        String.join(", ", issued.stream().map(t -> t.getSeat().getRowLabel() + t.getSeat().getColNumber()).toList()),
                        order.getDemoPaymentToken() != null || issued.get(0).getTicketCode().startsWith("BB-DEMO-"))),
                order.getPointsUsed() == null ? 0 : order.getPointsUsed(),
                order.getPointsDiscountAmount() == null ? BigDecimal.ZERO : order.getPointsDiscountAmount(),
                refundInfo(order, showtime, issued, now));
    }

    private RefundInfo refundInfo(Order order, Showtime showtime, List<Ticket> issued, LocalDateTime now) {
        RefundRecord refunded = order.getPaymentStatus() != PaymentStatus.REFUNDED || refunds == null ? null
                : refunds.findByOrderId(order.getId()).map(r -> new RefundRecord(r.getKind(), r.getPercent(), r.getAmount(),
                        r.getFee(), r.getPaymentMethod(), r.getReason(), stamp(r.getCreatedAt()))).orElse(null);
        var quote = RefundPolicy.quote(order, showtime, issued.stream().anyMatch(t -> t.getCheckedInAt() != null), now);
        return new RefundInfo(quote.allowed(), quote.percent(), quote.amount(), quote.fee(),
                stamp(quote.fullRefundUntil()), stamp(quote.deadline()), quote.blockedReason(), refunded);
    }

    public SessionResponse cancelSession(UUID sessionId, String email) {
        Context ctx = ownedSession(sessionId, email);
        BookingSession session = ctx.session();
        if (LIVE_STATUSES.contains(session.getStatus()) && !paid(session)) {
            release(session, ctx.holds());
            expirePendingOrder(session);
            session.setStatus(BookingSessionStatus.CANCELLED);
        }
        return response(session, ctx.now(), ctx.holds());
    }

    /** The job uses the same locks as customer mutations, including when the browser is closed. */
    public void expireShowtime(Long showtimeId) {
        Showtime showtime = lockShowtime(showtimeId);
        cleanup(showtime, LocalDateTime.now(clock));
    }

    private Context ownedSession(UUID sessionId, String email) {
        User user = user(email);
        Long showtimeId = sessions.findOwnedShowtimeId(sessionId, user.getId())
                .orElseThrow(() -> missing("Không tìm thấy phiên chọn ghế của bạn"));
        Showtime showtime = lockShowtime(showtimeId);
        // Load the session only AFTER acquiring the lock, avoiding stale state after waiting.
        BookingSession session = sessions.findById(sessionId)
                .filter(s -> s.getUser().getId().equals(user.getId()))
                .orElseThrow(() -> missing("Không tìm thấy phiên chọn ghế của bạn"));
        LocalDateTime now = LocalDateTime.now(clock);
        StaffScope.checkIfStaff(user, showtime);
        return new Context(session, now, cleanup(showtime, now));
    }

    private Showtime lockShowtime(Long id) {
        positive(id);
        Long roomId = showtimes.findAuditoriumIdById(id).orElseThrow(() -> missing("Không tìm thấy suất chiếu"));
        // Match the room -> showtime lock order used by the layout/showtime editors.
        auditoriums.findByIdForUpdate(roomId).orElseThrow(() -> missing("Không tìm thấy phòng chiếu"));
        Showtime showtime = showtimes.findByIdForUpdate(id).orElseThrow(() -> missing("Không tìm thấy suất chiếu"));
        if (!roomId.equals(showtime.getAuditorium().getId())) throw conflict("Suất chiếu vừa đổi phòng. Vui lòng tải lại");
        return showtime;
    }

    private List<SeatHold> cleanup(Showtime showtime, LocalDateTime now) {
        List<SeatHold> current = holding(showtime.getId());
        current.stream().filter(h -> !h.getExpiresAt().isAfter(now))
                .forEach(h -> h.setStatus(HoldStatus.EXPIRED_RELEASED));
        for (BookingSession session : sessions.findByShowtimeIdAndStatusIn(showtime.getId(), LIVE_STATUSES)) {
            if (paid(session)) continue;
            if (!session.getExpiresAt().isAfter(now) || !bookable(showtime, now)
                    || (session.getStatus() == BookingSessionStatus.CHECKOUT
                    && selectedHolds(session, now, current).isEmpty())) {
                release(session, current);
                expirePendingOrder(session);
                session.setStatus(BookingSessionStatus.EXPIRED);
            }
        }
        // Ghi ngay việc trả ghế hết hạn: lượt giữ mới được INSERT ngay khi save (khóa IDENTITY) trong khi UPDATE chỉ chạy
        // lúc flush, nên nếu không flush thì chỉ mục ux_seat_holds_active_seat sẽ thấy hai lượt HOLDING cho cùng ghế.
        holds.flush();
        return current;
    }

    private List<SeatHold> holding(Long showtimeId) {
        return new ArrayList<>(holds.findByShowtimeIdAndStatus(showtimeId, HoldStatus.HOLDING));
    }

    private void release(BookingSession session, List<SeatHold> current) {
        current.stream().filter(h -> belongsTo(h, session) && h.getStatus() == HoldStatus.HOLDING)
                .forEach(h -> h.setStatus(HoldStatus.EXPIRED_RELEASED));
    }

    private void expirePendingOrder(BookingSession session) {
        if (session.getOrder() != null && session.getOrder().getPaymentStatus() == PaymentStatus.PENDING) {
            if (session.getOrder().getPromotion() != null || session.getOrder().getProductSubtotal().signum() > 0 ||
                    session.getOrder().getFnbFulfillmentStatus() == FnbStatus.UNCLAIMED) cart.release(session.getOrder());
            session.getOrder().setPaymentStatus(PaymentStatus.EXPIRED);
            loyalty.refund(session.getOrder());
        }
    }

    private List<Seat> validateSelection(BookingSession session, List<Long> ids, LocalDateTime now,
                                         List<SeatHold> current) {
        if (ids == null || ids.isEmpty() || ids.size() > 100 || ids.stream().anyMatch(id -> id == null || id < 1)
                || new HashSet<>(ids).size() != ids.size()) throw bad("Danh sách phải có 1–100 ID ghế khác nhau, lớn hơn 0");
        List<Seat> layout = seats.findByAuditoriumIdOrderByGridYAscGridXAsc(session.getShowtime().getAuditorium().getId());
        Map<Long, Seat> byId = new HashMap<>();
        layout.forEach(s -> byId.put(s.getId(), s));
        List<Seat> selected = new ArrayList<>();
        Map<Integer, BigDecimal> priceMap = priceMap(session.getShowtime().getId());
        Set<Long> booked = new HashSet<>(tickets.findBookedSeatIds(session.getShowtime().getId()));
        Set<Long> otherHolds = new HashSet<>();
        Set<Long> ownHolds = new HashSet<>();
        current.stream().filter(h -> live(h, now)).forEach(h ->
                (belongsTo(h, session) ? ownHolds : otherHolds).add(h.getSeat().getId()));
        for (Long id : ids) {
            Seat seat = byId.get(id);
            if (seat == null) throw bad("Ghế " + id + " không thuộc phòng của suất chiếu này");
            boolean bookableSeat = seat.getStatus() == SeatStatus.AVAILABLE ||
                    (seat.getStatus() == SeatStatus.BLOCKED && ownHolds.contains(id));
            if (!bookableSeat || booked.contains(id) || otherHolds.contains(id)) {
                throw conflict("Ghế " + seat.getRowLabel() + seat.getColNumber() + " không còn trống. Vui lòng chọn lại");
            }
            if (!priceMap.containsKey(seat.getSeatType().getId())) throw conflict("Ghế chưa được thiết lập giá cho suất chiếu");
            selected.add(seat);
        }
        selected.sort(Comparator.comparing(Seat::getGridY).thenComparing(Seat::getGridX));
        Map<Integer, List<Seat>> rows = new LinkedHashMap<>();
        for (Seat seat : selected) {
            rows.computeIfAbsent(seat.getGridY(), key -> new ArrayList<>()).add(seat);
        }
        for (List<Seat> row : rows.values()) {
            if (rows.size() > 1 && row.size() < 2) {
                throw bad("Khi chọn nhiều hàng, mỗi hàng cần ít nhất 2 ghế liền nhau");
            }
            Seat first = row.get(0);
            int nextX = first.getGridX();
            for (Seat seat : row) {
                if (!first.getRowLabel().equals(seat.getRowLabel()) || seat.getGridX() != nextX) {
                    throw bad("Phải chọn các ghế liền nhau trong từng hàng, không qua lối đi");
                }
                nextX += SeatLayoutSupport.widthOf(seat);
            }
        }
        return selected;
    }

    private SeatMapResponse seatMap(Showtime showtime, Long userId, LocalDateTime now, List<SeatHold> current) {
        var room = showtime.getAuditorium();
        var cinema = room.getCinema();
        Map<Integer, BigDecimal> priceMap = priceMap(showtime.getId());
        Set<Long> booked = new HashSet<>(tickets.findBookedSeatIds(showtime.getId()));
        Map<Long, SeatHold> active = new HashMap<>();
        current.stream().filter(h -> live(h, now)).forEach(h -> active.put(h.getSeat().getId(), h));
        boolean selling = bookable(showtime, now);
        List<SeatView> result = seats.findByAuditoriumIdOrderByGridYAscGridXAsc(room.getId()).stream().map(seat -> {
            var type = seat.getSeatType();
            BigDecimal price = seat.getStatus() == SeatStatus.AISLE ? null : priceMap.get(type.getId());
            SeatHold hold = active.get(seat.getId());
            Availability availability;
            if (seat.getStatus() == SeatStatus.AISLE) availability = Availability.AISLE;
            else if (booked.contains(seat.getId())) availability = Availability.BOOKED;
            else if (price == null || !selling || (seat.getStatus() != SeatStatus.AVAILABLE &&
                    (seat.getStatus() != SeatStatus.BLOCKED || hold == null))) availability = Availability.UNAVAILABLE;
            else if (hold != null) availability = hold.getUser().getId().equals(userId) ? Availability.HELD_BY_YOU : Availability.HELD;
            else availability = Availability.AVAILABLE;
            boolean selectable = availability == Availability.AVAILABLE || availability == Availability.HELD_BY_YOU;
            return new SeatView(seat.getId(), seat.getRowLabel() + seat.getColNumber(), seat.getRowLabel(), seat.getColNumber(),
                    seat.getGridX(), seat.getGridY(), SeatLayoutSupport.widthOf(seat), type.getId(), type.getTypeName(),
                    type.getSeatSpan(), seat.getStatus(), availability, selectable, price,
                    hold == null ? null : stamp(hold.getExpiresAt()));
        }).toList();
        ShowtimeInfo info = new ShowtimeInfo(showtime.getId(), showtime.getMovie().getId(), showtime.getMovie().getTitle(),
                cinema.getId(), cinema.getCinemaName(), room.getId(), room.getName(), showtime.getStartTime(), showtime.getEndTime(),
                formatOf(showtime));
        return new SeatMapResponse(info, room.getTotalRows(), room.getTotalCols(), SeatLayoutSupport.settingsOf(room), stamp(now), result);
    }

    private static String formatOf(Showtime showtime) { return showtime.getFormat() == null ? TicketPricing.DEFAULT_FORMAT : showtime.getFormat(); }

    private SessionResponse response(BookingSession session, LocalDateTime now, List<SeatHold> current) {
        List<SeatHold> selected = selectedHolds(session, now, current);
        List<Seat> selectedSeats = selected.stream().map(SeatHold::getSeat).toList();
        LocalDateTime holdDeadline = selected.stream().map(SeatHold::getExpiresAt).min(Comparator.naturalOrder()).orElse(null);
        Order entity = session.getOrder();
        boolean paid = paid(session);
        UUID token = demoPaymentEnabled && entity != null && entity.getPaymentStatus() == PaymentStatus.PENDING
                ? entity.getDemoPaymentToken() : null;
        PendingOrder order = entity == null ? null : new PendingOrder(entity.getId(), entity.getOrderCode(),
                entity.getPaymentStatus(), entity.getTicketSubtotal(), entity.getFinalAmount(), stamp(entity.getExpiresAt()),
                token, token == null ? null : demoOrigin(),
                paid ? tickets.findByOrderIdOrderById(entity.getId()).stream().map(Ticket::getTicketCode).toList() : List.of());
        return new SessionResponse(session.getId(), session.getStatus(), stamp(now), stamp(session.getStartedAt()),
                stamp(session.getExpiresAt()), !paid && LIVE_STATUSES.contains(session.getStatus()) ? remaining(now, session.getExpiresAt()) : 0,
                stamp(holdDeadline), remaining(now, holdDeadline), selectedSeats.stream().map(Seat::getId).toList(),
                selectedSeats.stream().mapToInt(s -> s.getSeatType().getSeatSpan()).sum(),
                subtotal(selectedSeats, priceMap(session.getShowtime().getId())), order,
                seatMap(session.getShowtime(), session.getUser().getId(), now, current));
    }

    private List<SeatHold> selectedHolds(BookingSession session, LocalDateTime now, List<SeatHold> current) {
        return current.stream().filter(h -> live(h, now) && belongsTo(h, session))
                .sorted(Comparator.comparing((SeatHold h) -> h.getSeat().getGridY()).thenComparing(h -> h.getSeat().getGridX())).toList();
    }

    private boolean belongsTo(SeatHold hold, BookingSession session) {
        return hold.getBookingSession() != null && session.getId().equals(hold.getBookingSession().getId());
    }

    private boolean live(SeatHold hold, LocalDateTime now) {
        return hold.getStatus() == HoldStatus.HOLDING && hold.getExpiresAt().isAfter(now);
    }

    private Map<Integer, BigDecimal> priceMap(Long showtimeId) {
        Map<Integer, BigDecimal> result = new HashMap<>();
        prices.findByShowtimeIdOrderBySeatTypeIdAsc(showtimeId).forEach(p -> result.put(p.getSeatType().getId(), p.getPrice()));
        return result;
    }

    private BigDecimal subtotal(List<Seat> selected, Map<Integer, BigDecimal> priceMap) {
        BigDecimal result = BigDecimal.ZERO;
        for (Seat seat : selected) {
            BigDecimal price = priceMap.get(seat.getSeatType().getId());
            if (price == null) throw conflict("Ghế chưa được thiết lập giá cho suất chiếu");
            result = result.add(price);
        }
        return result;
    }

    private User user(String email) {
        return users.findByEmailIgnoreCase(email).filter(u -> u.getStatus() == UserStatus.ACTIVE)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Tài khoản không tồn tại hoặc đã bị khóa"));
    }

    private boolean bookable(Showtime showtime, LocalDateTime now) {
        var room = showtime.getAuditorium();
        return showtime.getStatus() == ShowtimeStatus.OPEN_FOR_SALE && showtime.getStartTime().isAfter(now)
                && room.getStatus() == AuditoriumStatus.ACTIVE && room.getCinema().getStatus() == CinemaStatus.ACTIVE
                && showtime.getMovie().getStatus() != MovieStatus.HIDDEN && showtime.getMovie().getStatus() != MovieStatus.ENDED;
    }

    private void requireBookable(Showtime showtime, LocalDateTime now) {
        if (!bookable(showtime, now)) throw conflict("Suất chiếu chưa mở bán, đã bắt đầu hoặc phim/rạp/phòng đang ngừng phục vụ");
    }

    private void requireSelecting(BookingSession session) {
        if (session.getStatus() == BookingSessionStatus.EXPIRED) throw gone("Phiên chọn ghế đã hết hạn. Vui lòng mở phiên mới");
        if (session.getStatus() != BookingSessionStatus.ACTIVE) throw conflict("Phiên đã hủy hoặc đã chốt đơn. Không thể đổi ghế");
    }

    private Long positive(Long id) { if (id == null || id < 1) throw bad("ID suất chiếu phải lớn hơn 0"); return id; }
    private LocalDateTime earlier(LocalDateTime a, LocalDateTime b) { return a.isBefore(b) ? a : b; }
    private OffsetDateTime stamp(LocalDateTime value) { return value == null ? null : value.atZone(clock.getZone()).toOffsetDateTime(); }
    private long remaining(LocalDateTime now, LocalDateTime deadline) { return deadline == null ? 0 : Math.max(0, Duration.between(now, deadline).getSeconds()); }
    private ResponseStatusException bad(String text) { return new ResponseStatusException(HttpStatus.BAD_REQUEST, text); }
    private ResponseStatusException missing(String text) { return new ResponseStatusException(HttpStatus.NOT_FOUND, text); }
    private ResponseStatusException conflict(String text) { return new ResponseStatusException(HttpStatus.CONFLICT, text); }
    private ResponseStatusException gone(String text) { return new ResponseStatusException(HttpStatus.GONE, text); }
    private record Context(BookingSession session, LocalDateTime now, List<SeatHold> holds) {}
}
