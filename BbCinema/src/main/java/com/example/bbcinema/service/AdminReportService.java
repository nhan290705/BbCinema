package com.example.bbcinema.service;

import com.example.bbcinema.enums.PaymentStatus;
import com.example.bbcinema.enums.SeatStatus;
import com.example.bbcinema.enums.ShowtimeStatus;
import jakarta.persistence.EntityManager;
import jakarta.persistence.TypedQuery;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.*;
import java.time.temporal.ChronoUnit;
import java.util.*;

/**
 * Báo cáo doanh thu toàn hệ thống cho Admin.
 * <ul>
 *   <li>Doanh thu: đơn đang ở trạng thái PAID, tính theo thời điểm thanh toán thành công đầu tiên (cùng định nghĩa với
 *       trang Quản lý rạp). Đơn đã hoàn tiền (REFUNDED) không được tính.</li>
 *   <li>Vé bán: vé của các đơn trên. Doanh thu vé theo phim là tổng giá vé (trước ưu đãi của đơn).</li>
 *   <li>Tỷ lệ lấp đầy: các suất chiếu (không tính suất đã hủy) có giờ chiếu trong kỳ = vé đã bán / số ghế (không tính lối đi).</li>
 * </ul>
 */
@Service
@Transactional(readOnly = true)
public class AdminReportService {
    public enum GroupBy { DAY, WEEK, MONTH }
    static final int MAX_DAYS = 366;

    public record Totals(BigDecimal revenue, BigDecimal ticketRevenue, BigDecimal productRevenue, BigDecimal discount,
                         long orders, long tickets, long showtimes, long soldSeats, long capacity, Double occupancy) {}
    public record Bucket(LocalDate start, LocalDate end, BigDecimal revenue, BigDecimal ticketRevenue,
                         BigDecimal productRevenue, BigDecimal discount, long orders, long tickets) {}
    public record MovieRow(Long movieId, String title, BigDecimal ticketRevenue, long tickets, long showtimes, Double occupancy) {}
    public record CinemaRow(Long cinemaId, String name, BigDecimal revenue, long orders, long tickets, long showtimes, Double occupancy) {}
    public record RevenueReport(LocalDate from, LocalDate to, GroupBy groupBy, Long cinemaId, Totals totals, List<Bucket> series,
                                List<MovieRow> movies, List<CinemaRow> cinemas, LocalDateTime generatedAt) {}

    private final EntityManager em;
    private final Clock clock;

    public AdminReportService(EntityManager em, Clock clock) { this.em = em; this.clock = clock; }

