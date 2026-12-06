package com.example.bbcinema.service;

import com.example.bbcinema.model.cinema.SeatType;
import com.example.bbcinema.model.user.MembershipTier;
import com.example.bbcinema.repository.MembershipTierRepository;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.persistence.EntityManager;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.text.Normalizer;
import java.time.*;
import java.util.*;
import java.util.stream.Collectors;

/**
 * Hoạt động mẫu để bản demo có số liệu như một rạp đang chạy: mỗi rạp của danh mục có một quản lý và 2–3 nhân viên
 * mẫu với ca sáng/chiều, {@value #CUSTOMERS} khách hàng mẫu, suất chiếu của {@value #HISTORY_DAYS} ngày qua (không
 * sớm hơn ngày công chiếu của phim) và các đơn đã thanh toán: vé online và tại quầy, bắp nước, soát vé, một ít đơn
 * khách hủy được hoàn tiền, điểm thành viên; các suất sắp chiếu trong tuần có sẵn một phần vé bán trước.
 *
 * <p>Ghi giống hệt cách ứng dụng ghi (BookingService, RefundService, LoyaltyService, StaffOperations), nhưng bằng
 * lệnh SQL hàng loạt cho nhanh. Chỉ thêm dòng mới: khuyến mãi, tồn kho, tài khoản và đơn có sẵn giữ nguyên. Ngoại lệ
 * duy nhất là dòng mẫu do chính lớp này tạo ở lần chạy trước: ca đã tới giờ được xác nhận/kết thúc, vé mẫu của suất
 * đã chiếu được soát và giao combo. Chạy lại không nhân đôi: mỗi suất chỉ bán bù tới chỉ tiêu (cố định theo mã
 * suất), mọi thời điểm mới đều sau lần chạy trước.
 */
@Service
public class SampleActivityService {
    private static final Logger log = LoggerFactory.getLogger(SampleActivityService.class);
    static final int HISTORY_DAYS = 30;
    public static final int SHIFT_DAYS_AHEAD = 7;
    public static final int CUSTOMERS = 1200;
    /** Mẫu LIKE nhận ra tài khoản mẫu: khachmau0001@bbcinema.vn…, nhanvien.hoankiem1@bbcinema.vn… */
    static final String CUSTOMER_EMAILS = "khachmau%@bbcinema.vn";
    static final String STAFF_EMAILS = "nhanvien.%@bbcinema.vn";
    private static final String DOMAIN = "@bbcinema.vn";
    private static final BigDecimal FLOAT_CASH = new BigDecimal("2000000.00");
    // Hai ca chồng nhau 30 phút: suất bắt đầu lúc nào cũng có người trực đủ 15 phút trước và sau giờ chiếu (quy tắc cảnh báo của Quản lý).
    private static final LocalTime MORNING_START = LocalTime.of(8, 0), MORNING_END = LocalTime.of(15, 45);
    private static final LocalTime EVENING_START = LocalTime.of(15, 15), EVENING_END = LocalTime.of(0, 30);
    private static final double[] APPEAL = {1.15, 0.95, 1.2, 1.0, 0.9, 0.85};
    private static final ObjectMapper JSON = new ObjectMapper();

    private final JdbcTemplate jdbc;
    private final EntityManager em;
    private final PasswordEncoder encoder;
    private final TicketPricing pricing;
    private final MembershipTierRepository tiers;
    private final Clock clock;

    public SampleActivityService(JdbcTemplate jdbc, EntityManager em, PasswordEncoder encoder, TicketPricing pricing,
                                 MembershipTierRepository tiers, Clock clock) {
        this.jdbc = jdbc; this.em = em; this.encoder = encoder; this.pricing = pricing; this.tiers = tiers; this.clock = clock;
    }

    public record Report(int managers, int staff, int customers, int showtimes, int shifts, int orders, int tickets, int refunds) {
        public int total() { return managers + staff + customers + showtimes + shifts + orders + tickets + refunds; }
    }

    @Transactional
    public Report seed() {
        em.flush(); // danh mục vừa ghi bằng JPA trong cùng giao dịch (khi chạy kiểm thử) phải thấy được qua JDBC
        // Cùng khóa với bộ nạp danh mục: hai tiến trình không nạp dữ liệu cùng lúc.
        jdbc.queryForObject("select 1 from pg_advisory_xact_lock(2026102904)", Integer.class);
        Report report = new Run(LocalDateTime.now(clock).withNano(0)).execute();
        if (report.total() > 0) log.info("BB Cinema sample activity: added {}", report);
        return report;
    }

    // ---- Dữ liệu trong bộ nhớ -----------------------------------------------------------------------------------

    private static final class Place {
        final long id; final String slug; final int provinceId; final double appeal;
        Long managerId;
        final List<Long> staff = new ArrayList<>();
        final List<Customer> regulars = new ArrayList<>();
        final Map<String, Item> menu = new HashMap<>();
        final List<Shift> shifts = new ArrayList<>();
        Place(long id, String slug, int provinceId, double appeal) { this.id = id; this.slug = slug; this.provinceId = provinceId; this.appeal = appeal; }
    }

    private record Customer(long id, String name, String email, String phone) {}
    private record Item(long id, String name, BigDecimal price) {}
    private record Cell(long id, String label, int typeId, int x, int width) {}
    private record Film(long id, int minutes, LocalDate release) {}
    private record Show(long id, Room room, long movieId, String film, LocalDate release, LocalDateTime start,
                        LocalDateTime createdAt, Map<Integer, BigDecimal> prices) {}
    private record Timing(LocalDateTime at, Shift shift) {}
    private record Earn(long customer, long order, BigDecimal paid, LocalDateTime at, LocalDateTime refundedAt) {}

    private static final class Room {
        final long id; final Place place;
        final List<List<Cell>> rows = new ArrayList<>();
        final Set<Integer> types = new TreeSet<>();
        int seats;
        Room(long id, Place place) { this.id = id; this.place = place; }
    }

    private static final class Shift {
        long id, staffId; LocalDateTime start, end, actualStart, closedAt; String status; Long handedTo;
        BigDecimal opening = BigDecimal.ZERO;
        boolean fresh, changed, confirmedNow, closedNow, sold;
        String closingNote, handoffNote;
        LocalDateTime until(LocalDateTime now) { return closedAt != null ? closedAt : now; }
        boolean covers(LocalDateTime t, LocalDateTime now) { return actualStart != null && !t.isBefore(actualStart) && !t.isAfter(until(now)); }
        /** Ca đang mở hoặc vừa kết thúc ở lần chạy này: còn nhận đơn tại quầy mà không làm lệch tiền đã chốt. */
        boolean acceptsSales() { return actualStart != null && (closedAt == null || closedNow); }
    }

    private final class Ids {
        private final String sequence;
        private final Deque<Long> free = new ArrayDeque<>();
        Ids(String table) { sequence = jdbc.queryForObject("select pg_get_serial_sequence(?, 'id')", String.class, "public." + table); }
        long next() {
            if (free.isEmpty()) free.addAll(jdbc.queryForList("select nextval(?::regclass) from generate_series(1, 500)", Long.class, sequence));
            return free.pop();
        }
    }

    // ---- Một lần chạy -------------------------------------------------------------------------------------------

    private final class Run {
        final LocalDateTime now, from, to;
        final LocalDate today;
        LocalDateTime floor;
        int customerRole, staffRole, managerRole;
        String passwordHash;
        int managers, staffCount, customers, showtimes, shiftCount, orders, tickets, refunds;
        final List<Customer> everyone = new ArrayList<>();
        final List<Object[]> orderRows = new ArrayList<>(), sessionRows = new ArrayList<>(), paymentRows = new ArrayList<>(),
                productRows = new ArrayList<>(), ticketRows = new ArrayList<>(), refundRows = new ArrayList<>();
        final List<Earn> earns = new ArrayList<>();
        final Ids orderIds = new Ids("orders"), paymentIds = new Ids("payments"), productIds = new Ids("order_products"),
                ticketIds = new Ids("tickets"), refundIds = new Ids("refunds");

