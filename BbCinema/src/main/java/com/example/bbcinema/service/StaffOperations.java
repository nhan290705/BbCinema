package com.example.bbcinema.service;

import com.example.bbcinema.dto.BookingDtos.ProductLine;
import com.example.bbcinema.enums.*;
import com.example.bbcinema.model.booking.*;
import com.example.bbcinema.model.cinema.Cinema;
import com.example.bbcinema.model.management.*;
import com.example.bbcinema.model.movie.Showtime;
import com.example.bbcinema.model.user.User;
import com.example.bbcinema.repository.UserRepository;
import jakarta.persistence.*;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.math.BigDecimal;
import java.time.*;
import java.util.List;
import java.util.Locale;

@Service
@Transactional
public class StaffOperations {
    private final UserRepository users;
    private final CustomerCart cart;
    private final CustomerMessages messages;
    private final Clock clock;
    private final boolean demoCheckIn;

    @PersistenceContext
    private EntityManager em;

    public StaffOperations(UserRepository users, CustomerCart cart, CustomerMessages messages, Clock clock,
                           @Value("${bbcinema.staff.demo-checkin.enabled:${bbcinema.demo-data.enabled:true}}") boolean demoCheckIn) {
        this.users = users;
        this.cart = cart;
        this.messages = messages;
        this.clock = clock;
        this.demoCheckIn = demoCheckIn;
    }

    public record Desk(Long cinemaId, String cinemaName, String employee, boolean demoCheckIn) {}
    public record Screening(Long id, String film, String room, LocalDateTime start, LocalDateTime end,
                            ShowtimeStatus status, long sold, long checkedIn) {}
    public record Scan(String status, String message, String code, String orderCode, String film, String cinema,
                       String room, LocalDateTime start, String seat, boolean demo, List<ProductLine> products) {}
    public record IssuedTicket(String code, String seat, CheckinStatus status, boolean demo) {}
    public record OrderDetails(String code, PaymentStatus payment, OrderChannel channel, String film, String cinema,
                               String room, LocalDateTime start, BigDecimal total, boolean emailAvailable,
                               FnbStatus fnb, LocalDateTime servedAt, String servedBy, List<ProductLine> products, List<IssuedTicket> tickets) {}
    public record Incident(Long id, String kind, String description, String reporter, Long showtimeId, String orderCode,
                           LocalDateTime createdAt, LocalDateTime resolvedAt, String resolution) {}
    public record Shift(Long id, Long staffId, String employee, LocalDateTime start, LocalDateTime end,
                        String status, BigDecimal revenue, LocalDateTime actualStart, LocalDateTime actualEnd,
                        BigDecimal openingCash, BigDecimal closingCash, String confirmedBy, String closedBy,
                        Long handoffToShiftId, String handoffToEmployee, String handoffNote) {}
    public record Handoff(List<Shift> shifts, List<Shift> nextShifts, Shift selectedShift, Shift incomingShift,
                          BigDecimal countedRevenue, BigDecimal cashSales,
                          long checkedIn, long counterOrders, long combosPending, long openIncidents) {}
    public record ShiftConfirmation(BigDecimal openingCash) {}
    public record ShiftHandoff(BigDecimal actualCash, Long nextShiftId, String note) {}
    public record Employee(Long id, String name) {}

    private record Scope(User actor, Cinema cinema) {
        Long id() { return cinema.getId(); }
    }

    private Scope scope(String email, String role) {
        User user = users.findByEmailIgnoreCase(email).orElseThrow(() -> missing("Không tìm thấy tài khoản"));
        return new Scope(user, StaffScope.require(user, role));
    }

    @Transactional(readOnly = true)
    public Desk desk(String email, String role) {
        Scope scope = scope(email, role);
        return new Desk(scope.id(), scope.cinema().getCinemaName(), scope.actor().getFullName(), demoCheckIn);
    }