    public RevenueReport revenue(LocalDate from, LocalDate to, GroupBy groupBy, Long cinemaId) {
        LocalDate today = LocalDate.now(clock);
        if (to == null) to = today;
        if (from == null) from = to.minusDays(29);
        if (groupBy == null) groupBy = GroupBy.DAY;
        if (from.isAfter(to)) throw bad("Ngày bắt đầu phải trước hoặc bằng ngày kết thúc");
        if (ChronoUnit.DAYS.between(from, to) + 1 > MAX_DAYS) throw bad("Chỉ xem tối đa " + MAX_DAYS + " ngày trong một báo cáo");
        LocalDateTime start = from.atStartOfDay(), end = to.plusDays(1).atStartOfDay();

        Map<LocalDate, Acc> series = new LinkedHashMap<>();
        for (LocalDate bucket : buckets(from, to, groupBy)) series.put(bucket, new Acc());
        Map<Long, CinemaAcc> cinemas = new LinkedHashMap<>();
        Map<Long, MovieAcc> movies = new LinkedHashMap<>();
        Acc total = new Acc();

        // 1) Đơn đã thanh toán trong kỳ (một dòng mỗi đơn, theo lần thanh toán thành công đầu tiên).
        for (Object[] row : paidQuery("""
                select p.paidAt, p.amount, o.ticketSubtotal, o.productSubtotal, o.discountAmount, o.pointsDiscountAmount,
                       c.id, c.cinemaName
                from Order o join Payment p on p.order.id = o.id join o.cinema c
                """, cinemaId, start, end).getResultList()) {
            BigDecimal discount = money(row[4]).add(money(row[5]));
            Acc bucket = series.get(bucketStart(((LocalDateTime) row[0]).toLocalDate(), groupBy));
            for (Acc acc : new Acc[]{total, bucket}) acc.addOrder(money(row[1]), money(row[2]), money(row[3]), discount);
            cinemas.computeIfAbsent((Long) row[6], id -> new CinemaAcc((String) row[7])).addOrder(money(row[1]));
        }
        // 2) Vé của các đơn trên: số vé theo kỳ, theo phim, theo rạp.
        for (Object[] row : paidQuery("""
                select p.paidAt, t.price, m.id, m.title, c.id, c.cinemaName
                from Ticket t join t.order o join Payment p on p.order.id = o.id join t.showtime s join s.movie m join o.cinema c
                """, cinemaId, start, end).getResultList()) {
            Acc bucket = series.get(bucketStart(((LocalDateTime) row[0]).toLocalDate(), groupBy));
            total.tickets++;
            bucket.tickets++;
            movies.computeIfAbsent((Long) row[2], id -> new MovieAcc((String) row[3])).addTicket(money(row[1]));
            cinemas.computeIfAbsent((Long) row[4], id -> new CinemaAcc((String) row[5])).tickets++;
        }
        // 3) Lấp đầy: suất chiếu (không hủy) có giờ chiếu trong kỳ.
        long soldSeats = 0, capacity = 0, showtimeCount = 0;
        TypedQuery<Object[]> screenings = em.createQuery("""
                select s.id, m.id, m.title, c.id, c.cinemaName,
                       (select count(st) from Seat st where st.auditorium.id = a.id and st.status <> :aisle),
                       (select count(t) from Ticket t where t.showtime.id = s.id and t.order.paymentStatus = :paid)
                from Showtime s join s.movie m join s.auditorium a join a.cinema c
                where s.startTime >= :from and s.startTime < :to and s.status <> :cancelled
                """ + (cinemaId == null ? "" : " and c.id = :cinema"), Object[].class)
                .setParameter("aisle", SeatStatus.AISLE).setParameter("paid", PaymentStatus.PAID)
                .setParameter("from", start).setParameter("to", end).setParameter("cancelled", ShowtimeStatus.CANCELLED);
        if (cinemaId != null) screenings.setParameter("cinema", cinemaId);
        for (Object[] row : screenings.getResultList()) {
            long seats = ((Number) row[5]).longValue(), sold = ((Number) row[6]).longValue();
            showtimeCount++; capacity += seats; soldSeats += sold;
            movies.computeIfAbsent((Long) row[1], id -> new MovieAcc((String) row[2])).addScreening(seats, sold);
            cinemas.computeIfAbsent((Long) row[3], id -> new CinemaAcc((String) row[4])).addScreening(seats, sold);
        }

        List<Bucket> buckets = new ArrayList<>();
        for (var entry : series.entrySet()) {
            LocalDate bucketEnd = bucketEnd(entry.getKey(), groupBy);
            Acc acc = entry.getValue();
            buckets.add(new Bucket(entry.getKey().isBefore(from) ? from : entry.getKey(), bucketEnd.isAfter(to) ? to : bucketEnd,
                    acc.revenue, acc.ticketRevenue, acc.productRevenue, acc.discount, acc.orders, acc.tickets));
        }
        List<MovieRow> movieRows = movies.entrySet().stream()
                .map(e -> new MovieRow(e.getKey(), e.getValue().title, e.getValue().ticketRevenue, e.getValue().tickets,
                        e.getValue().showtimes, ratio(e.getValue().sold, e.getValue().capacity)))
                .sorted(Comparator.comparing(MovieRow::ticketRevenue).reversed().thenComparing(MovieRow::tickets, Comparator.reverseOrder())
                        .thenComparing(MovieRow::title)).toList();
        List<CinemaRow> cinemaRows = cinemas.entrySet().stream()
                .map(e -> new CinemaRow(e.getKey(), e.getValue().name, e.getValue().revenue, e.getValue().orders, e.getValue().tickets,
                        e.getValue().showtimes, ratio(e.getValue().sold, e.getValue().capacity)))
                .sorted(Comparator.comparing(CinemaRow::revenue).reversed().thenComparing(CinemaRow::name)).toList();
        Totals totals = new Totals(total.revenue, total.ticketRevenue, total.productRevenue, total.discount, total.orders,
                total.tickets, showtimeCount, soldSeats, capacity, ratio(soldSeats, capacity));
        return new RevenueReport(from, to, groupBy, cinemaId, totals, buckets, movieRows, cinemaRows, LocalDateTime.now(clock));
    }