        Run(LocalDateTime now) {
            this.now = now;
            today = now.toLocalDate();
            from = today.minusDays(HISTORY_DAYS).atStartOfDay();
            to = today.plusDays(SHIFT_DAYS_AHEAD).atStartOfDay();
        }

        Report execute() {
            List<Place> places = places();
            Integer customer = role("Customer"), staff = role("Staff"), manager = role("Manager");
            if (places.isEmpty() || customer == null || staff == null || manager == null) return report();
            customerRole = customer; staffRole = staff; managerRole = manager;
            accounts(places);
            List<Room> rooms = rooms(places);
            if (rooms.isEmpty()) return report();
            pastShowtimes(rooms);
            floor = floor();
            for (Place place : places) shifts(place);
            menus(places);
            catchUp(places);
            sell(rooms);
            for (Place place : places) counterSnacks(place);
            write();
            points();
            for (Place place : places) settle(place);
            return report();
        }

        Report report() { return new Report(managers, staffCount, customers, showtimes, shiftCount, orders, tickets, refunds); }

        Integer role(String name) {
            return jdbc.query("select id from roles where lower(role_name) = lower(?) order by id limit 1",
                    rs -> rs.next() ? rs.getInt(1) : null, name);
        }

        List<Place> places() {
            List<Place> list = new ArrayList<>();
            for (CatalogDataService.Branch branch : CatalogDataService.BRANCHES) {
                list.addAll(jdbc.query("select id, province_id from cinemas where cinema_name = ? and status = 'ACTIVE' order by id limit 1",
                        (rs, i) -> new Place(rs.getLong(1), slug(branch.name()), rs.getInt(2), APPEAL[list.size() % APPEAL.length]),
                        branch.name()));
            }
            return list;
        }

        // ---- Tài khoản ----------------------------------------------------------------------------------------

        void accounts(List<Place> places) {
            Set<String> emails = new HashSet<>(jdbc.queryForList("select lower(email) from users", String.class));
            Set<String> phones = new HashSet<>(jdbc.queryForList("select phone from users", String.class));
            List<Object[]> rows = new ArrayList<>();
            Ids userIds = new Ids("users");
            int[] staffPhone = {0}, customerPhone = {0};
            for (Place place : places) {
                if (manager(place.id) == null) {
                    String email = "quanly." + place.slug + DOMAIN;
                    if (emails.add(email)) {
                        rows.add(user(userIds.next(), email, phone("0901", staffPhone, phones), managerRole, null, place, "Quản lý rạp", false));
                        managers++;
                    }
                }
                long others = count("select count(*) from users where role_id = ? and assigned_cinema_id = ? and status = 'ACTIVE' and email not like ?",
                        staffRole, place.id, STAFF_EMAILS);
                int wanted = others >= 2 ? 2 : 3;
                String[] positions = {"Nhân viên quầy vé", "Nhân viên bắp nước", "Nhân viên soát vé"};
                for (int n = 1; n <= wanted; n++) {
                    String email = "nhanvien." + place.slug + n + DOMAIN;
                    if (emails.add(email)) {
                        rows.add(user(userIds.next(), email, phone("0901", staffPhone, phones), staffRole, null, place, positions[n - 1], false));
                        staffCount++;
                    }
                }
            }
            for (int n = 1; n <= CUSTOMERS; n++) {
                String email = String.format("khachmau%04d%s", n, DOMAIN);
                if (emails.add(email)) {
                    Place home = places.get((n - 1) % places.size());
                    rows.add(user(userIds.next(), email, phone("0902", customerPhone, phones), customerRole, null, home, null, true));
                    customers++;
                }
            }
            batch("""
                    insert into users (id, email, phone, full_name, password_hash, role_id, status, current_points, tier_id,
                        assigned_cinema_id, work_position, dob, preferred_province_id, created_at, updated_at)
                    values (?, ?, ?, ?, ?, ?, 'ACTIVE', 0, ?, ?, ?, ?, ?, ?, ?)""", rows);

            Long fallback = jdbc.query("select u.id from users u join roles r on r.id = u.role_id where lower(r.role_name) = 'admin' order by u.id limit 1",
                    rs -> rs.next() ? rs.getLong(1) : null);
            for (Place place : places) {
                place.managerId = Optional.ofNullable(manager(place.id)).orElse(fallback);
                place.staff.addAll(jdbc.queryForList("""
                        select id from users where role_id = ? and assigned_cinema_id = ? and status = 'ACTIVE' and email like ?
                        order by email""", Long.class, staffRole, place.id, STAFF_EMAILS));
            }
            jdbc.query("select id, full_name, email, phone from users where role_id = ? and status = 'ACTIVE' and email like ? order by email",
                    rs -> {
                        Customer c = new Customer(rs.getLong(1), rs.getString(2), rs.getString(3), rs.getString(4));
                        everyone.add(c);
                        places.get((number(c.email()) - 1 + places.size()) % places.size()).regulars.add(c);
                    }, customerRole, CUSTOMER_EMAILS);
        }

        Long manager(long cinema) {
            return jdbc.query("""
                    select id from users where role_id = ? and assigned_cinema_id = ? and status = 'ACTIVE'
                    order by case when email like 'quanly%@bbcinema.vn' then 0 else 1 end, id limit 1""",
                    rs -> rs.next() ? rs.getLong(1) : null, managerRole, cinema);
        }

        Object[] user(long id, String email, String phone, int role, Integer tier, Place place, String position, boolean customer) {
            Random r = new Random(email.hashCode());
            boolean female = r.nextBoolean();
            String name = pick(r, SURNAMES) + " " + pick(r, female ? FEMALE_MIDDLE : MALE_MIDDLE) + " " + pick(r, female ? FEMALE_GIVEN : MALE_GIVEN);
            int age = customer ? 17 + (int) Math.min(45, Math.abs(r.nextGaussian()) * 11) : 20 + r.nextInt(14);
            LocalDate dob = today.minusYears(age).minusDays(r.nextInt(365));
            LocalDateTime created = (customer ? from.minusDays(1 + r.nextInt(540)) : from.minusDays(30 + r.nextInt(300)))
                    .withHour(8 + r.nextInt(14)).withMinute(r.nextInt(60)).withSecond(r.nextInt(60));
            if (passwordHash == null) passwordHash = encoder.encode(DemoDataService.DEMO_PASSWORD);
            return new Object[]{id, email, phone, name, passwordHash, role, tier, customer ? null : place.id, position, dob,
                    customer ? place.provinceId : null, created, created};
        }

        String phone(String prefix, int[] counter, Set<String> taken) {
            String phone;
            do { phone = prefix + String.format("%06d", ++counter[0]); } while (!taken.add(phone));
            return phone;
        }

        // ---- Phòng, ghế, suất chiếu đã qua ----------------------------------------------------------------------