    @Transactional(readOnly = true)
    public List<Screening> screenings(String email, LocalDate date) {
        Scope scope = scope(email, "STAFF");
        LocalDate day = date == null ? LocalDate.now(clock) : date;
        return em.createQuery("""
                select s from Showtime s join fetch s.movie join fetch s.auditorium a
                where a.cinema.id = :cinema and s.startTime >= :start and s.startTime < :end
                order by s.startTime, s.id
                """, Showtime.class)
                .setParameter("cinema", scope.id()).setParameter("start", day.atStartOfDay())
                .setParameter("end", day.plusDays(1).atStartOfDay()).getResultList().stream().map(s -> {
                    Long sold = em.createQuery("select count(t) from Ticket t where t.showtime.id = :id", Long.class)
                            .setParameter("id", s.getId()).getSingleResult();
                    Long checked = em.createQuery("select count(t) from Ticket t where t.showtime.id = :id and t.checkedInAt is not null", Long.class)
                            .setParameter("id", s.getId()).getSingleResult();
                    return new Screening(s.getId(), s.getMovie().getTitle(), s.getAuditorium().getName(),
                            s.getStartTime(), s.getEndTime(), s.getStatus(), sold, checked);
                }).toList();
    }

    public Scan scan(String email, String code, Long expectedShowtime, boolean demoMode, boolean confirm) {
        return scan(email, code, expectedShowtime, null, demoMode, confirm);
    }

    public Scan scan(String email, String code, Long expectedShowtime, LocalDate expectedDate,
                     boolean demoMode, boolean confirm) {
        Scope scope = scope(email, "STAFF");
        String normalized = code.trim().toUpperCase(Locale.ROOT);
        Long orderId = em.createQuery("select o.id from Order o where upper(o.orderCode) = :code", Long.class)
                .setParameter("code", normalized).getResultList().stream().findFirst().orElse(null);
        var ids = orderId != null
                ? em.createQuery("select t.id from Ticket t where t.order.id = :order order by t.id", Long.class)
                    .setParameter("order", orderId).getResultList()
                : em.createQuery("select t.id from Ticket t where upper(t.ticketCode) = :code", Long.class)
                    .setParameter("code", normalized).getResultList();
        if (ids.isEmpty()) return denied("NOT_FOUND", "Mã vé không tồn tại");
        var group = ids.stream().map(id -> em.find(Ticket.class, id,
                confirm ? LockModeType.PESSIMISTIC_WRITE : LockModeType.NONE)).toList();
        Ticket ticket = group.get(0);
        var show = ticket.getShowtime();
        var order = ticket.getOrder();
        if (!order.getCinema().getId().equals(scope.id()) || !show.getAuditorium().getCinema().getId().equals(scope.id())) {
            return denied("WRONG_CINEMA", "Vé thuộc rạp khác");
        }
        if (expectedShowtime != null && !show.getId().equals(expectedShowtime)) return denied("WRONG_SHOWTIME", "Vé không thuộc suất đang kiểm");
        if (expectedDate != null && !show.getStartTime().toLocalDate().equals(expectedDate)) {
            return denied("WRONG_DATE", "Vé không thuộc ngày đang kiểm");
        }
        boolean demo = demo(ticket);
        if (demo && (!demoMode || !demoCheckIn)) return denied("DEMO_ONLY", "Vé mô phỏng chỉ kiểm trong chế độ demo");
        if (!demo && demoMode) return denied("LIVE_ONLY", "Tắt chế độ demo để kiểm vé tại quầy");
        if (show.getStatus() == ShowtimeStatus.CANCELLED) return denied("CANCELLED", "Suất chiếu đã bị hủy");
        if (order.getPaymentStatus() == PaymentStatus.REFUNDED) return denied("REFUNDED", "Đơn đã được hoàn tiền");
        if (order.getPaymentStatus() != PaymentStatus.PAID) return denied("UNPAID", "Đơn chưa thanh toán");
        var now = LocalDateTime.now(clock);
        String scanCode = orderId == null ? ticket.getTicketCode() : order.getOrderCode();
        var unused = group.stream().filter(item -> item.getCheckinStatus() != CheckinStatus.CHECKED_IN).toList();
        if (unused.isEmpty()) return scanOf(group, scanCode, "USED", "Vé đã được kiểm");
        if (unused.stream().anyMatch(item -> item.getCheckinStatus() == CheckinStatus.EXPIRED_SHOWTIME) ||
                show.getStatus() == ShowtimeStatus.COMPLETED || !now.isBefore(show.getEndTime())) {
            return denied("EXPIRED", "Suất chiếu đã kết thúc");
        }
        if (!demo && now.isBefore(show.getStartTime().minusMinutes(45))) {
            return scanOf(unused, scanCode, "TOO_EARLY", "Mở kiểm vé trước giờ chiếu 45 phút");
        }
        if (!confirm) return scanOf(unused, scanCode, "VALID", "Vé hợp lệ. Kiểm tra các ghế rồi xác nhận.");
        for (Ticket entry : unused) {
            entry.setCheckinStatus(CheckinStatus.CHECKED_IN);
            entry.setCheckedInAt(now);
            entry.setCheckedInByStaff(scope.actor());
            audit(scope, "CHECK_IN", "Ticket", entry.getId());
        }
        return scanOf(unused, scanCode, "CHECKED_IN", "Đã xác nhận cho khách vào rạp");
    }

