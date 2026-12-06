package com.example.bbcinema.service;

import com.example.bbcinema.dto.RegisterRequest;
import com.example.bbcinema.dto.CinemaDtos.AuditoriumRequest;
import com.example.bbcinema.dto.CinemaDtos.GenerateSeatsRequest;
import com.example.bbcinema.dto.ShowtimeDtos.ShowtimeRequest;
import com.example.bbcinema.dto.ShowtimeDtos.ShowtimeResponse;
import com.example.bbcinema.dto.ShowtimeDtos.PriceInput;
import com.example.bbcinema.dto.SeatLayoutDtos.CopyLayoutRequest;
import com.example.bbcinema.dto.SeatLayoutDtos.LayoutResponse;
import com.example.bbcinema.dto.SeatLayoutDtos.SaveLayoutRequest;
import com.example.bbcinema.enums.*;
import com.example.bbcinema.model.booking.*;
import com.example.bbcinema.model.cinema.*;
import com.example.bbcinema.model.fnb.CinemaInventory;
import com.example.bbcinema.model.management.*;
import com.example.bbcinema.model.movie.Movie;
import com.example.bbcinema.model.movie.Showtime;
import com.example.bbcinema.model.user.User;
import com.example.bbcinema.repository.UserRepository;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.persistence.*;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.*;
import java.util.*;

@Service
@Transactional
public class ManagerOperationsService {
    private final UserRepository users;
    private final ObjectMapper mapper;
    private final Clock clock;
    private final ShowtimeManagementService showtimeManagement;
    private final AuthService accounts;
    private final CinemaManagementService cinemaManagement;
    private final SeatLayoutService seatLayouts;

    @PersistenceContext
    private EntityManager em;

    public ManagerOperationsService(UserRepository users, ObjectMapper mapper, Clock clock, ShowtimeManagementService showtimeManagement,
                                    AuthService accounts, CinemaManagementService cinemaManagement, SeatLayoutService seatLayouts) {
        this.users = users;
        this.mapper = mapper;
        this.clock = clock;
        this.showtimeManagement = showtimeManagement;
        this.accounts = accounts;
        this.cinemaManagement = cinemaManagement;
        this.seatLayouts = seatLayouts;
    }

    private record Scope(User actor, Cinema cinema) { Long id() { return cinema.getId(); } }
    public record Screening(Long id, Long movieId, String film, Long roomId, String room, LocalDateTime start,
                            LocalDateTime end, ShowtimeStatus status, long capacity, long sold, long checkedIn,
                            long assignedStaff, List<String> alerts, BigDecimal basePrice, String format) {}
    public record Room(Long id, String name, AuditoriumStatus status, long available, long blocked, long broken,
                       int rows, int cols) {}
    public record SeatItem(Long id, String label, SeatStatus status) {}
    public record SeatImpact(String state, String orderCode, Long showtimeId, String film, LocalDateTime start,
                             LocalDateTime expiresAt) {}
    public record Check(Long id, String code, String orderCode, String seat, String staff,
                        LocalDateTime checkedAt, boolean demo) {}
    public record Stock(Long id, String name, String sku, String category, BigDecimal price, String saleStatus,
                        int available, long reserved) {}
    public record Delivery(String code, String film, String products, String state, LocalDateTime servedAt, String staff,
                           boolean demo) {}
    public record RevenuePoint(LocalDate date, BigDecimal total) {}
    public record Overview(LocalDate date, List<Screening> showtimes, List<Room> rooms, long sold, long checkedIn,
                           long notDelivered, long incidents, long olderIncidents, long upcoming,
                           BigDecimal dailyRevenue, BigDecimal monthlyRevenue, BigDecimal ticketRevenue,
                           BigDecimal foodRevenue, long customers, List<RevenuePoint> revenueTrend) {}
    public record ShiftDetails(Long id, Long employeeId, String employee, LocalDateTime start, LocalDateTime end,
                               String status, BigDecimal opening, BigDecimal cashSales, BigDecimal expected,
                               BigDecimal actual, BigDecimal difference, LocalDateTime actualStart, LocalDateTime closedAt,
                               String confirmedBy, String note, String closedBy, BigDecimal totalRevenue,
                               String handoffToEmployee, String handoffNote, long carryover) {}
    public record ReportRow(String code, Long showtimeId, String film, String room, LocalDateTime start, String channel,
                            String staff, Long shiftId, LocalDateTime paidAt, long tickets, String method,
                            BigDecimal amount, BigDecimal products, BigDecimal discount, boolean simulated) {}
    public record Report(List<ReportRow> rows, long tickets, long capacity, long checkedIn, long occupancyPercent,
                         BigDecimal cash, BigDecimal otherRevenue, BigDecimal simulated, BigDecimal comboSubtotal,
                         BigDecimal simulatedComboSubtotal, RefundSummary refunds) {}
    /** Refunds made in the period: refunded orders leave the revenue rows; the fees kept are listed here. */
    public record RefundSummary(long orders, BigDecimal refunded, BigDecimal retainedFees, List<RefundRow> rows) {}
    public record RefundRow(String code, String kind, int percent, BigDecimal amount, BigDecimal fee, String method,
                            String reason, String requestedBy, LocalDateTime createdAt) {}
    public record Entry(Long id, String actor, String action, String entity, Long entityId, LocalDateTime time, String detail) {}
    public record EmployeeView(Long id, String name, String email, String phone, String status, String position,
                               LocalDateTime createdAt) {}
    public record EmployeeActivity(LocalDateTime time, String kind, String details, String reference, BigDecimal amount) {}
    public record StaffRevenue(Long employeeId, String employee, long orders, BigDecimal revenue) {}
    public record CounterRevenue(List<StaffRevenue> employees, long orders, BigDecimal total) {}
    public record SeatTypeChoice(Integer id, String name, Integer seatSpan, BigDecimal surcharge) {}
    public record MovieChoice(Long id, String title, Integer durationMinutes, String ageRating) {}
    public record ScheduleOptions(List<MovieChoice> movies, List<Room> rooms, List<SeatTypeChoice> seatTypes) {}
    public record Maintenance(Long id, String room, String description, String status, BigDecimal cost,
                              String reporter, LocalDateTime createdAt, LocalDateTime closedAt, String resolution) {}
    private record RevenueSummary(BigDecimal total, BigDecimal tickets, BigDecimal products, Set<Long> customers) {}

    private Scope manager(String email) {
        User actor = users.findByEmailIgnoreCase(email).orElseThrow(() -> missing("Không tìm thấy tài khoản"));
        return new Scope(actor, StaffScope.require(actor, "MANAGER"));
    }

    private LocalDateTime now() { return LocalDateTime.now(clock); }

    @Transactional(readOnly = true)
    public Overview overview(String email, LocalDate day) {
        var scope = manager(email);
        if (day == null) day = now().toLocalDate();
        var showtimes = screenings(scope, day, day);
        long open = incidentCount(scope, null), older = incidentCount(scope, day.atStartOfDay());
        long deliveries = em.createQuery("""
                select count(o) from Order o where o.cinema.id = :cinema and o.paymentStatus = :paid and o.fnbFulfillmentStatus = :state
                """, Long.class).setParameter("cinema", scope.id()).setParameter("paid", PaymentStatus.PAID)
                .setParameter("state", FnbStatus.UNCLAIMED).getSingleResult();
        var current = now();
        LocalDate firstOfMonth = day.withDayOfMonth(1);
        RevenueSummary daily = revenueBetween(scope, day, day.plusDays(1));
        RevenueSummary month = revenueBetween(scope, firstOfMonth, firstOfMonth.plusMonths(1));
        Map<LocalDate, BigDecimal> byDate = new HashMap<>();
        em.createQuery("""
                select p.paidAt, p.amount from Order o join Payment p on p.order.id = o.id
                where o.cinema.id = :cinema and o.paymentStatus = :paid and p.status = 'SUCCESS'
                    and p.paidAt >= :from and p.paidAt < :to
                    and not exists (select 1 from Payment q where q.order.id = o.id and q.status = 'SUCCESS' and q.id < p.id)
                """, Object[].class).setParameter("cinema", scope.id()).setParameter("paid", PaymentStatus.PAID)
                .setParameter("from", firstOfMonth.atStartOfDay()).setParameter("to", firstOfMonth.plusMonths(1).atStartOfDay())
                .getResultList().forEach(row -> {
                    LocalDate paidDate = ((LocalDateTime) row[0]).toLocalDate();
                    byDate.merge(paidDate, (BigDecimal) row[1], BigDecimal::add);
                });
        List<RevenuePoint> trend = firstOfMonth.datesUntil(firstOfMonth.plusMonths(1))
                .map(date -> new RevenuePoint(date, byDate.getOrDefault(date, BigDecimal.ZERO))).toList();
        return new Overview(day, showtimes, rooms(scope), showtimes.stream().mapToLong(Screening::sold).sum(),
                showtimes.stream().mapToLong(Screening::checkedIn).sum(), deliveries, open, older,
                showtimes.stream().filter(s -> s.status != ShowtimeStatus.CANCELLED && s.start.isAfter(current)).count(),
                daily.total(), month.total(), daily.tickets(), daily.products(), daily.customers().size(), trend);
    }