        List<Room> rooms(List<Place> places) {
            Map<Long, Place> byId = places.stream().collect(Collectors.toMap(p -> p.id, p -> p));
            List<Room> rooms = jdbc.query("select id, cinema_id from auditoriums where status = 'ACTIVE' and cinema_id in (" + ids(byId.keySet()) + ") order by id",
                    (rs, i) -> new Room(rs.getLong(1), byId.get(rs.getLong(2))));
            if (rooms.isEmpty()) return rooms;
            Map<Long, Room> byRoom = rooms.stream().collect(Collectors.toMap(r -> r.id, r -> r));
            Map<Long, Map<Integer, List<Cell>>> rows = new HashMap<>();
            jdbc.query("""
                    select auditorium_id, id, row_label, col_number, grid_x, grid_y, seat_type_id, coalesce(width_units, 1), status
                    from seats where auditorium_id in (%s) order by auditorium_id, grid_y, grid_x""".formatted(ids(byRoom.keySet())), rs -> {
                Room room = byRoom.get(rs.getLong(1));
                String status = rs.getString(9);
                if (!"AISLE".equals(status)) room.types.add(rs.getInt(7));
                if (!"AVAILABLE".equals(status)) return;
                rows.computeIfAbsent(room.id, k -> new TreeMap<>()).computeIfAbsent(rs.getInt(6), k -> new ArrayList<>())
                        .add(new Cell(rs.getLong(2), rs.getString(3) + rs.getInt(4), rs.getInt(7), rs.getInt(5), Math.max(1, rs.getInt(8))));
                room.seats++;
            });
            for (Room room : rooms) room.rows.addAll(rows.getOrDefault(room.id, Map.of()).values());
            return rooms.stream().filter(r -> r.seats > 0).toList();
        }

        /** Như CatalogDataService.schedule cho các ngày đã qua: phòng/ngày chưa có suất nào được xếp kín từ 09:00. */
        void pastShowtimes(List<Room> rooms) {
            LocalDate first = today.minusDays(HISTORY_DAYS);
            Set<String> planned = new HashSet<>(jdbc.queryForList("""
                    select distinct auditorium_id || ':' || cast(start_time as date) from showtimes
                    where start_time >= ? and start_time < ? and auditorium_id in (%s)""".formatted(ids(rooms.stream().map(r -> r.id).toList())),
                    String.class, ts(first.atStartOfDay()), ts(today.atStartOfDay())));
            List<Film> films = jdbc.query("""
                    select id, duration_minutes, release_date from movies
                    where status in ('NOW_SHOWING', 'COMING_SOON') and duration_minutes > 0 order by id""",
                    (rs, i) -> new Film(rs.getLong(1), rs.getInt(2), rs.getDate(3) == null ? null : rs.getDate(3).toLocalDate()));
            Map<Integer, SeatType> types = em.createQuery("from SeatType", SeatType.class).getResultList().stream()
                    .collect(Collectors.toMap(SeatType::getId, t -> t));
            Ids showIds = new Ids("showtimes"), priceIds = new Ids("showtime_prices");
            List<Object[]> shows = new ArrayList<>(), prices = new ArrayList<>();
            for (int index = 0; index < rooms.size(); index++) {
                Room room = rooms.get(index);
                for (LocalDate date = first; date.isBefore(today); date = date.plusDays(1)) {
                    if (planned.contains(room.id + ":" + date)) continue;
                    LocalDate day = date;
                    List<Film> showing = films.stream().filter(f -> f.release() == null || !f.release().isAfter(day)).toList();
                    if (showing.isEmpty()) continue;
                    LocalDateTime start = date.atTime(9, 0).plusMinutes(15L * (index % 3));
                    int pick = index + (int) date.toEpochDay();
                    while (true) {
                        Film film = showing.get(Math.floorMod(pick++, showing.size()));
                        LocalDateTime end = start.plusMinutes(film.minutes());
                        if (end.isAfter(date.atTime(23, 59))) break;
                        long id = showIds.next();
                        BigDecimal standard = pricing.standardPrice(start, TicketPricing.DEFAULT_FORMAT);
                        shows.add(new Object[]{id, film.id(), room.id, ts(start), ts(end), standard, ts(date.minusDays(7).atTime(10, 0))});
                        for (Integer type : room.types) {
                            if (types.containsKey(type)) prices.add(new Object[]{priceIds.next(), id, type, TicketPricing.seatPrice(standard, types.get(type))});
                        }
                        showtimes++;
                        start = CatalogDataService.roundUp(end.plusMinutes(20));
                    }
                }
            }
            batch("""
                    insert into showtimes (id, movie_id, auditorium_id, start_time, end_time, base_price, format, status, created_at)
                    values (?, ?, ?, ?, ?, ?, '2D', 'OPEN_FOR_SALE', ?)""", shows);
            batch("insert into showtime_prices (id, showtime_id, seat_type_id, price) values (?, ?, ?, ?)", prices);
        }

        /** Mọi thời điểm mới đều sau dữ liệu mẫu đã có, để điểm, tiền ca và lịch sử không phải tính lại. */
        LocalDateTime floor() {
            LocalDateTime latest = jdbc.query("""
                    select max(p.paid_at) from payments p join orders o on o.id = p.order_id
                    left join users c on c.id = o.customer_id left join users s on s.id = o.staff_id
                    where c.email like ? or s.email like ?""", rs -> rs.next() ? time(rs, 1) : null, CUSTOMER_EMAILS, STAFF_EMAILS);
            LocalDateTime points = jdbc.query("select max(h.created_at) from point_histories h join users u on u.id = h.user_id where u.email like ?",
                    rs -> rs.next() ? time(rs, 1) : null, CUSTOMER_EMAILS);
            if (points != null && (latest == null || points.isAfter(latest))) latest = points;
            return latest == null ? from.minusDays(7) : latest.plusSeconds(1);
        }

        // ---- Ca làm -------------------------------------------------------------------------------------------

        void shifts(Place place) {
            if (place.staff.isEmpty() || place.managerId == null) return;
            Map<Long, List<Shift>> byStaff = new HashMap<>();
            jdbc.query("""
                    select id, staff_id, shift_start, shift_end, status, actual_start, closed_at, handed_over_to_shift_id, opening_cash
                    from staff_shifts where cinema_id = ? and staff_id in (%s) order by shift_start, id""".formatted(ids(place.staff)), rs -> {
                Shift s = new Shift();
                s.id = rs.getLong(1); s.staffId = rs.getLong(2); s.start = time(rs, 3); s.end = time(rs, 4); s.status = rs.getString(5);
                s.actualStart = time(rs, 6); s.closedAt = time(rs, 7);
                long handed = rs.getLong(8); s.handedTo = rs.wasNull() ? null : handed;
                s.opening = rs.getBigDecimal(9) == null ? BigDecimal.ZERO : rs.getBigDecimal(9);
                byStaff.computeIfAbsent(s.staffId, k -> new ArrayList<>()).add(s);
            }, place.id);
            LocalDate first = jdbc.query("""
                    select min(s.start_time) from showtimes s join auditoriums a on a.id = s.auditorium_id
                    where a.cinema_id = ? and s.start_time >= ? and s.status <> 'CANCELLED'""",
                    rs -> rs.next() && time(rs, 1) != null ? time(rs, 1).toLocalDate() : today, place.id, ts(from));
            Ids shiftIds = new Ids("staff_shifts");
            List<Shift[]> days = new ArrayList<>();
            for (LocalDate day = first; day.isBefore(today.plusDays(SHIFT_DAYS_AHEAD)); day = day.plusDays(1)) {
                long[] crew = crew(place.staff, day);
                Shift morning = plan(byStaff, shiftIds, crew[0], day.atTime(MORNING_START), day.atTime(MORNING_END));
                Shift evening = crew[1] < 0 ? null : plan(byStaff, shiftIds, crew[1], day.atTime(EVENING_START), day.plusDays(1).atTime(EVENING_END));
                days.add(new Shift[]{morning, evening});
            }
            for (Shift[] pair : days) {
                advance(pair[0], null, pair[1]);
                advance(pair[1], pair[0], null);
            }
            byStaff.values().forEach(place.shifts::addAll);
            place.shifts.sort(Comparator.comparing((Shift s) -> s.start).thenComparing(s -> s.id));

            List<Object[]> inserts = new ArrayList<>(), updates = new ArrayList<>();
            for (Shift s : place.shifts) {
                if (s.fresh) {
                    inserts.add(new Object[]{s.id, s.staffId, place.id, place.managerId, ts(s.start), ts(s.end)});
                    shiftCount++;
                }
                if (s.changed) updates.add(new Object[]{s.status, ts(s.actualStart), s.actualStart == null ? null : s.staffId, s.opening,
                        ts(s.closedAt), s.closedAt == null ? null : s.staffId, s.closingNote, s.handoffNote, s.handedTo, s.id});
            }
            batch("""
                    insert into staff_shifts (id, staff_id, cinema_id, assigned_by_manager_id, shift_start, shift_end, status,
                        opening_cash, total_pos_revenue) values (?, ?, ?, ?, ?, ?, 'SCHEDULED', 0, 0)""", inserts);
            batch("""
                    update staff_shifts set status = ?, actual_start = ?, confirmed_by_id = ?, opening_cash = ?, closed_at = ?,
                        closed_by_id = ?, closing_note = ?, handoff_note = ?, handed_over_to_shift_id = ? where id = ?""", updates);
        }