    private static boolean demo(Ticket ticket) {
        return ticket.getOrder().getDemoPaymentToken() != null || ticket.getTicketCode().startsWith("BB-DEMO-");
    }

    private static Scan denied(String status, String message) {
        return new Scan(status, message, null, null, null, null, null, null, null, false, List.of());
    }

    private Scan scanOf(List<Ticket> tickets, String code, String status, String message) {
        Ticket ticket = tickets.get(0);
        var show = ticket.getShowtime();
        return new Scan(status, message, code, ticket.getOrder().getOrderCode(), show.getMovie().getTitle(),
                ticket.getOrder().getCinema().getCinemaName(), show.getAuditorium().getName(), show.getStartTime(),
                String.join(", ", tickets.stream().map(StaffOperations::seatLabel).toList()), demo(ticket),
                cart.lines(ticket.getOrder()));
    }

    private static String seatLabel(Ticket ticket) { return ticket.getSeat().getRowLabel() + ticket.getSeat().getColNumber(); }

    @Transactional(readOnly = true)
    public OrderDetails order(String email, String code) {
        Scope scope = scope(email, "STAFF");
        return describe(orderFor(scope, code, false));
    }

    public OrderDetails deliver(String email, String code) {
        Scope scope = scope(email, "STAFF");
        Order order = orderFor(scope, code, true);
        requirePaid(order);
        if (order.getFnbFulfillmentStatus() == FnbStatus.SERVED) throw conflict("Combo đã được giao");
        if (order.getFnbFulfillmentStatus() != FnbStatus.UNCLAIMED) throw conflict("Đơn không có combo chờ giao");
        order.setFnbFulfillmentStatus(FnbStatus.SERVED);
        order.setServedAt(LocalDateTime.now(clock));
        order.setServedByStaff(scope.actor());
        em.createQuery("update OrderProduct p set p.itemStatus = :status where p.order.id = :id")
                .setParameter("status", FnbStatus.SERVED).setParameter("id", order.getId()).executeUpdate();
        audit(scope, "SERVE_COMBO", "Order", order.getId());
        return describe(order);
    }

    public OrderDetails reprint(String email, String code, boolean sendEmail) {
        Scope scope = scope(email, "STAFF");
        Order order = orderFor(scope, code, false);
        requirePaid(order);
        if (sendEmail) {
            Showtime showtime = showtimeFor(order);
            if (showtime == null) throw missing("Đơn chưa có thông tin suất chiếu");
            messages.resend(order, showtime);
        }
        audit(scope, sendEmail ? "RESEND_TICKET" : "REPRINT_TICKET", "Order", order.getId());
        return describe(order);
    }

    /** Ảnh vé PNG để in tại quầy: cùng mẫu với vé khách tải về và vé gửi qua email (TicketImage). */
    @Transactional(readOnly = true)
    public byte[] ticketImage(String email, String code) {
        Scope scope = scope(email, "STAFF");
        Order order = orderFor(scope, code, false);
        requirePaid(order);
        Showtime showtime = showtimeFor(order);
        if (showtime == null) throw missing("Đơn chưa có thông tin suất chiếu");
        return messages.ticketImage(order, showtime);
    }