    private RevenueSummary revenueBetween(Scope scope, LocalDate from, LocalDate to) {
        BigDecimal total = BigDecimal.ZERO, tickets = BigDecimal.ZERO, products = BigDecimal.ZERO;
        Set<Long> customers = new HashSet<>();
        for (Object[] row : em.createQuery("""
                select p.amount, o.ticketSubtotal, o.productSubtotal, customer.id
                from Order o join Payment p on p.order.id = o.id left join o.customer customer
                where o.cinema.id = :cinema and o.paymentStatus = :paid and p.status = 'SUCCESS'
                    and p.paidAt >= :from and p.paidAt < :to
                    and not exists (select 1 from Payment q where q.order.id = o.id and q.status = 'SUCCESS' and q.id < p.id)
                """, Object[].class).setParameter("cinema", scope.id()).setParameter("paid", PaymentStatus.PAID)
                .setParameter("from", from.atStartOfDay()).setParameter("to", to.atStartOfDay()).getResultList()) {
            total = total.add((BigDecimal) row[0]);
            tickets = tickets.add((BigDecimal) row[1]);
            products = products.add((BigDecimal) row[2]);
            if (row[3] instanceof Long customerId) customers.add(customerId);
        }
        return new RevenueSummary(total, tickets, products, customers);
    }

    @Transactional(readOnly = true)
    public List<EmployeeView> employees(String email) {
        Scope scope = manager(email);
        return em.createQuery("""
                from User u where u.assignedCinema.id = :cinema and upper(u.role.roleName) = 'STAFF' and u.status in :statuses
                order by u.fullName, u.id
                """, User.class).setParameter("cinema", scope.id()).setParameter("statuses", List.of(UserStatus.ACTIVE, UserStatus.LOCKED)).getResultList().stream()
                .map(ManagerOperationsService::employeeView).toList();
    }

    public EmployeeView createEmployee(String email, String name, String employeeEmail, String phone,
                                       String password, String position) {
        Scope scope = manager(email);
        requirePosition(position);
        var created = accounts.createEmployee(new RegisterRequest(name, employeeEmail, phone, password, password),
                AuthService.EmployeeRole.STAFF, scope.cinema());
        User employee = em.find(User.class, created.id(), LockModeType.PESSIMISTIC_WRITE);
        employee.setWorkPosition(position.trim());
        audit(scope, "CREATE_STAFF", "User", employee.getId(), Map.of("position", employee.getWorkPosition()));
        return employeeView(employee);
    }

    public EmployeeView updateEmployee(String email, Long id, String name, String phone, String position) {
        Scope scope = manager(email);
        User employee = employee(scope, id, true);
        if (users.existsByPhoneAndIdNot(phone.trim(), id)) throw conflict("Số điện thoại đã được tài khoản khác sử dụng");
        requirePosition(position);
        Map<String, String> before = Map.of("name", employee.getFullName(), "phone", employee.getPhone(),
                "position", Objects.toString(employee.getWorkPosition(), ""));
        employee.setFullName(name.trim());
        employee.setPhone(phone.trim());
        employee.setWorkPosition(position.trim());
        audit(scope, "UPDATE_STAFF", "User", id, Map.of("before", before, "name", employee.getFullName(),
                "phone", employee.getPhone(), "position", employee.getWorkPosition()));
        return employeeView(employee);
    }

    public EmployeeView setEmployeeStatus(String email, Long id, UserStatus status) {
        Scope scope = manager(email);
        if (status != UserStatus.ACTIVE && status != UserStatus.LOCKED) throw bad("Chỉ có thể mở hoặc khóa tài khoản nhân viên");
        User employee = employee(scope, id, true);
        UserStatus previous = employee.getStatus();
        employee.setStatus(status);
        audit(scope, status == UserStatus.ACTIVE ? "UNLOCK_STAFF" : "LOCK_STAFF", "User", id,
                Map.of("from", previous, "to", status));
        return employeeView(employee);
    }

    private User employee(Scope scope, Long id, boolean lock) {
        User employee = em.createQuery("""
                from User u where u.id = :id and u.assignedCinema.id = :cinema and upper(u.role.roleName) = 'STAFF'
                    and u.status in :statuses
                """, User.class).setParameter("id", id).setParameter("cinema", scope.id())
                .setParameter("statuses", List.of(UserStatus.ACTIVE, UserStatus.LOCKED)).getResultList().stream()
                .findFirst().orElseThrow(() -> missing("Không tìm thấy nhân viên tại rạp này"));
        return lock ? em.find(User.class, employee.getId(), LockModeType.PESSIMISTIC_WRITE) : employee;
    }

    private static void requirePosition(String position) {
        if (position == null || position.isBlank() || position.trim().length() > 80) throw bad("Vị trí làm việc không hợp lệ");
    }

    private static EmployeeView employeeView(User user) {
        return new EmployeeView(user.getId(), user.getFullName(), user.getEmail(), user.getPhone(),
                user.getStatus().name(), user.getWorkPosition(), user.getCreatedAt());
    }

    @Transactional(readOnly = true)
    public List<EmployeeActivity> employeeActivity(String email, Long id, LocalDate from, LocalDate to) {
        Scope scope = manager(email);
        employee(scope, id, false);
        validateReportRange(from, to);
        List<EmployeeActivity> result = new ArrayList<>();
        em.createQuery("""
                select l from AuditLog l join fetch l.actorUser where l.actorUser.id = :employee and l.cinema.id = :cinema
                    and l.createdAt >= :from and l.createdAt < :to order by l.createdAt desc, l.id desc
                """, AuditLog.class).setParameter("employee", id).setParameter("cinema", scope.id())
                .setParameter("from", from.atStartOfDay()).setParameter("to", to.plusDays(1).atStartOfDay())
                .setMaxResults(100).getResultList().forEach(row -> result.add(new EmployeeActivity(row.getCreatedAt(),
                        row.getAction(), row.getEntityName(), "#" + row.getEntityId(), null)));
        em.createQuery("""
                select p.paidAt, o.orderCode, o.orderChannel, p.amount from Order o join Payment p on p.order.id = o.id
                where o.staff.id = :employee and o.cinema.id = :cinema and o.paymentStatus = :paid and p.status = 'SUCCESS'
                    and p.paidAt >= :from and p.paidAt < :to
                    and not exists (select 1 from Payment q where q.order.id = o.id and q.status = 'SUCCESS' and q.id < p.id)
                order by p.paidAt desc
                """, Object[].class).setParameter("employee", id).setParameter("cinema", scope.id())
                .setParameter("paid", PaymentStatus.PAID).setParameter("from", from.atStartOfDay())
                .setParameter("to", to.plusDays(1).atStartOfDay()).setMaxResults(100).getResultList().forEach(row ->
                        result.add(new EmployeeActivity((LocalDateTime) row[0], "Giao dịch", textChannel((OrderChannel) row[2]),
                                (String) row[1], (BigDecimal) row[3])));
        return result.stream().sorted(Comparator.comparing(EmployeeActivity::time).reversed()).limit(150).toList();
    }

    private static String textChannel(OrderChannel channel) { return channel == OrderChannel.POS_COUNTER ? "Bán tại quầy" : "Đặt trực tuyến"; }

    @Transactional(readOnly = true)
    public ScheduleOptions scheduleOptions(String email) {
        Scope scope = manager(email);
        List<MovieChoice> movies = em.createQuery("""
                from Movie m where m.status in :statuses and m.durationMinutes between 1 and 600 order by m.title, m.id
                """, Movie.class).setParameter("statuses", List.of(MovieStatus.COMING_SOON, MovieStatus.NOW_SHOWING))
                .getResultList().stream().map(m -> new MovieChoice(m.getId(), m.getTitle(), m.getDurationMinutes(), m.getAgeRating())).toList();
        List<SeatTypeChoice> types = em.createQuery("from SeatType t order by t.id", SeatType.class).getResultList().stream()
                .map(t -> new SeatTypeChoice(t.getId(), t.getTypeName(), t.getSeatSpan(), t.getDefaultSurcharge())).toList();
        return new ScheduleOptions(movies, rooms(scope), types);
    }