        /** 3 nhân viên trở lên: xoay vòng theo ngày (sáng hôm nay, chiều hôm sau, nghỉ). 2 người: đổi ca sáng/chiều theo tuần. */
        long[] crew(List<Long> staff, LocalDate day) {
            int n = staff.size();
            long d = day.toEpochDay();
            if (n >= 3) return new long[]{staff.get(Math.floorMod(d, n)), staff.get(Math.floorMod(d - 1, n))};
            if (n == 2) {
                int a = Math.floorMod(Math.floorDiv(d + 3, 7), 2); // tuần tính từ thứ Hai
                return new long[]{staff.get(a), staff.get(1 - a)};
            }
            return new long[]{staff.get(0), -1};
        }

        Shift plan(Map<Long, List<Shift>> byStaff, Ids ids, long staff, LocalDateTime start, LocalDateTime end) {
            List<Shift> mine = byStaff.computeIfAbsent(staff, k -> new ArrayList<>());
            for (Shift s : mine) {
                if (s.start.isBefore(end) && start.isBefore(s.end)) return s.start.equals(start) ? s : null;
            }
            Shift s = new Shift();
            s.id = ids.next(); s.staffId = staff; s.start = start; s.end = end; s.status = "SCHEDULED"; s.fresh = true;
            mine.add(s);
            return s;
        }

        /** Như nhân viên làm trên ứng dụng: xác nhận đầu ca, ca sáng bàn giao cho ca chiều, ca chiều nộp tiền vào két. */
        void advance(Shift s, Shift before, Shift after) {
            if (s == null) return;
            Random r = new Random(s.id * 92_821L);
            if ("SCHEDULED".equals(s.status) && s.actualStart == null && s.closedAt == null && !s.start.isAfter(now)) {
                boolean handed = before != null && Objects.equals(before.handedTo, s.id) && before.closedAt != null;
                LocalDateTime begin = handed ? before.closedAt.plusMinutes(1 + r.nextInt(4)) : s.start.minusMinutes(3 + r.nextInt(13));
                if (!begin.isAfter(now) && begin.isBefore(s.end)) {
                    s.actualStart = begin; s.status = "IN_PROGRESS"; s.opening = FLOAT_CASH;
                    s.changed = s.confirmedNow = true;
                }
            }
            if ("IN_PROGRESS".equals(s.status) && s.closedAt == null && !s.end.isAfter(now)) {
                boolean morning = s.start.toLocalTime().equals(MORNING_START);
                LocalDateTime close = morning ? s.end.minusMinutes(10 + r.nextInt(11)) : s.end.plusMinutes(r.nextInt(11));
                if (close.isAfter(now)) close = now;
                if (!close.isAfter(s.actualStart)) close = s.actualStart.plusMinutes(1);
                s.closedAt = close; s.status = "COMPLETED"; s.changed = s.closedNow = true;
                if (morning && after != null && "SCHEDULED".equals(after.status) && after.actualStart == null && after.staffId != s.staffId) {
                    s.handedTo = after.id;
                    s.closingNote = s.handoffNote = "Bàn giao ca chiều, đã đếm đủ tiền mặt";
                } else {
                    s.closingNote = "Kết ca, nộp tiền mặt về két rạp";
                }
            }
        }

        Shift onDuty(Place place, LocalDateTime t) {
            for (Shift s : place.shifts) if (s.covers(t, now)) return s;
            return null;
        }

        // ---- Bán hàng -----------------------------------------------------------------------------------------

        void menus(List<Place> places) {
            Map<Long, Place> byId = places.stream().collect(Collectors.toMap(p -> p.id, p -> p));
            jdbc.query("""
                    select i.cinema_id, p.sku, p.id, p.name, p.price from cinema_inventories i join products p on p.id = i.product_id
                    where i.sale_status = 'AVAILABLE' and p.status = 'ACTIVE' and i.cinema_id in (%s)""".formatted(ids(byId.keySet())),
                    rs -> { byId.get(rs.getLong(1)).menu.put(rs.getString(2), new Item(rs.getLong(3), rs.getString(4), rs.getBigDecimal(5))); });
        }

        /** Vé mẫu bán trước ở lần chạy trước cho suất nay đã chiếu: khách đến soát vé và nhận combo như vé mới bán. */
        void catchUp(List<Place> places) {
            Map<Long, Place> byId = places.stream().collect(Collectors.toMap(p -> p.id, p -> p));
            List<Object[]> checkins = new ArrayList<>(), served = new ArrayList<>(), items = new ArrayList<>();
            jdbc.query("""
                    select o.id, a.cinema_id, s.start_time, max(p.paid_at), bool_or(t.checkin_status = 'VALID'), o.fnb_fulfillment_status
                    from orders o join tickets t on t.order_id = o.id join showtimes s on s.id = t.showtime_id
                    join auditoriums a on a.id = s.auditorium_id join users c on c.id = o.customer_id
                    join payments p on p.order_id = o.id and p.status = 'SUCCESS'
                    where c.email like ? and o.payment_status = 'PAID' and s.start_time >= ? and s.start_time <= ?
                    group by o.id, a.cinema_id, s.start_time, o.fnb_fulfillment_status""", rs -> {
                Place place = byId.get(rs.getLong(2));
                if (place == null) return;
                long order = rs.getLong(1);
                LocalDateTime start = time(rs, 3), paid = time(rs, 4);
                Random r = new Random(order * 7_727L);
                if (rs.getBoolean(5) && r.nextDouble() < 0.92) {
                    LocalDateTime t = later(start.minusMinutes(2 + r.nextInt(24)), paid.plusMinutes(1));
                    Shift duty = t.isAfter(now) ? null : onDuty(place, t);
                    if (duty != null) checkins.add(new Object[]{ts(t), duty.staffId, order});
                }
                if ("UNCLAIMED".equals(rs.getString(6))) {
                    LocalDateTime t = later(start.minusMinutes(5 + r.nextInt(26)), paid.plusMinutes(1));
                    Shift duty = t.isAfter(now) ? null : onDuty(place, t);
                    if (duty != null) { served.add(new Object[]{ts(t), duty.staffId, order}); items.add(new Object[]{order}); }
                }
            }, CUSTOMER_EMAILS, ts(floor), ts(now));
            batch("update tickets set checkin_status = 'CHECKED_IN', checked_in_at = ?, checked_in_by_staff_id = ? where order_id = ? and checkin_status = 'VALID'", checkins);
            batch("update orders set fnb_fulfillment_status = 'SERVED', served_at = ?, served_by_staff_id = ? where id = ? and fnb_fulfillment_status = 'UNCLAIMED'", served);
            batch("update order_products set item_status = 'SERVED' where order_id = ? and item_status = 'UNCLAIMED'", items);
        }