    /** Thứ Hai đầu tuần (ISO) hoặc ngày đầu tháng chứa {@code date}. */
    static LocalDate bucketStart(LocalDate date, GroupBy groupBy) {
        return switch (groupBy) {
            case DAY -> date;
            case WEEK -> date.with(DayOfWeek.MONDAY);
            case MONTH -> date.withDayOfMonth(1);
        };
    }
    static LocalDate bucketEnd(LocalDate start, GroupBy groupBy) {
        return switch (groupBy) {
            case DAY -> start;
            case WEEK -> start.plusDays(6);
            case MONTH -> start.plusMonths(1).minusDays(1);
        };
    }
    /** Mọi mốc trong kỳ, kể cả mốc không có doanh thu, để biểu đồ không bỏ trống ngày. */
    static List<LocalDate> buckets(LocalDate from, LocalDate to, GroupBy groupBy) {
        List<LocalDate> result = new ArrayList<>();
        for (LocalDate cursor = bucketStart(from, groupBy); !cursor.isAfter(to); cursor = bucketEnd(cursor, groupBy).plusDays(1)) result.add(cursor);
        return result;
    }
    static Double ratio(long part, long whole) {
        return whole == 0 ? null : BigDecimal.valueOf(part).divide(BigDecimal.valueOf(whole), 4, RoundingMode.HALF_UP).doubleValue();
    }

    private TypedQuery<Object[]> paidQuery(String select, Long cinemaId, LocalDateTime from, LocalDateTime to) {
        TypedQuery<Object[]> query = em.createQuery(select + """
                where o.paymentStatus = :paid and p.status = 'SUCCESS' and p.paidAt >= :from and p.paidAt < :to
                  and not exists (select 1 from Payment q where q.order.id = o.id and q.status = 'SUCCESS' and q.id < p.id)
                """ + (cinemaId == null ? "" : " and o.cinema.id = :cinema"), Object[].class)
                .setParameter("paid", PaymentStatus.PAID).setParameter("from", from).setParameter("to", to);
        if (cinemaId != null) query.setParameter("cinema", cinemaId);
        return query;
    }
    private static BigDecimal money(Object value) { return value == null ? BigDecimal.ZERO : (BigDecimal) value; }
    private static ResponseStatusException bad(String message) { return new ResponseStatusException(HttpStatus.BAD_REQUEST, message); }

    private static class Acc {
        BigDecimal revenue = BigDecimal.ZERO, ticketRevenue = BigDecimal.ZERO, productRevenue = BigDecimal.ZERO, discount = BigDecimal.ZERO;
        long orders, tickets;
        void addOrder(BigDecimal paid, BigDecimal ticketsAmount, BigDecimal products, BigDecimal discountAmount) {
            revenue = revenue.add(paid); ticketRevenue = ticketRevenue.add(ticketsAmount);
            productRevenue = productRevenue.add(products); discount = discount.add(discountAmount); orders++;
        }
    }
    private static class MovieAcc {
        final String title; BigDecimal ticketRevenue = BigDecimal.ZERO; long tickets, showtimes, sold, capacity;
        MovieAcc(String title) { this.title = title; }
        void addTicket(BigDecimal price) { ticketRevenue = ticketRevenue.add(price); tickets++; }
        void addScreening(long seats, long soldSeats) { showtimes++; capacity += seats; sold += soldSeats; }
    }
    private static class CinemaAcc {
        final String name; BigDecimal revenue = BigDecimal.ZERO; long orders, tickets, showtimes, sold, capacity;
        CinemaAcc(String name) { this.name = name; }
        void addOrder(BigDecimal paid) { revenue = revenue.add(paid); orders++; }
        void addScreening(long seats, long soldSeats) { showtimes++; capacity += seats; sold += soldSeats; }
    }
}