    public ShowtimeResponse createShowtime(String email, ShowtimeRequest request) {
        Scope scope = manager(email);
        if (!scope.id().equals(request.cinemaId())) throw missing("Không thể tạo suất ngoài rạp được phân công");
        room(scope, request.auditoriumId(), false);
        var managerRequest = new ShowtimeRequest(request.movieId(), scope.id(), request.auditoriumId(), request.startTime(),
                request.basePrice(), roomPrices(request.auditoriumId(), request.basePrice()), request.format());
        var created = showtimeManagement.createShowtime(managerRequest);
        audit(scope, "CREATE_SHOWTIME", "Showtime", created.id(), Map.of("movie", created.movieTitle(), "room", created.auditoriumName(),
                "start", created.startTime().toString()));
        return created;
    }

    /**
     * Quản lý sửa thẳng suất của rạp mình (không qua Admin duyệt). Suất chưa có vé/ghế giữ: đổi được phim, phòng, giờ, giá.
     * Suất đã có vé hoặc ghế đang giữ: chỉ dời giờ trong cùng phòng, bắt buộc có lý do, khách nhận thông báo đổi giờ.
     */
    public ShowtimeResponse editShowtime(String email, Long id, Long movieId, Long roomId, LocalDateTime start,
                                         BigDecimal basePrice, String format, String reason) {
        Scope scope = manager(email);
        Object[] current = em.createQuery("""
                select s.movie.id, s.auditorium.id, s.startTime, s.basePrice, s.format from Showtime s
                where s.id = :id and s.auditorium.cinema.id = :cinema
                """, Object[].class).setParameter("id", id).setParameter("cinema", scope.id()).getResultList().stream().findFirst()
                .orElseThrow(() -> missing("Không tìm thấy suất chiếu tại rạp này"));
        room(scope, roomId, false);
        Long oldRoom = (Long) current[1];
        LocalDateTime oldStart = (LocalDateTime) current[2];
        BigDecimal oldPrice = (BigDecimal) current[3];
        String oldFormat = TicketPricing.normalizeFormat((String) current[4]);
        String why = reason == null ? "" : reason.trim();
        ShowtimeResponse saved;
        if (showtimeManagement.hasBookings(id)) {
            boolean sameFormat = format == null || TicketPricing.normalizeFormat(format).equals(oldFormat);
            if (!movieId.equals(current[0]) || !roomId.equals(oldRoom) || !sameFormat
                    || (basePrice != null && basePrice.compareTo(oldPrice) != 0)) {
                throw conflict("Suất đã có vé hoặc ghế đang giữ nên chỉ dời được giờ trong cùng phòng; không đổi phim, phòng, định dạng hay giá");
            }
            if (start.equals(oldStart)) throw bad("Giờ mới trùng giờ hiện tại của suất");
            if (why.isEmpty()) throw bad("Suất đã có vé: hãy nhập lý do dời giờ (khách sẽ nhận thông báo)");
            saved = showtimeManagement.reschedule(id, scope.id(), oldStart, start);
        } else {
            BigDecimal price = basePrice == null ? oldPrice : basePrice;
            // Chỉ kéo đổi giờ/phim trong cùng phòng thì giữ nguyên bảng giá đang có; đổi phòng hoặc nhập giá mới thì tính lại như khi tạo suất.
            List<PriceInput> prices = basePrice == null && roomId.equals(oldRoom) ? currentPrices(id) : roomPrices(roomId, price);
            saved = showtimeManagement.updateShowtime(id, new ShowtimeRequest(movieId, scope.id(), roomId, start, price, prices,
                    format == null ? oldFormat : format));
        }
        audit(scope, "UPDATE_SHOWTIME", "Showtime", id, Map.of("movie", saved.movieTitle(), "room", saved.auditoriumName(),
                "oldStart", oldStart.toString(), "start", saved.startTime().toString(), "reason", why));
        return saved;
    }

    /** Giá từng loại ghế có trong phòng = giá ghế thường × số ô + phụ thu (cùng công thức với trang Admin). */
    private List<PriceInput> roomPrices(Long roomId, BigDecimal basePrice) {
        return em.createQuery("""
                select distinct t from Seat s join s.seatType t where s.auditorium.id = :room and s.status <> :aisle order by t.id
                """, SeatType.class).setParameter("room", roomId).setParameter("aisle", SeatStatus.AISLE)
                .getResultList().stream().map(type -> new PriceInput(type.getId(), TicketPricing.seatPrice(basePrice, type))).toList();
    }

    private List<PriceInput> currentPrices(Long showtimeId) {
        return em.createQuery("select p.seatType.id, p.price from ShowtimePrice p where p.showtime.id = :id order by p.seatType.id", Object[].class)
                .setParameter("id", showtimeId).getResultList().stream().map(row -> new PriceInput((Integer) row[0], (BigDecimal) row[1])).toList();
    }

    public ShowtimeResponse updateShowtimeStatus(String email, Long id, ShowtimeStatus status) {
        Scope scope = manager(email);
        em.createQuery("select s.id from Showtime s where s.id = :id and s.auditorium.cinema.id = :cinema", Long.class)
                .setParameter("id", id).setParameter("cinema", scope.id()).getResultList().stream().findFirst()
                .orElseThrow(() -> missing("Không tìm thấy suất chiếu tại rạp này"));
        var updated = showtimeManagement.updateStatus(id, new com.example.bbcinema.dto.ShowtimeDtos.StatusRequest(status));
        audit(scope, "SHOWTIME_STATUS", "Showtime", id, Map.of("status", status));
        return updated;
    }

    public Room createRoom(String email, String name, int rows, int cols, int defaultSeatTypeId) {
        Scope scope = manager(email);
        var created = cinemaManagement.createAuditorium(scope.id(), new AuditoriumRequest(name, rows, cols, AuditoriumStatus.ACTIVE));
        cinemaManagement.generateSeats(created.id(), new GenerateSeatsRequest(defaultSeatTypeId, Map.of()));
        audit(scope, "CREATE_ROOM", "Auditorium", created.id(), Map.of("name", created.name(), "rows", rows, "cols", cols));
        return rooms(scope).stream().filter(room -> room.id().equals(created.id())).findFirst().orElseThrow();
    }

    /** The admin seat-layout editor, limited to rooms of the manager's own cinema (same lock rules as admin). */
    @Transactional(readOnly = true)
    public LayoutResponse roomLayout(String email, Long id) {
        room(manager(email), id, false);
        return seatLayouts.getLayout(id);
    }

    public LayoutResponse saveRoomLayout(String email, Long id, SaveLayoutRequest body) {
        Scope scope = manager(email);
        room(scope, id, false);
        LayoutResponse saved = seatLayouts.saveLayout(id, body);
        audit(scope, "ROOM_LAYOUT", "Auditorium", id, Map.of("rows", saved.totalRows(), "cols", saved.totalCols(), "seats", saved.seats().size()));
        return saved;
    }

    /** Copies a room's saved layout into a new room of the same cinema, like the admin editor's "Nhân bản". */
    public LayoutResponse copyRoomLayout(String email, Long id, String name) {
        Scope scope = manager(email);
        room(scope, id, false);
        LayoutResponse copy = seatLayouts.copyLayout(id, new CopyLayoutRequest(scope.id(), name));
        audit(scope, "COPY_ROOM", "Auditorium", copy.auditoriumId(), Map.of("from", id, "name", copy.auditoriumName()));
        return copy;
    }

    public Room renameRoom(String email, Long id, String name) {
        Scope scope = manager(email);
        if (name == null || name.isBlank() || name.trim().length() > 100) throw bad("Tên phòng không hợp lệ");
        Auditorium room = room(scope, id, true);
        long duplicate = em.createQuery("""
                select count(a) from Auditorium a where a.cinema.id = :cinema and lower(a.name) = lower(:name) and a.id <> :id
                """, Long.class).setParameter("cinema", scope.id()).setParameter("name", name.trim()).setParameter("id", id).getSingleResult();
        if (duplicate > 0) throw conflict("Tên phòng đã được sử dụng tại rạp này");
        String previous = room.getName();
        room.setName(name.trim());
        audit(scope, "ROOM_RENAME", "Auditorium", id, Map.of("from", previous, "to", room.getName()));
        return rooms(scope).stream().filter(item -> item.id().equals(id)).findFirst().orElseThrow();
    }