        void sell(List<Room> rooms) {
            Map<Long, Room> byRoom = rooms.stream().collect(Collectors.toMap(r -> r.id, r -> r));
            String window = "select id from showtimes where auditorium_id in (" + ids(byRoom.keySet()) + ") and start_time >= ? and start_time < ?";
            Map<Long, Map<Integer, BigDecimal>> prices = new HashMap<>();
            jdbc.query("select showtime_id, seat_type_id, price from showtime_prices where showtime_id in (" + window + ")",
                    rs -> { prices.computeIfAbsent(rs.getLong(1), k -> new HashMap<>()).put(rs.getInt(2), rs.getBigDecimal(3)); }, ts(from), ts(to));
            Map<Long, Set<Long>> busy = new HashMap<>();
            jdbc.query("""
                    select showtime_id, seat_id from tickets where showtime_id in (%1$s)
                    union all select showtime_id, seat_id from seat_holds where status = 'HOLDING' and showtime_id in (%1$s)""".formatted(window),
                    rs -> { busy.computeIfAbsent(rs.getLong(1), k -> new HashSet<>()).add(rs.getLong(2)); }, ts(from), ts(to), ts(from), ts(to));
            Map<Long, Integer> sold = new HashMap<>();
            jdbc.query("""
                    select t.showtime_id, count(*) from tickets t join orders o on o.id = t.order_id
                    left join users c on c.id = o.customer_id left join users s on s.id = o.staff_id
                    where t.showtime_id in (%s) and (c.email like ? or s.email like ?) group by t.showtime_id""".formatted(window),
                    rs -> { sold.put(rs.getLong(1), rs.getInt(2)); }, ts(from), ts(to), CUSTOMER_EMAILS, STAFF_EMAILS);
            List<Show> shows = jdbc.query("""
                    select s.id, s.auditorium_id, s.movie_id, m.title, m.release_date, s.start_time, s.created_at
                    from showtimes s join movies m on m.id = s.movie_id
                    where s.id in (%s) and s.status = 'OPEN_FOR_SALE' order by s.start_time, s.id""".formatted(window),
                    (rs, i) -> new Show(rs.getLong(1), byRoom.get(rs.getLong(2)), rs.getLong(3), rs.getString(4),
                            rs.getDate(5) == null ? null : rs.getDate(5).toLocalDate(), time(rs, 6), time(rs, 7),
                            prices.getOrDefault(rs.getLong(1), Map.of())), ts(from), ts(to));

            for (Show show : shows) {
                if (show.prices().isEmpty()) continue;
                int already = sold.getOrDefault(show.id(), 0);
                int need = (int) Math.round(target(show) * share(show.start())) - already;
                if (need <= 0) continue;
                Set<Long> taken = busy.computeIfAbsent(show.id(), k -> new HashSet<>());
                Random r = new Random(show.id() * 1_000_003L + already * 31L + now.toLocalDate().toEpochDay());
                for (int attempt = 0; need > 0 && attempt < 300; attempt++) {
                    int size = Math.min(groupSize(r), need);
                    boolean couple = size == 2 && r.nextDouble() < 0.3;
                    List<Cell> seats = seats(show, taken, couple ? 1 : size, couple, r);
                    if (seats.isEmpty()) continue;
                    Timing timing = timing(show, r);
                    if (timing == null) break;
                    boolean refunded = order(show, seats, couple ? 2 : size, timing, r);
                    if (!refunded) {
                        seats.forEach(c -> taken.add(c.id()));
                        need -= seats.size();
                    }
                }
            }
        }

        /** Chỉ tiêu vé của suất (cố định theo mã suất): đông cuối tuần, buổi tối, phim mới ra, tùy rạp và tùy phim. */
        int target(Show show) {
            Random r = new Random(show.id() * 0x9E3779B97F4A7C15L);
            double occupancy = 0.12;
            occupancy *= switch (show.start().getDayOfWeek()) {
                case SATURDAY -> 1.45;
                case SUNDAY -> 1.3;
                case FRIDAY -> 1.0;
                default -> 0.75;
            };
            int hour = show.start().getHour();
            occupancy *= hour < 12 ? 0.45 : hour < 17 ? 0.75 : hour < 21 ? 1.35 : 0.9;
            occupancy *= 0.6 + new Random(show.movieId() * 7_919L).nextDouble() * 0.8;
            if (show.release() != null && !show.start().toLocalDate().isAfter(show.release().plusDays(10))) occupancy *= 1.25;
            occupancy *= show.room().place.appeal;
            occupancy *= 0.7 + r.nextDouble() * 0.6;
            return (int) Math.round(show.room().seats * Math.min(occupancy, 0.9));
        }

        /** Phần chỉ tiêu đã bán tới lúc này: suất đã chiếu bán đủ, suất càng gần càng nhiều vé bán trước. */
        double share(LocalDateTime start) {
            if (!start.isAfter(now)) return 1;
            long hours = Duration.between(now, start).toHours();
            return hours < 6 ? 0.8 : hours < 24 ? 0.6 : hours < 48 ? 0.4 : hours < 72 ? 0.3 : 0.2;
        }

        int groupSize(Random r) {
            double u = r.nextDouble();
            return u < 0.18 ? 1 : u < 0.68 ? 2 : u < 0.80 ? 3 : u < 0.94 ? 4 : u < 0.97 ? 5 : 6;
        }

        /** Ghế liền nhau cùng hàng, cùng loại, còn trống; ưu tiên hàng giữa-sau và giữa hàng như khách thường chọn. */
        List<Cell> seats(Show show, Set<Long> taken, int size, boolean couple, Random r) {
            List<Cell> best = List.of();
            double bestScore = Double.NEGATIVE_INFINITY;
            List<List<Cell>> rows = show.room().rows;
            for (int ri = 0; ri < rows.size(); ri++) {
                List<Cell> row = rows.get(ri);
                double depth = rows.size() == 1 ? 0.5 : (double) ri / (rows.size() - 1);
                double rowMid = (row.get(0).x() + row.get(row.size() - 1).x() + row.get(row.size() - 1).width()) / 2.0;
                double rowWidth = Math.max(1, row.get(row.size() - 1).x() + row.get(row.size() - 1).width() - row.get(0).x());
                for (int i = 0; i + size <= row.size(); i++) {
                    Cell first = row.get(i);
                    if ((first.width() > 1) != couple) continue;
                    boolean ok = true;
                    for (int j = i; j < i + size && ok; j++) {
                        Cell c = row.get(j);
                        ok = !taken.contains(c.id()) && c.typeId() == first.typeId() && show.prices().containsKey(c.typeId())
                                && (j == i || c.x() == row.get(j - 1).x() + row.get(j - 1).width());
                    }
                    if (!ok) continue;
                    Cell last = row.get(i + size - 1);
                    double mid = (first.x() + last.x() + last.width()) / 2.0;
                    double score = -Math.abs(depth - 0.68) * 3 - Math.abs(mid - rowMid) / rowWidth * 2 + r.nextDouble() * 1.5;
                    if (score > bestScore) { bestScore = score; best = row.subList(i, i + size); }
                }
            }
            return best;
        }