    private Order orderFor(Scope scope, String code, boolean lock) {
        Long id = em.createQuery("""
                select o.id from Order o where o.cinema.id = :cinema and
                    (upper(o.orderCode) = :code or exists(select 1 from Ticket t where t.order.id = o.id and upper(t.ticketCode) = :code))
                """, Long.class).setParameter("cinema", scope.id()).setParameter("code", code.trim().toUpperCase(Locale.ROOT))
                .setMaxResults(1).getResultList().stream().findFirst()
                .orElseThrow(() -> missing("Không tìm thấy đơn tại rạp của bạn"));
        return lock ? em.find(Order.class, id, LockModeType.PESSIMISTIC_WRITE) : em.find(Order.class, id);
    }

    private Showtime showtimeFor(Order order) {
        return em.createQuery("select s.showtime from BookingSession s where s.order.id = :order", Showtime.class)
                .setParameter("order", order.getId()).setMaxResults(1).getResultList().stream().findFirst()
                .orElseGet(() -> em.createQuery("select t.showtime from Ticket t where t.order.id = :order", Showtime.class)
                        .setParameter("order", order.getId()).setMaxResults(1).getResultList().stream().findFirst().orElse(null));
    }

    private OrderDetails describe(Order order) {
        Showtime show = showtimeFor(order);
        var paid = order.getPaymentStatus();
        if (paid == PaymentStatus.PENDING && order.getExpiresAt() != null && !order.getExpiresAt().isAfter(LocalDateTime.now(clock))) {
            paid = PaymentStatus.EXPIRED;
        }
        var tickets = em.createQuery("from Ticket t join fetch t.seat where t.order.id = :order order by t.id", Ticket.class)
                .setParameter("order", order.getId()).getResultList().stream()
                .map(t -> new IssuedTicket(t.getTicketCode(), seatLabel(t), t.getCheckinStatus(), demo(t))).toList();
        return new OrderDetails(order.getOrderCode(), paid, order.getOrderChannel(),
                show == null ? null : show.getMovie().getTitle(), order.getCinema().getCinemaName(),
                show == null ? null : show.getAuditorium().getName(), show == null ? null : show.getStartTime(),
                order.getFinalAmount(), order.getRecipientEmail() != null || order.getCustomer() != null,
                order.getFnbFulfillmentStatus(), order.getServedAt(),
                order.getServedByStaff() == null ? null : order.getServedByStaff().getFullName(),
                cart.lines(order), tickets);
    }

    private static void requirePaid(Order order) {
        if (order.getPaymentStatus() == PaymentStatus.REFUNDED) throw conflict("Đơn đã được hoàn tiền, vé không còn hiệu lực");
        if (order.getPaymentStatus() != PaymentStatus.PAID) throw conflict("Chỉ xử lý đơn đã thanh toán");
    }

    @Transactional(readOnly = true)
    public List<Incident> incidents(String email, String role, boolean openOnly) {
        Scope scope = scope(email, role);
        return em.createQuery("""
                from StaffIncident i where i.cinema.id = :cinema and i.kind <> :maintenance
                    and (:open = false or i.resolvedAt is null)
                order by i.id desc
                """, StaffIncident.class).setParameter("cinema", scope.id()).setParameter("open", openOnly)
                .setParameter("maintenance", StaffIncident.Kind.MAINTENANCE)
                .setMaxResults(100).getResultList().stream().map(StaffOperations::incidentOf).toList();
    }