    @Transactional(readOnly = true)
    public List<Screening> schedule(String email, LocalDate from) {
        return screenings(manager(email), from, from.plusDays(6));
    }

    private List<Showtime> shows(Scope scope, LocalDate from, LocalDate to, boolean boundary) {
        return em.createQuery("""
                select s from Showtime s join fetch s.movie join fetch s.auditorium a
                 where a.cinema.id = :cinema and s.startTime >= :from and s.startTime < :to order by s.startTime, s.id
                """, Showtime.class).setParameter("cinema", scope.id())
                .setParameter("from", (boundary ? from.minusDays(1) : from).atStartOfDay())
                .setParameter("to", (boundary ? to.plusDays(2) : to.plusDays(1)).atStartOfDay()).getResultList();
    }

    private List<Screening> screenings(Scope scope, LocalDate from, LocalDate to) {
        var shows = shows(scope, from, to, true);
        var shifts = shifts(scope, from.minusDays(1), to.plusDays(1));
        var included = shows.stream().filter(s -> !s.getStartTime().toLocalDate().isBefore(from) &&
                !s.getStartTime().toLocalDate().isAfter(to)).toList();
        var ids = included.stream().map(Showtime::getId).toList();
        Map<Long, long[]> totals = counts(ids);
        var liveByRoom = new HashMap<Long, List<Showtime>>();
        for (Showtime s : shows) {
            if (s.getStatus() != ShowtimeStatus.CANCELLED) {
                liveByRoom.computeIfAbsent(s.getAuditorium().getId(), k -> new ArrayList<>()).add(s);
            }
        }
        var roomCapacity = capacity(scope);
        return included.stream().map(s -> {
            long[] stats = totals.getOrDefault(s.getId(), new long[3]);
            var start = s.getStartTime();
            long coverage = shifts.stream().filter(shift -> shift.getStatus() != ShiftStatus.ABSENT &&
                    !shift.getShiftStart().isAfter(start.minusMinutes(15)) && !shift.getShiftEnd().isBefore(start.plusMinutes(15))).count();
            var alerts = new ArrayList<String>();
            if (s.getStatus() != ShowtimeStatus.CANCELLED) {
                for (Showtime other : liveByRoom.getOrDefault(s.getAuditorium().getId(), List.of())) {
                    if (other.getId().equals(s.getId())) continue;
                    if (other.getStartTime().isBefore(s.getEndTime()) && s.getStartTime().isBefore(other.getEndTime())) {
                        if (!alerts.contains("Trùng giờ trong phòng")) alerts.add("Trùng giờ trong phòng");
                    } else {
                        var gap = !other.getStartTime().isBefore(s.getEndTime())
                                ? Duration.between(s.getEndTime(), other.getStartTime())
                                : Duration.between(other.getEndTime(), s.getStartTime());
                        if (gap.toMinutes() < ShowtimeManagementService.CLEANING_MINUTES && !alerts.contains("Dưới 15 phút dọn phòng")) alerts.add("Dưới 15 phút dọn phòng");
                    }
                }
                if (coverage == 0 && s.getEndTime().isAfter(now())) alerts.add("Chưa có nhân viên phủ 15 phút trước và sau giờ chiếu");
            }
            return new Screening(s.getId(), s.getMovie().getId(), s.getMovie().getTitle(), s.getAuditorium().getId(),
                    s.getAuditorium().getName(), start, s.getEndTime(), s.getStatus(),
                    roomCapacity.getOrDefault(s.getAuditorium().getId(), 0L) + stats[2], stats[0], stats[1], coverage, alerts,
                    s.getBasePrice(), TicketPricing.normalizeFormat(s.getFormat()));
        }).toList();
    }

    private Map<Long, long[]> counts(List<Long> ids) {
        var result = new HashMap<Long, long[]>();
        if (ids.isEmpty()) return result;
        for (Object[] row : em.createQuery("""
                select t.showtime.id, count(t), count(t.checkedInAt),
                sum(case when t.seat.status <> :available then 1 else 0 end) from Ticket t
                where t.showtime.id in :ids and t.order.paymentStatus = :paid group by t.showtime.id
                """, Object[].class).setParameter("ids", ids).setParameter("paid", PaymentStatus.PAID).setParameter("available", SeatStatus.AVAILABLE).getResultList()) {
            result.put((Long) row[0], new long[]{(Long) row[1], (Long) row[2], (Long) row[3]});
        }
        return result;
    }

    private Map<Long, Long> capacity(Scope scope) {
        var values = new HashMap<Long, Long>();
        for (Room room : rooms(scope)) values.put(room.id(), room.available());
        return values;
    }

    private List<Room> rooms(Scope scope) {
        return em.createQuery("""
                select a.id, a.name, a.status, sum(case when s.status = :available then 1 else 0 end),
                 sum(case when s.status = :blocked then 1 else 0 end), sum(case when s.status = :broken then 1 else 0 end),
                 a.totalRows, a.totalCols
                from Auditorium a left join Seat s on s.auditorium.id = a.id
                where a.cinema.id = :cinema group by a.id, a.name, a.status, a.totalRows, a.totalCols order by a.name, a.id
                """, Object[].class).setParameter("cinema", scope.id()).setParameter("available", SeatStatus.AVAILABLE)
                .setParameter("blocked", SeatStatus.BLOCKED).setParameter("broken", SeatStatus.BROKEN).getResultList().stream()
                .map(row -> new Room((Long) row[0], (String) row[1], (AuditoriumStatus) row[2],
                    (Long) row[3], (Long) row[4], (Long) row[5], (Integer) row[6], (Integer) row[7])).toList();
    }

    @Transactional(readOnly = true)
    public List<Room> rooms(String email) { return rooms(manager(email)); }

    @Transactional(readOnly = true)
    public List<SeatItem> seats(String email, Long room) {
        var scope = manager(email);
        room(scope, room, false);
        return em.createQuery("from Seat s where s.auditorium.id = :room and s.status <> :aisle order by s.gridY, s.gridX", Seat.class)
                .setParameter("room", room).setParameter("aisle", SeatStatus.AISLE).getResultList().stream()
                .map(ManagerOperationsService::seatItem).toList();
    }

    @Transactional(readOnly = true)
    public List<SeatImpact> seatImpact(String email, Long id) {
        return seatImpact(seat(manager(email), id));
    }

    private List<SeatImpact> seatImpact(Seat seat) {
        var result = new ArrayList<SeatImpact>();
        em.createQuery("""
                from Ticket t join fetch t.order join fetch t.showtime s join fetch s.movie
                where t.seat.id = :seat and s.endTime > :now and s.status <> :cancelled order by s.startTime
                """, Ticket.class).setParameter("seat", seat.getId()).setParameter("now", now())
                .setParameter("cancelled", ShowtimeStatus.CANCELLED).getResultList().forEach(t ->
                    result.add(impact("SOLD", t.getOrder(), t.getShowtime(), null)));
        em.createQuery("""
                from SeatHold h join fetch h.showtime s join fetch s.movie left join fetch h.order
                where h.seat.id = :seat and h.status = :held and h.expiresAt > :now and s.status <> :cancelled order by s.startTime
                """, SeatHold.class).setParameter("seat", seat.getId()).setParameter("now", now())
                .setParameter("held", HoldStatus.HOLDING).setParameter("cancelled", ShowtimeStatus.CANCELLED)
                .getResultList().forEach(h -> result.add(impact("HELD", h.getOrder(), h.getShowtime(), h.getExpiresAt())));
        return result;
    }

    public List<SeatImpact> setSeat(String email, Long id, SeatStatus status, String reason) {
        var scope = manager(email);
        Long roomId = em.createQuery("select s.auditorium.id from Seat s where s.id = :id and s.auditorium.cinema.id = :cinema", Long.class)
                .setParameter("id", id).setParameter("cinema", scope.id()).getResultList().stream().findFirst()
                .orElseThrow(() -> missing("Không tìm thấy ghế tại rạp"));
        room(scope, roomId, true);
        Seat seat = seat(scope, id);
        if (status == SeatStatus.AISLE || seat.getStatus() == SeatStatus.AISLE) throw bad("Lối đi do Admin quản lý sơ đồ");
        var impacts = seatImpact(seat);
        if (status == SeatStatus.BROKEN && impacts.stream().anyMatch(i -> i.state().equals("HELD"))) {
            throw conflict("Ghế đang được giữ. Dùng khóa bán cho lượt mới trước khi chuyển sang ghế hỏng");
        }
        if (status != seat.getStatus()) {
            String from = seat.getStatus().name();
            seat.setStatus(status);
            audit(scope, "SEAT_STATUS", "Seat", id, Map.of("from", from, "to", status, "reason", reason.trim()));
        }
        return impacts;
    }