        /** Suất đã chiếu: 40% mua tại quầy trong ca đang mở; còn lại mua online, càng gần giờ chiếu càng nhiều. */
        Timing timing(Show show, Random r) {
            Place place = show.room().place;
            if (!show.start().isAfter(now) && r.nextDouble() < 0.4) {
                LocalDateTime lo = later(show.start().minusMinutes(90), floor), hi = earlier(show.start().minusMinutes(5), now);
                for (Shift s : place.shifts) {
                    if (!s.acceptsSales()) continue;
                    LocalDateTime a = later(lo, s.actualStart.plusMinutes(1)), b = earlier(hi, s.until(now));
                    if (a.isBefore(b)) return new Timing(between(a, b, r), s);
                }
            }
            if (everyone.isEmpty()) return null;
            LocalDateTime lo = later(show.start().minusDays(7), floor);
            if (show.createdAt() != null) lo = later(lo, show.createdAt().plusMinutes(1));
            LocalDateTime hi = earlier(show.start().minusMinutes(10), now);
            if (!lo.isBefore(hi)) return null;
            double u = r.nextDouble();
            return new Timing(hi.minusSeconds((long) (Duration.between(lo, hi).getSeconds() * u * u)), null);
        }

        Customer customer(Place place, Random r) {
            List<Customer> pool = !place.regulars.isEmpty() && r.nextDouble() < 0.8 ? place.regulars : everyone;
            // 1/4 số đơn đến từ nhóm khách quen (10% đầu danh sách), còn lại chia đều cho mọi khách.
            int range = r.nextDouble() < 0.25 ? Math.max(1, pool.size() / 10) : pool.size();
            return pool.get(r.nextInt(range));
        }

        Map<Item, Integer> snacks(Place place, int people, boolean counter, Random r) {
            Map<Item, Integer> lines = new LinkedHashMap<>();
            if (r.nextDouble() >= (counter ? 0.55 : 0.45)) return lines;
            int left = people;
            if (left >= 3 && r.nextDouble() < 0.55) { add(lines, place, "BB-COMBO-FAMILY", 1); left -= 4; }
            while (left >= 2) {
                add(lines, place, r.nextDouble() < 0.7 ? "BB-COMBO-COUPLE" : "BB-COMBO-CHEESE", 1);
                left -= 2;
                if (r.nextDouble() < 0.4) break;
            }
            if (left == 1 && r.nextDouble() < 0.6) add(lines, place, r.nextDouble() < 0.7 ? "BB-COMBO-SOLO" : "BB-POP-BUTTER-M", 1);
            if (r.nextDouble() < 0.25) add(lines, place, pick(r, DRINKS), 1 + r.nextInt(2));
            if (lines.isEmpty()) add(lines, place, "BB-COMBO-SOLO", 1);
            return lines;
        }

        void add(Map<Item, Integer> lines, Place place, String sku, int quantity) {
            Item item = place.menu.get(sku);
            if (item != null) lines.merge(item, quantity, Integer::sum);
        }

        /** Ghi một đơn vé như BookingService; trả về true nếu khách đã hủy (vé bị xóa, ghế trả lại cho suất). */
        boolean order(Show show, List<Cell> seats, int people, Timing timing, Random r) {
            Place place = show.room().place;
            boolean counter = timing.shift() != null, qr = counter && r.nextDouble() < 0.3;
            boolean started = !show.start().isAfter(now);
            LocalDateTime paid = timing.at();
            long orderId = orderIds.next();
            String code = orderCode();
            Customer customer = counter ? null : customer(place, r);
            Map<Item, Integer> lines = snacks(place, people, counter, r);
            BigDecimal ticketTotal = seats.stream().map(c -> show.prices().get(c.typeId())).reduce(BigDecimal.ZERO, BigDecimal::add);
            BigDecimal productTotal = lines.entrySet().stream().map(e -> e.getKey().price().multiply(BigDecimal.valueOf(e.getValue())))
                    .reduce(BigDecimal.ZERO, BigDecimal::add);
            BigDecimal total = ticketTotal.add(productTotal);
            LocalDateTime created = paid.minusSeconds(counter ? 20 + r.nextInt(70) : 60 + r.nextInt(180));
            // Phiên chọn ghế như BookingService.startSession: 10 phút, không quá giờ chiếu; đơn giữ ghế tối đa 5 phút.
            LocalDateTime opened = created.minusSeconds(counter ? 20 + r.nextInt(70) : 30 + r.nextInt(210));
            LocalDateTime sessionEnd = earlier(opened.plusMinutes(10), show.start());
            LocalDateTime deadline = earlier(created.plusMinutes(5), sessionEnd);

            LocalDateTime refundAt = null; // khách tự hủy khi còn trên 24 giờ: hoàn 100%
            LocalDateTime lastFullRefund = show.start().minusHours(24);
            if (!counter && r.nextDouble() < 0.035 && Duration.between(paid, lastFullRefund).toHours() >= 2) {
                LocalDateTime t = between(paid.plusMinutes(30), lastFullRefund, r);
                if (!t.isAfter(now)) refundAt = t;
            }
            LocalDateTime checkedAt = null;
            Long checker = null;
            if (started && refundAt == null && r.nextDouble() < 0.92) {
                LocalDateTime t = later(show.start().minusMinutes(2 + r.nextInt(24)), paid.plusMinutes(1));
                Shift duty = t.isAfter(now) ? null : onDuty(place, t);
                if (duty != null) { checkedAt = t; checker = duty.staffId; }
            }
            LocalDateTime servedAt = null;
            Long servedBy = null;
            if (!lines.isEmpty() && refundAt == null && (counter || started)) {
                LocalDateTime t = counter ? earlier(paid.plusMinutes(1 + r.nextInt(3)), timing.shift().until(now))
                        : later(show.start().minusMinutes(5 + r.nextInt(26)), paid.plusMinutes(1));
                Shift duty = t.isAfter(now) ? null : counter ? timing.shift() : onDuty(place, t);
                if (duty != null) { servedAt = t; servedBy = duty.staffId; }
            }
            String fnb = lines.isEmpty() || refundAt != null ? "NONE" : servedAt != null ? "SERVED" : "UNCLAIMED";

            orderRows.add(new Object[]{orderId, code, customer == null ? null : customer.id(), counter ? timing.shift().staffId : null,
                    counter ? timing.shift().id : null, place.id, counter ? "POS_COUNTER" : "ONLINE_APP", ticketTotal, productTotal, total,
                    refundAt == null ? "PAID" : "REFUNDED", fnb, ts(servedAt), servedBy,
                    counter ? "Khách tại quầy" : customer.name(), counter ? null : customer.email(), counter ? null : customer.phone(),
                    counter && !qr ? null : UUID.randomUUID(), ts(deadline), ts(created)});
            // Đơn đã trả giữ phiên ở CHECKOUT; đơn đã hoàn tiền thì phiên bị dọn thành EXPIRED như BookingService.cleanup.
            sessionRows.add(new Object[]{UUID.randomUUID(), counter ? timing.shift().staffId : customer.id(), show.id(), orderId,
                    refundAt == null ? "CHECKOUT" : "EXPIRED", ts(opened), ts(sessionEnd)});
            paymentRows.add(new Object[]{paymentIds.next(), orderId, total, "SUCCESS", counter && !qr ? "CASH_AT_COUNTER" : "DEMO_QR",
                    (counter ? "POS-" : "DEMO-") + code, ts(paid)});
            List<Map<String, Object>> cancelled = new ArrayList<>();
            for (Cell seat : seats) {
                String ticket = (counter ? "BB-TKT-" : "BB-DEMO-") + UUID.randomUUID();
                BigDecimal price = show.prices().get(seat.typeId());
                if (refundAt == null) {
                    ticketRows.add(new Object[]{ticketIds.next(), orderId, show.id(), seat.id(), price, ticket, sha256(ticket),
                            checkedAt == null ? "VALID" : "CHECKED_IN", ts(checkedAt), checker});
                    tickets++;
                } else {
                    Map<String, Object> line = new LinkedHashMap<>();
                    line.put("code", ticket); line.put("seat", seat.label()); line.put("price", price); line.put("checkedInAt", null);
                    cancelled.add(line);
                }
            }
            for (Map.Entry<Item, Integer> line : lines.entrySet()) {
                Item item = line.getKey();
                productRows.add(new Object[]{productIds.next(), orderId, item.id(), item.name(), line.getValue(), item.price(),
                        item.price().multiply(BigDecimal.valueOf(line.getValue())), servedAt != null ? "SERVED" : "UNCLAIMED"});
            }
            if (refundAt != null) {
                Map<String, Object> details = new LinkedHashMap<>();
                details.put("showtimeId", show.id()); details.put("film", show.film()); details.put("start", show.start().toString());
                details.put("tickets", cancelled);
                refundRows.add(new Object[]{refundIds.next(), orderId, total, BigDecimal.ZERO, 100, "CUSTOMER_CANCEL", "DEMO_QR",
                        "Khách hủy vé online", customer.id(), ts(refundAt), json(details)});
                paymentRows.add(new Object[]{paymentIds.next(), orderId, total.negate(), "REFUNDED", "DEMO_QR", "RF-" + code, ts(refundAt)});
                refunds++;
            }
            if (counter) timing.shift().sold = true;
            if (customer != null) earns.add(new Earn(customer.id(), orderId, total, paid, refundAt));
            orders++;
            return refundAt != null;
        }