    public Incident report(String email, StaffIncident.Kind kind, String description, Long showtimeId, String orderCode) {
        Scope scope = scope(email, "STAFF");
        if (kind == StaffIncident.Kind.MAINTENANCE) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Yêu cầu bảo trì do Quản lý rạp tiếp nhận");
        }
        StaffIncident incident = new StaffIncident();
        incident.setKind(kind);
        incident.setDescription(description.trim());
        incident.setCinema(scope.cinema());
        incident.setReporter(scope.actor());
        var order = orderCode == null || orderCode.isBlank() ? null : orderFor(scope, orderCode, false);
        var show = showtimeId == null ? null : em.find(Showtime.class, showtimeId);
        if (showtimeId != null && (show == null || !show.getAuditorium().getCinema().getId().equals(scope.id()))) {
            throw missing("Không tìm thấy suất tại rạp của bạn");
        }
        if (order != null && show != null) {
            var orderShow = showtimeFor(order);
            if (orderShow == null || !orderShow.getId().equals(show.getId())) throw conflict("Đơn không thuộc suất được chọn");
        }
        incident.setOrder(order);
        incident.setShowtime(show);
        em.persist(incident);
        return incidentOf(incident);
    }

    public Incident resolve(String email, Long id, String resolution) {
        Scope scope = scope(email, "MANAGER");
        var incident = em.find(StaffIncident.class, id, LockModeType.PESSIMISTIC_WRITE);
        if (incident == null || !incident.getCinema().getId().equals(scope.id())) throw missing("Không tìm thấy sự cố");
        if (incident.getResolvedAt() != null) throw conflict("Sự cố đã được xử lý");
        incident.setResolvedAt(LocalDateTime.now(clock));
        incident.setResolvedBy(scope.actor());
        incident.setResolution(resolution.trim());
        return incidentOf(incident);
    }

    private static Incident incidentOf(StaffIncident incident) {
        return new Incident(incident.getId(), incident.getKind().name(), incident.getDescription(),
                incident.getReporter().getFullName(), incident.getShowtime() == null ? null : incident.getShowtime().getId(),
                incident.getOrder() == null ? null : incident.getOrder().getOrderCode(), incident.getCreatedAt(),
                incident.getResolvedAt(), incident.getResolution());
    }

    @Transactional(readOnly = true)
    public List<Employee> employees(String email) {
        var scope = scope(email, "MANAGER");
        return em.createQuery("""
                from User u where u.assignedCinema.id = :cinema and upper(u.role.roleName) = 'STAFF'
                    and u.status = :status order by u.fullName, u.id
                """, User.class).setParameter("cinema", scope.id()).setParameter("status", UserStatus.ACTIVE)
                .getResultList().stream().map(u -> new Employee(u.getId(), u.getFullName())).toList();
    }

    public Shift assignShift(String email, Long employeeId, LocalDateTime start, LocalDateTime end) {
        Scope scope = scope(email, "MANAGER");
        if (!end.isAfter(start) || Duration.between(start, end).compareTo(Duration.ofHours(24)) > 0) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Ca phải có giờ kết thúc sau giờ bắt đầu và tối đa 24 giờ");
        }
        User employee = em.find(User.class, employeeId, LockModeType.PESSIMISTIC_WRITE);
        if (employee == null || !StaffScope.hasRole(employee, "STAFF") || employee.getStatus() != UserStatus.ACTIVE ||
                employee.getAssignedCinema() == null || !employee.getAssignedCinema().getId().equals(scope.id())) {
            throw missing("Không tìm thấy nhân viên tại rạp của bạn");
        }
        long overlap = em.createQuery("""
                select count(s) from StaffShift s where s.staff.id = :employee and s.shiftStart < :end and s.shiftEnd > :start
                    and s.status <> :absent
                """, Long.class).setParameter("employee", employeeId).setParameter("start", start)
                .setParameter("end", end).setParameter("absent", ShiftStatus.ABSENT).getSingleResult();
        if (overlap > 0) throw conflict("Nhân viên đã có ca trùng giờ");
        var shift = new StaffShift();
        shift.setStaff(employee);
        shift.setCinema(scope.cinema());
        shift.setAssignedByManager(scope.actor());
        shift.setShiftStart(start);
        shift.setShiftEnd(end);
        em.persist(shift);
        audit(scope, "ASSIGN_SHIFT", "StaffShift", shift.getId());
        return shiftOf(shift, LocalDateTime.now(clock));
    }

    public Shift confirmShift(String email, Long shiftId, BigDecimal requestedOpeningCash) {
        Scope scope = scope(email, "STAFF");
        StaffShift shift = lockStaffShift(scope, shiftId);
        LocalDateTime now = LocalDateTime.now(clock);
        if (shift.getStatus() != ShiftStatus.SCHEDULED || shift.getActualStart() != null || shift.getClosedAt() != null) {
            throw conflict("Ca này đã được xác nhận hoặc đã kết thúc");
        }
        if (now.isBefore(shift.getShiftStart().minusMinutes(30))) throw conflict("Chỉ xác nhận ca trước giờ bắt đầu tối đa 30 phút");
        if (!now.isBefore(shift.getShiftEnd())) throw conflict("Ca đã hết giờ, không thể xác nhận bắt đầu");
        BigDecimal opening = requestedOpeningCash == null ? BigDecimal.ZERO : requestedOpeningCash;
        StaffShift previous = em.createQuery("""
                from StaffShift s where s.handedOverToShift.id = :next and s.cinema.id = :cinema
                """, StaffShift.class).setParameter("next", shiftId).setParameter("cinema", scope.id())
                .setLockMode(LockModeType.PESSIMISTIC_WRITE).getResultList().stream().findFirst().orElse(null);
        if (previous != null) {
            if (previous.getStatus() != ShiftStatus.COMPLETED || previous.getClosingCash() == null) {
                throw conflict("Ca trước chưa hoàn tất bàn giao");
            }
            opening = previous.getClosingCash();
        }
        shift.setActualStart(now);
        shift.setConfirmedBy(scope.actor());
        shift.setOpeningCash(opening);
        shift.setStatus(ShiftStatus.IN_PROGRESS);
        audit(scope, "CONFIRM_SHIFT", "StaffShift", shiftId);
        return shiftOf(shift, now);
    }

    public Shift handoffShift(String email, Long shiftId, BigDecimal actualCash, Long nextShiftId, String note) {
        Scope scope = scope(email, "STAFF");
        StaffShift shift = lockStaffShift(scope, shiftId);
        LocalDateTime now = LocalDateTime.now(clock);
        if (shift.getStatus() != ShiftStatus.IN_PROGRESS || shift.getActualStart() == null || shift.getClosedAt() != null) {
            throw conflict("Chỉ bàn giao ca đã xác nhận đang làm");
        }
        if (actualCash == null || actualCash.signum() < 0) throw bad("Nhập số tiền thực tế trong quỹ");
        BigDecimal opening = shift.getOpeningCash() == null ? BigDecimal.ZERO : shift.getOpeningCash();
        BigDecimal cashSales = shiftCash(shift.getId());
        BigDecimal difference = actualCash.subtract(opening.add(cashSales));
        if (difference.signum() != 0 && (note == null || note.isBlank())) throw bad("Nhập ghi chú cho khoản chênh lệch");

        StaffShift next = null;
        if (nextShiftId != null) {
            next = em.createQuery("""
                    from StaffShift s where s.id = :id and s.cinema.id = :cinema
                    """, StaffShift.class).setParameter("id", nextShiftId).setParameter("cinema", scope.id())
                    .setLockMode(LockModeType.PESSIMISTIC_WRITE).getResultList().stream().findFirst()
                    .orElseThrow(() -> missing("Không tìm thấy ca kế tiếp tại rạp"));
            if (next.getStaff().getId().equals(scope.actor().getId()) || next.getStatus() != ShiftStatus.SCHEDULED
                    || next.getClosedAt() != null || next.getShiftStart().isAfter(now.plusHours(12))) {
                throw conflict("Chọn ca sắp tới của nhân viên khác để bàn giao");
            }
            long alreadyLinked = em.createQuery("select count(s) from StaffShift s where s.handedOverToShift.id = :next and s.id <> :id", Long.class)
                    .setParameter("next", nextShiftId).setParameter("id", shiftId).getSingleResult();
            if (alreadyLinked > 0) throw conflict("Ca kế tiếp đã nhận bàn giao từ ca khác");
        }

        shift.setClosingCash(actualCash);
        shift.setClosingNote(note == null || note.isBlank() ? null : note.trim());
        shift.setHandoffNote(note == null || note.isBlank() ? null : note.trim());
        shift.setHandedOverToShift(next);
        shift.setClosedAt(now);
        shift.setClosedBy(scope.actor());
        shift.setStatus(ShiftStatus.COMPLETED);
        audit(scope, "HANDOFF_SHIFT", "StaffShift", shiftId);
        return shiftOf(shift, now);
    }

    private StaffShift lockStaffShift(Scope scope, Long shiftId) {
        return em.createQuery("""
                from StaffShift s where s.id = :id and s.cinema.id = :cinema and s.staff.id = :staff
                """, StaffShift.class).setParameter("id", shiftId).setParameter("cinema", scope.id())
                .setParameter("staff", scope.actor().getId()).setLockMode(LockModeType.PESSIMISTIC_WRITE)
                .getResultList().stream().findFirst().orElseThrow(() -> missing("Không tìm thấy ca của bạn"));
    }

    @Transactional(readOnly = true)
    public List<Shift> managerShifts(String email) {
        var scope = scope(email, "MANAGER");
        var now = LocalDateTime.now(clock);
        return em.createQuery("from StaffShift s where s.cinema.id = :cinema and s.shiftEnd >= :min order by s.shiftStart", StaffShift.class)
                .setParameter("cinema", scope.id()).setParameter("min", now.minusDays(1))
                .setMaxResults(100).getResultList().stream().map(s -> shiftOf(s, now)).toList();
    }

    @Transactional(readOnly = true)
    public Handoff handoff(String email, Long shiftId) {
        var scope = scope(email, "STAFF");
        var now = LocalDateTime.now(clock);
        var day = now.toLocalDate().atStartOfDay();
        var shifts = em.createQuery("""
                from StaffShift s where s.cinema.id = :cinema and s.staff.id = :staff and s.shiftEnd >= :min
                order by s.shiftStart
                """, StaffShift.class).setParameter("cinema", scope.id()).setParameter("staff", scope.actor().getId())
                .setParameter("min", day.minusDays(7)).setMaxResults(60).getResultList();
        var shift = shiftId == null ? shifts.stream().filter(s -> s.getStatus() == ShiftStatus.IN_PROGRESS)
                .findFirst().orElseGet(() -> shifts.stream().filter(s -> s.getStatus() == ShiftStatus.SCHEDULED && !now.isAfter(s.getShiftEnd()))
                        .findFirst().orElse(null)) : shifts.stream().filter(s -> s.getId().equals(shiftId)).findFirst()
                .orElseThrow(() -> missing("Không tìm thấy ca của bạn"));
        LocalDateTime since = shift == null ? day : shift.getActualStart() == null ? shift.getShiftStart() : shift.getActualStart();
        LocalDateTime until = shift == null ? day.plusDays(1) : shift.getClosedAt() != null ? shift.getClosedAt()
                : shift.getShiftEnd().isBefore(now) ? now : shift.getShiftEnd();
        long scans = em.createQuery("""
                select count(t) from Ticket t where t.order.cinema.id = :cinema and t.checkedInByStaff.id = :staff
                    and t.checkedInAt >= :since and t.checkedInAt < :until
                """, Long.class).setParameter("cinema", scope.id()).setParameter("staff", scope.actor().getId())
                .setParameter("since", since).setParameter("until", until).getSingleResult();
        long counterOrders = em.createQuery("""
                select count(distinct o.id) from Payment p join p.order o
                where o.cinema.id = :cinema and o.staff.id = :staff and o.paymentStatus = :paid
                    and o.orderChannel = :channel and p.status = 'SUCCESS' and p.paidAt >= :since and p.paidAt < :until
                """, Long.class).setParameter("cinema", scope.id()).setParameter("staff", scope.actor().getId())
                .setParameter("since", since).setParameter("until", until).setParameter("paid", PaymentStatus.PAID)
                .setParameter("channel", OrderChannel.POS_COUNTER).getSingleResult();
        long combosPending = em.createQuery("""
                select count(o) from Order o where o.cinema.id = :cinema and o.paymentStatus = :paid
                and o.fnbFulfillmentStatus = :pending
                """, Long.class).setParameter("cinema", scope.id()).setParameter("paid", PaymentStatus.PAID)
                .setParameter("pending", FnbStatus.UNCLAIMED).getSingleResult();
        long openIncidents = em.createQuery("select count(i) from StaffIncident i where i.cinema.id = :cinema and i.resolvedAt is null", Long.class)
                .setParameter("cinema", scope.id()).getSingleResult();
        var nextShifts = em.createQuery("""
                from StaffShift s where s.cinema.id = :cinema and s.staff.id <> :staff
                    and s.status = :scheduled and s.shiftEnd > :now and s.shiftStart <= :until
                order by s.shiftStart, s.id
                """, StaffShift.class).setParameter("cinema", scope.id()).setParameter("staff", scope.actor().getId())
                .setParameter("scheduled", ShiftStatus.SCHEDULED).setParameter("now", now.minusHours(2))
                .setParameter("until", now.plusHours(12)).setMaxResults(50).getResultList().stream()
                .map(s -> shiftOf(s, now)).toList();
        StaffShift incoming = shift == null ? null : em.createQuery("""
                from StaffShift s where s.handedOverToShift.id = :next and s.cinema.id = :cinema
                """, StaffShift.class).setParameter("next", shift.getId()).setParameter("cinema", scope.id())
                .getResultList().stream().findFirst().orElse(null);
        BigDecimal countedRevenue = shift == null || shift.getTotalPosRevenue() == null ? BigDecimal.ZERO : shift.getTotalPosRevenue();
        BigDecimal cashSales = shift == null ? BigDecimal.ZERO : shiftCash(shift.getId());
        return new Handoff(shifts.stream().map(s -> shiftOf(s, now)).toList(), nextShifts,
                shift == null ? null : shiftOf(shift, now), incoming == null ? null : shiftOf(incoming, now),
                countedRevenue, cashSales, scans, counterOrders, combosPending, openIncidents);
    }

    private static Shift shiftOf(StaffShift s, LocalDateTime now) {
        String status = s.getStatus().name();
        if (s.getStatus() == ShiftStatus.SCHEDULED && !now.isBefore(s.getShiftEnd())) status = "MISSED_CONFIRMATION";
        else if (s.getStatus() == ShiftStatus.SCHEDULED && !now.isBefore(s.getShiftStart())) status = "AWAITING_CONFIRMATION";
        else if (s.getStatus() == ShiftStatus.IN_PROGRESS && !now.isBefore(s.getShiftEnd())) status = "AWAITING_HANDOFF";
        return new Shift(s.getId(), s.getStaff().getId(), s.getStaff().getFullName(), s.getShiftStart(),
                s.getShiftEnd(), status, s.getTotalPosRevenue() == null ? BigDecimal.ZERO : s.getTotalPosRevenue(),
                s.getActualStart(), s.getClosedAt(), s.getOpeningCash(), s.getClosingCash(),
                s.getConfirmedBy() == null ? null : s.getConfirmedBy().getFullName(),
                s.getClosedBy() == null ? null : s.getClosedBy().getFullName(),
                s.getHandedOverToShift() == null ? null : s.getHandedOverToShift().getId(),
                s.getHandedOverToShift() == null ? null : s.getHandedOverToShift().getStaff().getFullName(), s.getHandoffNote());
    }

    private BigDecimal shiftCash(Long id) {
        return em.createQuery("""
                select coalesce(sum(p.amount), 0) from Payment p where p.order.shift.id = :shift
                    and p.status = 'SUCCESS' and p.paymentMethod = 'CASH_AT_COUNTER'
                """, BigDecimal.class).setParameter("shift", id).getSingleResult();
    }

    private void audit(Scope scope, String action, String type, Long id) {
        AuditLog entry = new AuditLog();
        entry.setActorUser(scope.actor());
        entry.setCinema(scope.cinema());
        entry.setAction(action);
        entry.setEntityName(type);
        entry.setEntityId(id);
        em.persist(entry);
    }

    private static ResponseStatusException missing(String text) { return new ResponseStatusException(HttpStatus.NOT_FOUND, text); }
    private static ResponseStatusException conflict(String text) { return new ResponseStatusException(HttpStatus.CONFLICT, text); }
    private static ResponseStatusException bad(String text) { return new ResponseStatusException(HttpStatus.BAD_REQUEST, text); }
}