    public void setRoom(String email, Long id, AuditoriumStatus status, String reason) {
        var scope = manager(email);
        var room = room(scope, id, true);
        if (room.getStatus() == status) return;
        if (room.getStatus() == AuditoriumStatus.INACTIVE || status == AuditoriumStatus.INACTIVE) throw bad("Trạng thái ngừng hoạt động do Admin quản lý");
        if (status == AuditoriumStatus.MAINTENANCE) {
            long open = em.createQuery("""
                    select count(s) from Showtime s where s.auditorium.id = :room and s.endTime > :now and s.status = :status
                    """, Long.class).setParameter("room", id).setParameter("now", now())
                    .setParameter("status", ShowtimeStatus.OPEN_FOR_SALE).getSingleResult();
            if (open > 0) throw conflict("Phòng còn suất đang mở bán hoặc đang chiếu");
        }
        var before = room.getStatus();
        room.setStatus(status);
        audit(scope, "ROOM_STATUS", "Auditorium", id, Map.of("from", before, "to", status, "reason", reason.trim()));
    }

    private Auditorium room(Scope scope, Long id, boolean lock) {
        Long roomId = em.createQuery("select a.id from Auditorium a where a.id = :id and a.cinema.id = :cinema", Long.class)
                .setParameter("id", id).setParameter("cinema", scope.id()).getResultList().stream().findFirst()
                .orElseThrow(() -> missing("Không tìm thấy phòng tại rạp"));
        return lock ? em.find(Auditorium.class, roomId, LockModeType.PESSIMISTIC_WRITE) : em.find(Auditorium.class, roomId);
    }

    private Seat seat(Scope scope, Long id) {
        return em.createQuery("from Seat s where s.id = :id and s.auditorium.cinema.id = :cinema", Seat.class)
                .setParameter("id", id).setParameter("cinema", scope.id()).getResultList().stream().findFirst()
                .orElseThrow(() -> missing("Không tìm thấy ghế tại rạp"));
    }

    private static SeatItem seatItem(Seat seat) { return new SeatItem(seat.getId(), seat.getRowLabel() + seat.getColNumber(), seat.getStatus()); }
    private static SeatImpact impact(String state, Order order, Showtime s, LocalDateTime expires) {
        return new SeatImpact(state, order == null ? null : order.getOrderCode(), s.getId(), s.getMovie().getTitle(), s.getStartTime(), expires);
    }

    @Transactional(readOnly = true)
    public List<Check> checks(String email, Long showtime, String code) {
        var scope = manager(email);
        return em.createQuery("""
                select t from Ticket t join fetch t.seat join fetch t.order o left join fetch t.checkedInByStaff
                where o.cinema.id = :cinema and t.checkedInAt is not null and
                    (:show = 0 or t.showtime.id = :show) and (:code = '' or upper(t.ticketCode) = :code or upper(o.orderCode) = :code)
                order by t.checkedInAt desc, t.id desc
                """, Ticket.class).setParameter("cinema", scope.id()).setParameter("show", showtime == null ? 0L : showtime)
                .setParameter("code", code == null ? "" : code.trim().toUpperCase(Locale.ROOT))
                .setMaxResults(150).getResultList().stream().map(t -> new Check(t.getId(), t.getTicketCode(), t.getOrder().getOrderCode(),
                        t.getSeat().getRowLabel() + t.getSeat().getColNumber(),
                        t.getCheckedInByStaff() == null ? null : t.getCheckedInByStaff().getFullName(),
                        t.getCheckedInAt(), t.getOrder().getDemoPaymentToken() != null || t.getTicketCode().startsWith("BB-DEMO-"))).toList();
    }

    @Transactional(readOnly = true)
    public List<Stock> inventory(String email) {
        var scope = manager(email);
        var reserved = new HashMap<Long, Long>();
        for (Object[] row : em.createQuery("""
                select p.product.id, sum(p.quantity) from OrderProduct p
                 where p.order.cinema.id = :cinema and p.order.paymentStatus = :pending and p.order.expiresAt > :now group by p.product.id
                """, Object[].class).setParameter("cinema", scope.id()).setParameter("pending", PaymentStatus.PENDING)
                .setParameter("now", now()).getResultList()) reserved.put((Long) row[0], (Long) row[1]);
        return em.createQuery("""
                select i from CinemaInventory i join fetch i.product p where i.cinema.id = :cinema order by p.name, i.id
                """, CinemaInventory.class).setParameter("cinema", scope.id()).getResultList().stream()
                .map(i -> new Stock(i.getId(), i.getProduct().getName(), i.getProduct().getSku(), i.getProduct().getCategory().name(),
                        i.getProduct().getPrice(), i.getSaleStatus(), i.getStockQuantity(),
                        reserved.getOrDefault(i.getProduct().getId(), 0L))).toList();
    }

    public void stock(String email, Long id, int delta, String saleStatus, String reason) {
        var scope = manager(email);
        var item = em.createQuery("from CinemaInventory i where i.id = :id and i.cinema.id = :cinema", CinemaInventory.class)
                .setParameter("id", id).setParameter("cinema", scope.id()).setLockMode(LockModeType.PESSIMISTIC_WRITE)
                .getResultList().stream().findFirst().orElseThrow(() -> missing("Không tìm thấy món tại rạp"));
        if (!List.of("AVAILABLE", "PAUSED", "OUT_OF_STOCK").contains(saleStatus)) throw bad("Trạng thái bán không hợp lệ");
        int previous = item.getStockQuantity();
        long next = (long) previous + delta;
        if (next < 0 || next > Integer.MAX_VALUE) throw bad("Tồn kho khả dụng không hợp lệ");
        if (previous == next && item.getSaleStatus().equals(saleStatus)) return;
        var previousStatus = item.getSaleStatus();
        item.setStockQuantity((int) next);
        item.setSaleStatus(saleStatus);
        audit(scope, "STOCK_ADJUST", "CinemaInventory", id, Map.of("from", previous, "to", next,
                "beforeStatus", previousStatus, "afterStatus", saleStatus, "reason", reason.trim()));
    }

    @Transactional(readOnly = true)
    public List<Maintenance> maintenance(String email) {
        Scope scope = manager(email);
        return em.createQuery("""
                from StaffIncident i left join fetch i.auditorium left join fetch i.reporter
                where i.cinema.id = :cinema and i.kind = :kind order by i.createdAt desc, i.id desc
                """, StaffIncident.class).setParameter("cinema", scope.id()).setParameter("kind", StaffIncident.Kind.MAINTENANCE)
                .setMaxResults(200).getResultList().stream().map(ManagerOperationsService::maintenanceView).toList();
    }

    public Maintenance createMaintenance(String email, Long roomId, String description) {
        Scope scope = manager(email);
        if (description == null || description.isBlank() || description.trim().length() > 1000) throw bad("Mô tả bảo trì tối đa 1000 ký tự");
        Auditorium room = roomId == null ? null : room(scope, roomId, true);
        StaffIncident request = new StaffIncident();
        request.setCinema(scope.cinema());
        request.setReporter(scope.actor());
        request.setAuditorium(room);
        request.setKind(StaffIncident.Kind.MAINTENANCE);
        request.setDescription(description.trim());
        request.setMaintenanceStatus("OPEN");
        request.setMaintenanceCost(BigDecimal.ZERO);
        em.persist(request);
        em.flush();
        audit(scope, "MAINTENANCE_CREATE", "StaffIncident", request.getId(), Map.of("room", room == null ? "" : room.getName(),
                "description", description.trim()));
        return maintenanceView(request);
    }

    public Maintenance updateMaintenance(String email, Long id, String status, BigDecimal cost, String note) {
        Scope scope = manager(email);
        if (!List.of("OPEN", "IN_PROGRESS", "CLOSED").contains(status)) throw bad("Trạng thái bảo trì không hợp lệ");
        if (cost == null || cost.signum() < 0 || cost.scale() > 2 || cost.compareTo(new BigDecimal("9999999999.99")) > 0) {
            throw bad("Chi phí bảo trì không hợp lệ");
        }
        if (status.equals("CLOSED") && (note == null || note.isBlank())) throw bad("Ghi nhận nguyên nhân xử lý trước khi đóng yêu cầu");
        StaffIncident request = em.createQuery("""
                from StaffIncident i left join fetch i.auditorium left join fetch i.reporter
                where i.id = :id and i.cinema.id = :cinema and i.kind = :kind
                """, StaffIncident.class).setParameter("id", id).setParameter("cinema", scope.id())
                .setParameter("kind", StaffIncident.Kind.MAINTENANCE).setLockMode(LockModeType.PESSIMISTIC_WRITE)
                .getResultList().stream().findFirst().orElseThrow(() -> missing("Không tìm thấy yêu cầu bảo trì"));
        request.setMaintenanceStatus(status);
        request.setMaintenanceCost(cost);
        request.setResolution(note == null || note.isBlank() ? null : note.trim());
        request.setResolvedAt(status.equals("CLOSED") ? now() : null);
        request.setResolvedBy(status.equals("CLOSED") ? scope.actor() : null);
        audit(scope, "MAINTENANCE_UPDATE", "StaffIncident", id, Map.of("status", status, "cost", cost,
                "note", note == null ? "" : note.trim()));
        return maintenanceView(request);
    }