        /** Đơn chỉ mua bắp nước tại quầy (tiền mặt hoặc QR) trong các ca chưa có đơn loại này. */
        void counterSnacks(Place place) {
            List<Shift> open = place.shifts.stream().filter(Shift::acceptsSales).toList();
            if (open.isEmpty() || place.menu.isEmpty()) return;
            Set<Long> done = new HashSet<>(jdbc.queryForList("select distinct shift_id from orders where ticket_subtotal = 0 and shift_id in ("
                    + ids(open.stream().map(s -> s.id).toList()) + ")", Long.class));
            for (Shift s : open) {
                if (done.contains(s.id)) continue;
                LocalDateTime a = later(s.actualStart.plusMinutes(5), floor), b = earlier(s.until(now), now);
                long minutes = Duration.between(a, b).toMinutes();
                if (minutes < 30) continue;
                Random r = new Random(s.id * 1_000_037L);
                int count = (int) Math.max(1, Math.round((2 + r.nextInt(5)) * Math.min(1.0, minutes / 450.0)));
                for (int i = 0; i < count; i++) {
                    Map<Item, Integer> lines = new LinkedHashMap<>();
                    add(lines, place, pick(r, SNACKS), 1 + (r.nextDouble() < 0.3 ? 1 : 0));
                    if (r.nextDouble() < 0.5) add(lines, place, pick(r, DRINKS), 1 + r.nextInt(2));
                    if (lines.isEmpty()) continue;
                    LocalDateTime paid = between(a, b, r);
                    boolean qr = r.nextDouble() < 0.35;
                    long orderId = orderIds.next();
                    String code = orderCode();
                    BigDecimal total = lines.entrySet().stream().map(e -> e.getKey().price().multiply(BigDecimal.valueOf(e.getValue())))
                            .reduce(BigDecimal.ZERO, BigDecimal::add);
                    LocalDateTime created = paid.minusSeconds(30 + r.nextInt(60));
                    LocalDateTime servedAt = earlier(paid.plusMinutes(1 + r.nextInt(3)), s.until(now));
                    boolean served = !servedAt.isAfter(now);
                    orderRows.add(new Object[]{orderId, code, null, s.staffId, s.id, place.id, "POS_COUNTER", BigDecimal.ZERO, total, total,
                            "PAID", served ? "SERVED" : "UNCLAIMED", served ? ts(servedAt) : null, served ? s.staffId : null,
                            "Khách mua dịch vụ", null, null, qr ? UUID.randomUUID() : null, qr ? ts(created.plusMinutes(5)) : null, ts(created)});
                    paymentRows.add(new Object[]{paymentIds.next(), orderId, total, "SUCCESS", qr ? "DEMO_QR" : "CASH_AT_COUNTER",
                            (qr ? "POS-QR-" : "POS-") + code, ts(paid)});
                    for (Map.Entry<Item, Integer> line : lines.entrySet()) {
                        Item item = line.getKey();
                        productRows.add(new Object[]{productIds.next(), orderId, item.id(), item.name(), line.getValue(), item.price(),
                                item.price().multiply(BigDecimal.valueOf(line.getValue())), served ? "SERVED" : "UNCLAIMED"});
                    }
                    s.sold = true;
                    orders++;
                }
            }
        }

        void write() {
            batch("""
                    insert into orders (id, order_code, customer_id, staff_id, shift_id, cinema_id, order_channel, ticket_subtotal,
                        product_subtotal, discount_amount, points_used, points_discount_amount, final_amount, payment_status,
                        fnb_fulfillment_status, served_at, served_by_staff_id, recipient_name, recipient_email, recipient_phone,
                        demo_payment_token, expires_at, created_at)
                    values (?, ?, ?, ?, ?, ?, ?, ?, ?, 0, 0, 0, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)""", orderRows);
            batch("""
                    insert into booking_sessions (id, user_id, showtime_id, order_id, status, started_at, expires_at)
                    values (?, ?, ?, ?, ?, ?, ?)""", sessionRows);
            batch("insert into payments (id, order_id, amount, status, payment_method, transaction_ref, paid_at) values (?, ?, ?, ?, ?, ?, ?)", paymentRows);
            batch("""
                    insert into order_products (id, order_id, product_id, item_name, quantity, unit_price, total_price, item_status)
                    values (?, ?, ?, ?, ?, ?, ?, ?)""", productRows);
            batch("""
                    insert into tickets (id, order_id, showtime_id, seat_id, price, ticket_code, qr_code_hash, checkin_status,
                        checked_in_at, checked_in_by_staff_id) values (?, ?, ?, ?, ?, ?, ?, ?, ?, ?)""", ticketRows);
            batch("""
                    insert into refunds (id, order_id, amount, fee, refund_percent, kind, payment_method, reason, requested_by_id,
                        created_at, details_json) values (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, cast(? as jsonb))""", refundRows);
        }