    private static Maintenance maintenanceView(StaffIncident row) {
        return new Maintenance(row.getId(), row.getAuditorium() == null ? null : row.getAuditorium().getName(),
                row.getDescription(), row.getMaintenanceStatus() == null ? "OPEN" : row.getMaintenanceStatus(),
                row.getMaintenanceCost() == null ? BigDecimal.ZERO : row.getMaintenanceCost(),
                row.getReporter() == null ? "—" : row.getReporter().getFullName(), row.getCreatedAt(),
                row.getResolvedAt(), row.getResolution());
    }

    @Transactional(readOnly = true)
    public List<Delivery> deliveries(String email, boolean served) {
        var scope = manager(email);
        var orders = em.createQuery("""
                select distinct o from Order o left join fetch o.servedByStaff where o.cinema.id = :cinema
                 and o.paymentStatus = :paid and o.fnbFulfillmentStatus = :state order by o.id desc
                """, Order.class).setParameter("cinema", scope.id()).setParameter("paid", PaymentStatus.PAID)
                .setParameter("state", served ? FnbStatus.SERVED : FnbStatus.UNCLAIMED).setMaxResults(100).getResultList();
        return orders.stream().map(o -> {
            var film = em.createQuery("select s.showtime.movie.title from BookingSession s where s.order.id = :id", String.class)
                    .setParameter("id", o.getId()).getResultList().stream().findFirst().orElse(null);
            var products = em.createQuery("from OrderProduct p join fetch p.product where p.order.id = :id order by p.id", OrderProduct.class)
                    .setParameter("id", o.getId()).getResultList().stream()
                    .map(p -> p.getQuantity() + " × " + (p.getItemName() == null ? p.getProduct().getName() : p.getItemName())).toList();
            return new Delivery(o.getOrderCode(), film, String.join(", ", products), o.getFnbFulfillmentStatus().name(),
                    o.getServedAt(), o.getServedByStaff() == null ? null : o.getServedByStaff().getFullName(),
                    o.getDemoPaymentToken() != null);
        }).toList();
    }

    private long incidentCount(Scope scope, LocalDateTime before) {
        String hql = "select count(i) from StaffIncident i where i.cinema.id = :cinema and i.resolvedAt is null";
        var count = em.createQuery(hql + (before == null ? "" : " and i.createdAt < :before"), Long.class)
                .setParameter("cinema", scope.id());
        if (before != null) count.setParameter("before", before);
        return count.getSingleResult();
    }

    @Transactional(readOnly = true)
    public List<ShiftDetails> weekShifts(String email, LocalDate from) {
        return shifts(manager(email), from, from.plusDays(6)).stream().map(this::shiftView).toList();
    }

    private List<StaffShift> shifts(Scope scope, LocalDate from, LocalDate to) {
        return em.createQuery("""
                from StaffShift s join fetch s.staff left join fetch s.closedBy where s.cinema.id = :cinema
                and s.shiftStart < :end and s.shiftEnd > :start order by s.shiftStart, s.id
                """, StaffShift.class).setParameter("cinema", scope.id()).setParameter("start", from.atStartOfDay())
                .setParameter("end", to.plusDays(1).atStartOfDay()).getResultList();
    }

    public ShiftDetails moveShift(String email, Long id, LocalDateTime start, LocalDateTime end, String reason) {
        return moveShift(email, id, start, end, reason, null);
    }

    /** Dời giờ ca chưa bắt đầu; staffId khác người hiện tại thì giao ca cho nhân viên khác cùng rạp. */
    public ShiftDetails moveShift(String email, Long id, LocalDateTime start, LocalDateTime end, String reason, Long staffId) {
        var scope = manager(email);
        if (!end.isAfter(start) || Duration.between(start, end).compareTo(Duration.ofHours(24)) > 0 || start.isBefore(now())) {
            throw bad("Giờ bắt đầu phải trong tương lai, ca tối đa 24 giờ");
        }
        Long currentStaff = em.createQuery("select s.staff.id from StaffShift s where s.id = :id and s.cinema.id = :cinema", Long.class)
                .setParameter("id", id).setParameter("cinema", scope.id()).getResultList().stream().findFirst()
                .orElseThrow(() -> missing("Không tìm thấy ca tại rạp"));
        Long target = staffId == null ? currentStaff : staffId;
        // Khóa nhân viên theo thứ tự ID (giống phân ca) để hai thao tác đồng thời không xếp trùng ca cho cùng người.
        for (Long userId : new TreeSet<>(List.of(currentStaff, target))) em.find(User.class, userId, LockModeType.PESSIMISTIC_WRITE);
        User employee = em.find(User.class, target);
        boolean reassign = !target.equals(currentStaff);
        if (reassign && (employee == null || !StaffScope.hasRole(employee, "STAFF") || employee.getStatus() != UserStatus.ACTIVE
                || employee.getAssignedCinema() == null || !employee.getAssignedCinema().getId().equals(scope.id()))) {
            throw missing("Không tìm thấy nhân viên tại rạp của bạn");
        }
        var shift = lockShift(scope, id);
        if (shift.getStatus() != ShiftStatus.SCHEDULED || !shift.getShiftStart().isAfter(now()) || shift.getClosedAt() != null) {
            throw conflict("Chỉ điều chỉnh ca chưa bắt đầu");
        }
        if (reassign && em.createQuery("select count(s) from StaffShift s where s.handedOverToShift.id = :id", Long.class)
                .setParameter("id", id).getSingleResult() > 0) {
            throw conflict("Ca trước đã chọn bàn giao tiền cho ca này; không đổi người nhận ca");
        }
        long overlaps = em.createQuery("""
                select count(s) from StaffShift s where s.staff.id = :staff and s.id <> :id
                    and s.shiftStart < :end and s.shiftEnd > :start and s.status <> :absent
                """, Long.class).setParameter("staff", target).setParameter("id", id).setParameter("start", start)
                .setParameter("end", end).setParameter("absent", ShiftStatus.ABSENT).getSingleResult();
        if (overlaps > 0) throw conflict("Nhân viên đã có ca trùng giờ");
        var detail = new LinkedHashMap<String, Object>();
        detail.put("from", shift.getShiftStart() + " – " + shift.getShiftEnd());
        detail.put("to", start + " – " + end);
        if (reassign) detail.put("staff", shift.getStaff().getFullName() + " → " + employee.getFullName());
        detail.put("reason", reason.trim());
        shift.setShiftStart(start);
        shift.setShiftEnd(end);
        if (reassign) shift.setStaff(employee);
        audit(scope, "MOVE_SHIFT", "StaffShift", id, detail);
        return shiftView(shift);
    }

    public ShiftDetails closeShift(String email, Long id, BigDecimal opening, BigDecimal actual, String note) {
        var scope = manager(email);
        var shift = lockShift(scope, id);
        if (shift.getClosedAt() != null || shift.getStatus() == ShiftStatus.ABSENT) throw conflict("Ca đã chốt hoặc nhân viên vắng mặt");
        if (now().isBefore(shift.getShiftEnd())) throw conflict("Chỉ chốt tiền sau khi ca kết thúc");
        BigDecimal cash = shiftCash(shift.getId());
        BigDecimal difference = actual.subtract(opening.add(cash));
        if (difference.signum() != 0 && (note == null || note.isBlank())) throw bad("Nhập ghi chú cho khoản chênh lệch");
        shift.setOpeningCash(opening);
        shift.setClosingCash(actual);
        shift.setClosingNote(note == null ? null : note.trim());
        shift.setClosedAt(now());
        shift.setClosedBy(scope.actor());
        shift.setStatus(ShiftStatus.COMPLETED);
        audit(scope, "CLOSE_SHIFT", "StaffShift", id, Map.of("opening", opening, "received", cash,
                "actual", actual, "difference", difference, "note", note == null ? "" : note.trim()));
        return shiftView(shift);
    }