        /** Điểm như LoyaltyService: cộng khi thanh toán theo hạng lúc đó, thu lại khi hoàn tiền; hạng theo điểm tích lũy. */
        void points() {
            if (earns.isEmpty()) return;
            List<MembershipTier> active = tiers.findByIsActiveTrueOrderByMinPointsRequiredAsc();
            Map<Long, long[]> state = new HashMap<>(); // [số dư, điểm tích lũy]
            jdbc.query("""
                    select u.id, u.current_points, coalesce((select sum(h.points_change) from point_histories h
                        where h.user_id = u.id and h.reason = 'EARN_FROM_ORDER'
                          and not exists (select 1 from point_histories x where x.order_id = h.order_id and x.reason = 'REVOKE_EARN')), 0)
                    from users u where u.id in (%s)""".formatted(ids(earns.stream().map(Earn::customer).distinct().toList())),
                    rs -> { state.put(rs.getLong(1), new long[]{rs.getLong(2), rs.getLong(3)}); });
            record Event(Earn earn, LocalDateTime at, boolean revoke) {}
            List<Event> events = new ArrayList<>();
            for (Earn e : earns) {
                events.add(new Event(e, e.at(), false));
                if (e.refundedAt() != null) events.add(new Event(e, e.refundedAt(), true));
            }
            events.sort(Comparator.comparing(Event::at).thenComparing(Event::revoke));
            Ids ids = new Ids("point_histories");
            Map<Long, Integer> earned = new HashMap<>();
            List<Object[]> rows = new ArrayList<>();
            for (Event event : events) {
                Earn e = event.earn();
                long[] s = state.get(e.customer());
                if (!event.revoke()) {
                    int points = LoyaltyService.points(e.paid(), LoyaltyService.tierFor(active, s[1]));
                    if (points <= 0) continue;
                    s[0] += points; s[1] += points;
                    earned.put(e.order(), points);
                    rows.add(new Object[]{ids.next(), e.customer(), e.order(), points, (int) s[0], LoyaltyService.EARN_FROM_ORDER, ts(event.at())});
                } else {
                    Integer points = earned.get(e.order());
                    if (points == null) continue;
                    int taken = (int) Math.min(points, s[0]);
                    s[0] -= taken; s[1] -= points;
                    rows.add(new Object[]{ids.next(), e.customer(), e.order(), -taken, (int) s[0], LoyaltyService.REVOKE_EARN, ts(event.at())});
                }
            }
            batch("insert into point_histories (id, user_id, order_id, points_change, balance_after, reason, created_at) values (?, ?, ?, ?, ?, ?, ?)", rows);
            List<Object[]> users = new ArrayList<>();
            state.forEach((id, s) -> {
                MembershipTier tier = LoyaltyService.tierFor(active, s[1]);
                users.add(new Object[]{(int) s[0], tier == null ? null : tier.getId(), id});
            });
            batch("update users set current_points = ?, tier_id = ? where id = ?", users);
        }

        /** Tiền ca như StaffOperations: doanh thu quầy = tổng đơn đã trả; tiền cuối ca = đầu ca + tiền mặt thu trong ca. */
        void settle(Place place) {
            for (Shift s : place.shifts) {
                if (!s.confirmedNow && !s.closedNow && !s.sold) continue;
                if (s.confirmedNow) {
                    jdbc.update("""
                            update staff_shifts e set opening_cash = m.closing_cash from staff_shifts m
                            where m.handed_over_to_shift_id = e.id and e.id = ? and m.closing_cash is not null""", s.id);
                }
                jdbc.update("""
                        update staff_shifts s set total_pos_revenue = coalesce((select sum(o.final_amount) from orders o
                            where o.shift_id = s.id and o.order_channel = 'POS_COUNTER' and o.payment_status = 'PAID'), 0) where s.id = ?""", s.id);
                if (s.closedNow) {
                    jdbc.update("""
                            update staff_shifts s set closing_cash = s.opening_cash + coalesce((select sum(p.amount) from payments p
                                join orders o on o.id = p.order_id where o.shift_id = s.id and p.status = 'SUCCESS'
                                and p.payment_method = 'CASH_AT_COUNTER'), 0) where s.id = ?""", s.id);
                }
            }
        }

        LocalDateTime between(LocalDateTime a, LocalDateTime b, Random r) {
            long seconds = Math.max(0, Duration.between(a, b).getSeconds());
            return a.plusSeconds((long) (r.nextDouble() * seconds));
        }

        long count(String sql, Object... args) {
            Long value = jdbc.queryForObject(sql, Long.class, args);
            return value == null ? 0 : value;
        }

        void batch(String sql, List<Object[]> rows) {
            for (int i = 0; i < rows.size(); i += 1000) jdbc.batchUpdate(sql, rows.subList(i, Math.min(rows.size(), i + 1000)));
        }
    }

    // ---- Tiện ích --------------------------------------------------------------------------------------------------

    private static final String[] SURNAMES = {"Nguyễn", "Nguyễn", "Nguyễn", "Nguyễn", "Trần", "Trần", "Lê", "Lê", "Phạm", "Hoàng",
            "Huỳnh", "Phan", "Vũ", "Võ", "Đặng", "Bùi", "Đỗ", "Hồ", "Ngô", "Dương", "Lý"};
    private static final String[] MALE_MIDDLE = {"Văn", "Đức", "Minh", "Quốc", "Hoàng", "Gia", "Thành", "Hữu", "Anh", "Tuấn", "Công"};
    private static final String[] MALE_GIVEN = {"An", "Bảo", "Cường", "Dũng", "Đạt", "Hải", "Hiếu", "Hoàng", "Huy", "Khang", "Khoa",
            "Kiên", "Long", "Lâm", "Minh", "Nam", "Nghĩa", "Phong", "Phúc", "Quân", "Quang", "Sơn", "Tài", "Thắng", "Thịnh", "Trí",
            "Trung", "Tùng", "Việt", "Vinh"};
    private static final String[] FEMALE_MIDDLE = {"Thị", "Ngọc", "Thu", "Thanh", "Minh", "Bảo", "Hoài", "Khánh", "Phương", "Mai", "Diệu"};
    private static final String[] FEMALE_GIVEN = {"Anh", "Châu", "Chi", "Dung", "Duyên", "Giang", "Hà", "Hạnh", "Hằng", "Hiền", "Hoa",
            "Hương", "Huyền", "Lan", "Linh", "Loan", "Mai", "My", "Ngân", "Nhi", "Nhung", "Oanh", "Phương", "Quyên", "Quỳnh", "Tâm",
            "Thảo", "Trang", "Uyên", "Vy", "Yến"};
    private static final String[] DRINKS = {"BB-DRINK-COKE-L", "BB-DRINK-COKE-L", "BB-DRINK-PEACH-TEA", "BB-DRINK-WATER", "BB-DRINK-SPRITE-L"};
    private static final String[] SNACKS = {"BB-POP-BUTTER-M", "BB-POP-BUTTER-L", "BB-POP-CHEESE-L", "BB-POP-CARAMEL-L", "BB-COMBO-SOLO"};

    private static String pick(Random r, String[] values) { return values[r.nextInt(values.length)]; }

    /** "BB Cinema Hoàn Kiếm" → "hoankiem". */
    static String slug(String name) {
        String plain = Normalizer.normalize(name.replace("BB Cinema", ""), Normalizer.Form.NFD).replaceAll("\\p{M}", "")
                .replace('đ', 'd').replace('Đ', 'D');
        return plain.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9]", "");
    }

    private static int number(String email) {
        String digits = email.replaceAll("^khachmau(\\d+)@.*$", "$1");
        try { return Integer.parseInt(digits); } catch (NumberFormatException e) { return 1; }
    }

    private static String orderCode() { return "BB-" + UUID.randomUUID().toString().replace("-", "").toUpperCase(Locale.ROOT); }

    private static String ids(Collection<Long> ids) {
        return ids.isEmpty() ? "null" : ids.stream().map(String::valueOf).collect(Collectors.joining(","));
    }

    private static Timestamp ts(LocalDateTime time) { return time == null ? null : Timestamp.valueOf(time); }

    private static LocalDateTime time(ResultSet rs, int column) throws SQLException {
        Timestamp value = rs.getTimestamp(column);
        return value == null ? null : value.toLocalDateTime();
    }

    private static LocalDateTime later(LocalDateTime a, LocalDateTime b) { return a.isAfter(b) ? a : b; }
    private static LocalDateTime earlier(LocalDateTime a, LocalDateTime b) { return a.isBefore(b) ? a : b; }

    private static String sha256(String code) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(code.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException error) {
            throw new IllegalStateException(error);
        }
    }

    private static String json(Object value) {
        try { return JSON.writeValueAsString(value); } catch (JsonProcessingException e) { throw new IllegalStateException(e); }
    }
}