    public ShiftDetails markShiftAbsent(String email, Long id, String reason) {
        var scope = manager(email);
        var shift = lockShift(scope, id);
        if (shift.getStatus() != ShiftStatus.SCHEDULED || shift.getActualStart() != null || now().isBefore(shift.getShiftEnd())) {
            throw conflict("Chỉ ghi nhận vắng mặt cho ca chưa xác nhận đã kết thúc");
        }
        shift.setStatus(ShiftStatus.ABSENT);
        shift.setClosedAt(now());
        shift.setClosedBy(scope.actor());
        shift.setClosingNote(reason.trim());
        audit(scope, "MARK_SHIFT_ABSENT", "StaffShift", id, Map.of("reason", reason.trim()));
        return shiftView(shift);
    }

    private StaffShift lockShift(Scope scope, Long id) {
        return em.createQuery("from StaffShift s where s.id = :id and s.cinema.id = :cinema", StaffShift.class)
                .setParameter("id", id).setParameter("cinema", scope.id()).setLockMode(LockModeType.PESSIMISTIC_WRITE)
                .getResultList().stream().findFirst().orElseThrow(() -> missing("Không tìm thấy ca tại rạp"));
    }

    private BigDecimal shiftCash(Long id) {
        return em.createQuery("""
                select coalesce(sum(p.amount), 0) from Payment p where p.order.shift.id = :shift
                and p.status = 'SUCCESS' and p.paymentMethod = 'CASH_AT_COUNTER'
                """, BigDecimal.class).setParameter("shift", id).getSingleResult();
    }

    private ShiftDetails shiftView(StaffShift shift) {
        BigDecimal cash = shiftCash(shift.getId());
        BigDecimal opening = shift.getOpeningCash() == null ? BigDecimal.ZERO : shift.getOpeningCash();
        BigDecimal expected = opening.add(cash), actual = shift.getClosingCash();
        String status = shift.getStatus().name();
        if (shift.getClosedAt() == null && shift.getStatus() != ShiftStatus.ABSENT) {
            if (shift.getStatus() == ShiftStatus.SCHEDULED && !now().isBefore(shift.getShiftEnd())) status = "MISSED_CONFIRMATION";
            else if (shift.getStatus() == ShiftStatus.SCHEDULED && !now().isBefore(shift.getShiftStart())) status = "AWAITING_CONFIRMATION";
            else if (shift.getStatus() == ShiftStatus.IN_PROGRESS && !now().isBefore(shift.getShiftEnd())) status = "AWAITING_HANDOFF";
        }
        return new ShiftDetails(shift.getId(), shift.getStaff().getId(), shift.getStaff().getFullName(), shift.getShiftStart(),
                shift.getShiftEnd(), status, opening, cash, expected, actual, actual == null ? null : actual.subtract(expected),
                shift.getActualStart(), shift.getClosedAt(), shift.getConfirmedBy() == null ? null : shift.getConfirmedBy().getFullName(),
                shift.getHandoffNote() == null ? shift.getClosingNote() : shift.getHandoffNote(),
                shift.getClosedBy() == null ? null : shift.getClosedBy().getFullName(),
                shift.getTotalPosRevenue() == null ? BigDecimal.ZERO : shift.getTotalPosRevenue(),
                shift.getHandedOverToShift() == null ? null : shift.getHandedOverToShift().getStaff().getFullName(),
                shift.getHandoffNote(), openBeforeShift(shift));
    }

    private long openBeforeShift(StaffShift shift) {
        return em.createQuery("""
                select count(i) from StaffIncident i where i.cinema.id = :cinema
                    and i.resolvedAt is null and i.createdAt < :start
                """, Long.class).setParameter("cinema", shift.getCinema().getId())
                .setParameter("start", shift.getShiftStart()).getSingleResult();
    }

    public record Choice(Long id, String name) {}
    public record ReportOptions(List<Choice> films, List<Choice> rooms, List<Choice> shifts) {}

    @Transactional(readOnly = true)
    public ReportOptions reportOptions(String email, LocalDate from, LocalDate to) {
        var scope = manager(email);
        validateReportRange(from, to);
        var films = shows(scope, from, to, false).stream()
                .map(s -> new Choice(s.getMovie().getId(), s.getMovie().getTitle())).distinct()
                .sorted(Comparator.comparing(Choice::name)).toList();
        var roomList = rooms(scope).stream().map(r -> new Choice(r.id(), r.name())).toList();
        // An advance sale can belong to a shift before the show date.
        var shifts = em.createQuery("""
                select distinct shift from BookingSession s join s.order o join o.shift shift join fetch shift.staff
                where o.cinema.id = :cinema and s.showtime.startTime >= :from and s.showtime.startTime < :to
                order by shift.shiftStart, shift.id
                """, StaffShift.class).setParameter("cinema", scope.id()).setParameter("from", from.atStartOfDay())
                .setParameter("to", to.plusDays(1).atStartOfDay()).getResultList().stream()
                .map(shift -> new Choice(shift.getId(), shift.getStaff().getFullName() + " · " + shift.getShiftStart().toString().replace('T', ' '))).toList();
        return new ReportOptions(films, roomList, shifts);
    }

    private static void validateReportRange(LocalDate from, LocalDate to) {
        if (to.isBefore(from) || java.time.temporal.ChronoUnit.DAYS.between(from, to) > 30) {
            throw bad("Chọn khoảng báo cáo tối đa 31 ngày");
        }
    }

    @Transactional(readOnly = true)
    public Report report(String email, LocalDate from, LocalDate to, Long shift, Long film, Long room, OrderChannel channel) {
        var scope = manager(email);
        validateReportRange(from, to);
        if (shift != null && em.createQuery("select count(s) from StaffShift s where s.cinema.id = :cinema and s.id = :id", Long.class)
                .setParameter("cinema", scope.id()).setParameter("id", shift).getSingleResult() == 0) {
            throw missing("Không tìm thấy ca tại rạp");
        }
        var shows = shows(scope, from, to, false).stream()
                .filter(s -> s.getStatus() != ShowtimeStatus.CANCELLED)
                .filter(s -> (film == null || film.equals(s.getMovie().getId())) &&
                        (room == null || room.equals(s.getAuditorium().getId()))).toList();
        Map<Long, Showtime> byId = new HashMap<>();
        shows.forEach(s -> byId.put(s.getId(), s));
        List<Object[]> data = byId.isEmpty() ? List.of() : em.createQuery("""
                select s.showtime.id, o.orderCode, o.orderChannel, employee.fullName, shiftRow.id, p.paidAt, p.paymentMethod,
                    p.amount, o.productSubtotal, o.discountAmount, o.demoPaymentToken,
                    (select count(t) from Ticket t where t.order.id = o.id),
                    (select count(t) from Ticket t where t.order.id = o.id and t.checkedInAt is not null)
                from BookingSession s join s.order o left join o.staff employee left join o.shift shiftRow join Payment p on p.order.id = o.id
                where s.showtime.id in :shows and o.cinema.id = :cinema and o.paymentStatus = :paid and p.status = 'SUCCESS'
                    and (:allChannels = true or o.orderChannel = :channel) and (:shift = 0 or shiftRow.id = :shift)
                    and not exists (select 1 from Payment q where q.order.id = o.id and q.status = 'SUCCESS' and q.id < p.id)
                order by p.paidAt desc, o.id desc
                """, Object[].class)
                .setParameter("shows", byId.keySet()).setParameter("cinema", scope.id()).setParameter("paid", PaymentStatus.PAID)
                .setParameter("allChannels", channel == null).setParameter("channel", channel == null ? OrderChannel.ONLINE_APP : channel)
                .setParameter("shift", shift == null ? 0L : shift).getResultList();
        var rows = new ArrayList<ReportRow>();
        long used = 0;
        Map<Long, Long> sold = new HashMap<>();
        BigDecimal cash = BigDecimal.ZERO, other = BigDecimal.ZERO, sim = BigDecimal.ZERO;
        BigDecimal combo = BigDecimal.ZERO, simCombo = BigDecimal.ZERO;
        for (Object[] row : data) {
            var show = byId.get((Long) row[0]);
            long tickets = (Long) row[11];
            used += (Long) row[12];
            sold.merge(show.getId(), tickets, Long::sum);
            String method = (String) row[6];
            BigDecimal amount = (BigDecimal) row[7], products = (BigDecimal) row[8];
            boolean simulated = row[10] != null || method.startsWith("DEMO");
            if (simulated) { sim = sim.add(amount); simCombo = simCombo.add(products); }
            else {
                if ("CASH_AT_COUNTER".equals(method)) cash = cash.add(amount);
                else other = other.add(amount);
                combo = combo.add(products);
            }
            rows.add(new ReportRow((String) row[1], show.getId(), show.getMovie().getTitle(), show.getAuditorium().getName(),
                    show.getStartTime(), ((OrderChannel) row[2]).name(), (String) row[3], (Long) row[4],
                    (LocalDateTime) row[5], tickets, method, amount, products, (BigDecimal) row[9], simulated));
        }
        if (film == null && room == null) {
            List<Object[]> productOnly = em.createQuery("""
                    select o.orderCode, o.orderChannel, employee.fullName, shiftRow.id, p.paidAt, p.paymentMethod,
                        p.amount, o.productSubtotal, o.discountAmount, o.demoPaymentToken
                    from Order o left join o.staff employee left join o.shift shiftRow join Payment p on p.order.id = o.id
                    where o.cinema.id = :cinema and o.paymentStatus = :paid and p.status = 'SUCCESS'
                        and p.paidAt >= :from and p.paidAt < :to and not exists(select 1 from BookingSession s where s.order.id = o.id)
                        and (:allChannels = true or o.orderChannel = :channel) and (:shift = 0 or shiftRow.id = :shift)
                        and not exists (select 1 from Payment q where q.order.id = o.id and q.status = 'SUCCESS' and q.id < p.id)
                    order by p.paidAt desc, o.id desc
                    """, Object[].class).setParameter("cinema", scope.id()).setParameter("paid", PaymentStatus.PAID)
                    .setParameter("from", from.atStartOfDay()).setParameter("to", to.plusDays(1).atStartOfDay())
                    .setParameter("allChannels", channel == null).setParameter("channel", channel == null ? OrderChannel.POS_COUNTER : channel)
                    .setParameter("shift", shift == null ? 0L : shift).getResultList();
            for (Object[] row : productOnly) {
                String method = (String) row[5];
                BigDecimal amount = (BigDecimal) row[6], products = (BigDecimal) row[7];
                boolean simulated = row[9] != null || method.startsWith("DEMO");
                if (simulated) { sim = sim.add(amount); simCombo = simCombo.add(products); }
                else {
                    if ("CASH_AT_COUNTER".equals(method)) cash = cash.add(amount);
                    else other = other.add(amount);
                    combo = combo.add(products);
                }
                rows.add(new ReportRow((String) row[0], null, "Bán sản phẩm", null, null,
                        ((OrderChannel) row[1]).name(), (String) row[2], (Long) row[3],
                        (LocalDateTime) row[4], 0, method, amount, products, (BigDecimal) row[8], simulated));
            }
        }
        var capacities = capacity(scope);
        var totalByShow = counts(new ArrayList<>(byId.keySet()));
        long roomSeats = shows.stream().mapToLong(s -> capacities.getOrDefault(s.getAuditorium().getId(), 0L)
                + totalByShow.getOrDefault(s.getId(), new long[3])[2]).sum();
        long soldCount = sold.values().stream().mapToLong(Long::longValue).sum();
        long occupancy = roomSeats == 0 ? 0 : BigDecimal.valueOf(soldCount).movePointRight(2)
                .divide(BigDecimal.valueOf(roomSeats), 0, RoundingMode.HALF_UP).longValue();
        return new Report(rows, soldCount, roomSeats, used, occupancy, cash, other, sim, combo, simCombo,
                refundSummary(scope, from, to));
    }

    private RefundSummary refundSummary(Scope scope, LocalDate from, LocalDate to) {
        var rows = em.createQuery("""
                select r from Refund r join fetch r.order o left join fetch r.requestedBy
                where o.cinema.id = :cinema and r.createdAt >= :from and r.createdAt < :to order by r.createdAt desc, r.id desc
                """, com.example.bbcinema.model.booking.Refund.class).setParameter("cinema", scope.id())
                .setParameter("from", from.atStartOfDay()).setParameter("to", to.plusDays(1).atStartOfDay())
                .getResultList().stream().map(r -> new RefundRow(r.getOrder().getOrderCode(), r.getKind(), r.getPercent(),
                        r.getAmount(), r.getFee(), r.getPaymentMethod(), r.getReason(),
                        r.getRequestedBy() == null ? null : r.getRequestedBy().getFullName(), r.getCreatedAt())).toList();
        return new RefundSummary(rows.size(), rows.stream().map(RefundRow::amount).reduce(BigDecimal.ZERO, BigDecimal::add),
                rows.stream().map(RefundRow::fee).reduce(BigDecimal.ZERO, BigDecimal::add), rows);
    }

    @Transactional(readOnly = true)
    public CounterRevenue counterRevenue(String email, LocalDate from, LocalDate to) {
        Scope scope = manager(email);
        validateReportRange(from, to);
        List<StaffRevenue> employees = em.createQuery("""
                select employee.id, employee.fullName, count(distinct o.id), sum(p.amount)
                from Order o join o.staff employee join Payment p on p.order.id = o.id
                where o.cinema.id = :cinema and o.orderChannel = :channel and o.paymentStatus = :paid
                    and p.status = 'SUCCESS' and p.paidAt >= :from and p.paidAt < :to
                    and not exists (select 1 from Payment q where q.order.id = o.id and q.status = 'SUCCESS' and q.id < p.id)
                group by employee.id, employee.fullName order by sum(p.amount) desc, employee.fullName
                """, Object[].class).setParameter("cinema", scope.id()).setParameter("channel", OrderChannel.POS_COUNTER)
                .setParameter("paid", PaymentStatus.PAID).setParameter("from", from.atStartOfDay())
                .setParameter("to", to.plusDays(1).atStartOfDay()).getResultList().stream()
                .map(row -> new StaffRevenue((Long) row[0], (String) row[1], (Long) row[2], (BigDecimal) row[3])).toList();
        long orderCount = employees.stream().mapToLong(StaffRevenue::orders).sum();
        BigDecimal total = employees.stream().map(StaffRevenue::revenue).reduce(BigDecimal.ZERO, BigDecimal::add);
        return new CounterRevenue(employees, orderCount, total);
    }

    @Transactional(readOnly = true)
    public List<Entry> audit(String email, LocalDate from, LocalDate to, String action) {
        var scope = manager(email);
        if (to.isBefore(from) || Duration.between(from.atStartOfDay(), to.atStartOfDay()).toDays() > 30) throw bad("Chọn tối đa 31 ngày");
        return em.createQuery("""
                select l from AuditLog l join fetch l.actorUser left join l.cinema loggedCinema where l.createdAt >= :from and l.createdAt < :to and
                  (:action = '' or l.action = :action) and
                  (loggedCinema.id = :cinema or (l.cinema is null and (
                    (l.entityName = 'Ticket' and exists(select 1 from Ticket t where t.id = l.entityId and t.order.cinema.id = :cinema))
                    or (l.entityName = 'Order' and exists(select 1 from Order o where o.id = l.entityId and o.cinema.id = :cinema))
                  ))) order by l.createdAt desc, l.id desc
                """, AuditLog.class)
                .setParameter("from", from.atStartOfDay()).setParameter("to", to.plusDays(1).atStartOfDay())
                .setParameter("action", action == null ? "" : action)
                .setParameter("cinema", scope.id()).setMaxResults(250).getResultList().stream()
                .map(l -> new Entry(l.getId(), l.getActorUser().getFullName(), l.getAction(), l.getEntityName(), l.getEntityId(),
                        l.getCreatedAt(), l.getNewValueJson())).toList();
    }

    private void audit(Scope scope, String action, String type, Long id, Map<String, ?> detail) {
        var log = new AuditLog();
        log.setActorUser(scope.actor());
        log.setCinema(scope.cinema());
        log.setAction(action);
        log.setEntityName(type);
        log.setEntityId(id);
        log.setNewValueJson(json(detail));
        em.persist(log);
    }

    private String json(Map<String, ?> value) {
        try { return mapper.writeValueAsString(value); }
        catch (com.fasterxml.jackson.core.JsonProcessingException e) { throw new IllegalArgumentException("Không thể lưu dữ liệu", e); }
    }

    private static ResponseStatusException bad(String text) { return new ResponseStatusException(HttpStatus.BAD_REQUEST, text); }
    private static ResponseStatusException missing(String text) { return new ResponseStatusException(HttpStatus.NOT_FOUND, text); }
    private static ResponseStatusException conflict(String text) { return new ResponseStatusException(HttpStatus.CONFLICT, text); }
}
