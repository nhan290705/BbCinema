package com.example.bbcinema;

import com.example.bbcinema.config.PasswordConfig;
import com.example.bbcinema.repository.MembershipTierRepository;
import com.example.bbcinema.service.CatalogDataService;
import com.example.bbcinema.service.DemoDataService;
import com.example.bbcinema.service.SampleActivityService;
import com.example.bbcinema.service.ShowtimeManagementService;
import com.example.bbcinema.service.TicketPricing;
import jakarta.persistence.EntityManager;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.autoconfigure.EnableAutoConfiguration;
import org.springframework.boot.autoconfigure.domain.EntityScan;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Import;
import org.springframework.data.jpa.repository.config.EnableJpaRepositories;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.transaction.annotation.Transactional;

import java.time.*;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/** Explicit opt-in: runs against the configured database inside a transaction that is rolled back. */
@EnabledIfEnvironmentVariable(named = "BBCINEMA_DATABASE_TEST", matches = "true")
@SpringBootTest(classes = SampleActivityDatabaseTest.DatabaseConfig.class, properties = {
        "spring.jpa.hibernate.ddl-auto=validate", "spring.jpa.show-sql=false", "bbcinema.open-browser=false"
})
@Transactional
class SampleActivityDatabaseTest {
    @Configuration(proxyBeanMethods = false)
    @EnableAutoConfiguration
    @EntityScan("com.example.bbcinema.model")
    @EnableJpaRepositories("com.example.bbcinema.repository")
    @Import({CatalogDataService.class, DemoDataService.class, ShowtimeManagementService.class, PasswordConfig.class,
            TicketPricing.class, SampleActivityService.class})
    static class DatabaseConfig {
        // 20:00 thứ Bảy 05/12/2026 giờ Việt Nam: ca sáng đã bàn giao, ca chiều đang làm.
        @Bean Clock cinemaClock() { return Clock.fixed(NOW.atZone(VN).toInstant(), VN); }
    }

    private static final ZoneId VN = ZoneId.of("Asia/Ho_Chi_Minh");
    private static final LocalDateTime NOW = LocalDateTime.of(2026, 12, 5, 20, 0);
    private static final String SAMPLE_ORDER = """
            (o.customer_id in (select id from users where email like 'khachmau%@bbcinema.vn')
             or o.staff_id in (select id from users where email like 'nhanvien.%@bbcinema.vn'))""";

    @Autowired CatalogDataService catalog;
    @Autowired DemoDataService demo;
    @Autowired SampleActivityService activity;
    @Autowired JdbcTemplate jdbc;
    @Autowired EntityManager em;
    @Autowired PasswordEncoder encoder;
    @Autowired TicketPricing pricing;
    @Autowired MembershipTierRepository tiers;

    @Test
    void addsConsistentStaffShiftsAndSalesWithoutTouchingExistingDataAndIsIdempotent() {
        catalog.seed();
        demo.ensureDemoAccounts();
        em.flush();
        boolean fresh = scalar("select count(*) from users where email like 'khachmau%@bbcinema.vn'") == 0;
        long otherOrders = scalar("select count(*) from orders o where not " + SAMPLE_ORDER);
        long otherPoints = scalar("select coalesce(sum(current_points), 0) from users where email not like 'khachmau%@bbcinema.vn'");
        long vouchersUsed = scalar("select coalesce(sum(used_count), 0) from promotions");
        long stock = scalar("select coalesce(sum(stock_quantity), 0) from cinema_inventories");

        SampleActivityService.Report first = activity.seed();
        if (fresh) {
            assertEquals(SampleActivityService.CUSTOMERS, first.customers());
            assertTrue(first.orders() > 1000 && first.tickets() > first.orders() && first.refunds() > 0, first.toString());
            assertTrue(first.showtimes() > 0 && first.shifts() > 0, first.toString());
        }
        assertConsistent(NOW);
        // Mỗi rạp của danh mục có quản lý, ít nhất 2 nhân viên và doanh thu 30 ngày qua.
        assertEquals(0L, scalar("""
                select count(*) from cinemas c where c.status = 'ACTIVE' and c.cinema_name like 'BB Cinema %' and (
                    (select count(*) from users u where u.assigned_cinema_id = c.id and u.status = 'ACTIVE'
                        and u.role_id = (select id from roles where lower(role_name) = 'manager')) < 1
                 or (select count(*) from users u where u.assigned_cinema_id = c.id and u.status = 'ACTIVE'
                        and u.role_id = (select id from roles where lower(role_name) = 'staff')) < 2
                 or (select coalesce(sum(p.amount), 0) from payments p join orders o on o.id = p.order_id
                        where o.cinema_id = c.id and p.status = 'SUCCESS' and p.paid_at >= ?) = 0)""",
                NOW.minusDays(30)));
        // Chỉ thêm dòng mới: đơn, điểm của tài khoản khác, lượt dùng voucher và tồn kho giữ nguyên.
        assertEquals(otherOrders, scalar("select count(*) from orders o where not " + SAMPLE_ORDER));
        assertEquals(otherPoints, scalar("select coalesce(sum(current_points), 0) from users where email not like 'khachmau%@bbcinema.vn'"));
        assertEquals(vouchersUsed, scalar("select coalesce(sum(used_count), 0) from promotions"));
        assertEquals(stock, scalar("select coalesce(sum(stock_quantity), 0) from cinema_inventories"));

        assertEquals(0, activity.seed().total(), "chạy lại cùng lúc không thêm gì");
    }

    @Test
    void aLaterStartClosesFinishedShiftsAdmitsPresoldTicketsAndOnlyAddsNewerSales() {
        catalog.seed();
        demo.ensureDemoAccounts();
        em.flush();
        activity.seed();
        LocalDateTime before = jdbc.queryForObject("""
                select max(p.paid_at) from payments p join orders o on o.id = p.order_id where""" + SAMPLE_ORDER, LocalDateTime.class);
        long lastOrder = scalar("select coalesce(max(id), 0) from orders");

        // Khởi động lại máy chủ 26 giờ rưỡi sau.
        LocalDateTime later = NOW.plusHours(26).plusMinutes(30);
        SampleActivityService.Report next = new SampleActivityService(jdbc, em, encoder, pricing, tiers,
                Clock.fixed(later.atZone(VN).toInstant(), VN)).seed();
        assertEquals(0, next.customers() + next.staff() + next.managers(), next.toString());
        assertTrue(next.orders() > 0, next.toString());
        assertConsistent(later);
        // Đơn mới đều sau lần chạy trước; ca mẫu đã hết giờ được kết thúc; vé bán trước của suất đã chiếu được soát.
        assertEquals(0L, scalar("""
                select count(*) from payments p join orders o on o.id = p.order_id
                where o.id > ? and p.paid_at <= ? and""" + SAMPLE_ORDER, lastOrder, before));
        assertEquals(0L, scalar("""
                select count(*) from staff_shifts s join users u on u.id = s.staff_id
                where u.email like 'nhanvien.%@bbcinema.vn' and s.shift_end <= ? and s.status <> 'COMPLETED'""", later));
        long started = scalar("""
                select count(*) from tickets t join showtimes s on s.id = t.showtime_id join orders o on o.id = t.order_id
                where s.start_time between ? and ? and""" + SAMPLE_ORDER, NOW, later.minusMinutes(30));
        long admitted = scalar("""
                select count(*) from tickets t join showtimes s on s.id = t.showtime_id join orders o on o.id = t.order_id
                where s.start_time between ? and ? and t.checkin_status = 'CHECKED_IN' and""" + SAMPLE_ORDER, NOW, later.minusMinutes(30));
        assertTrue(started > 0 && admitted >= started * 8 / 10, admitted + "/" + started);
    }

    /** Dữ liệu mẫu khớp mọi quy tắc mà ứng dụng tự giữ khi bán vé, hoàn tiền, cộng điểm và chốt ca. */
    private void assertConsistent(LocalDateTime now) {
        List<String> checks = List.of(
                // Tiền đơn và thanh toán
                "select count(*) from orders o where " + SAMPLE_ORDER + " and o.final_amount <> o.ticket_subtotal + o.product_subtotal",
                // (gộp trước rồi nối: order_id không có chỉ mục, câu con theo từng đơn sẽ rất chậm)
                "select count(*) from orders o left join (select order_id, sum(total_price) s from order_products group by order_id) p on p.order_id = o.id where " + SAMPLE_ORDER + " and o.product_subtotal <> coalesce(p.s, 0)",
                "select count(*) from orders o left join (select order_id, sum(price) s from tickets group by order_id) t on t.order_id = o.id where " + SAMPLE_ORDER + " and o.payment_status = 'PAID' and o.ticket_subtotal <> coalesce(t.s, 0)",
                "select count(*) from orders o left join (select p.order_id, count(*) n from payments p join orders x on x.id = p.order_id where p.status = 'SUCCESS' and p.amount = x.final_amount group by p.order_id) p on p.order_id = o.id where " + SAMPLE_ORDER + " and coalesce(p.n, 0) <> 1",
                "select count(*) from orders o join payments p on p.order_id = o.id where " + SAMPLE_ORDER + " and (p.paid_at > '" + now + "' or p.paid_at < o.created_at or (o.expires_at is not null and p.status = 'SUCCESS' and p.paid_at > o.expires_at))",
                // Vé: ghế còn dùng được của đúng phòng, đúng giá, mua trước giờ chiếu, có phiên đặt vé
                "select count(*) from tickets t join orders o on o.id = t.order_id join payments p on p.order_id = o.id and p.status = 'SUCCESS' join showtimes s on s.id = t.showtime_id where " + SAMPLE_ORDER + " and p.paid_at >= s.start_time",
                "select count(*) from tickets t join orders o on o.id = t.order_id join seats se on se.id = t.seat_id join showtimes s on s.id = t.showtime_id where " + SAMPLE_ORDER + " and (se.status <> 'AVAILABLE' or se.auditorium_id <> s.auditorium_id)",
                "select count(*) from tickets t join orders o on o.id = t.order_id join seats se on se.id = t.seat_id join showtime_prices sp on sp.showtime_id = t.showtime_id and sp.seat_type_id = se.seat_type_id where " + SAMPLE_ORDER + " and sp.price <> t.price",
                "select count(*) from orders o where " + SAMPLE_ORDER + " and o.ticket_subtotal > 0 and not exists (select 1 from booking_sessions b where b.order_id = o.id)",
                "select count(*) from tickets t join orders o on o.id = t.order_id join payments p on p.order_id = o.id and p.status = 'SUCCESS' where " + SAMPLE_ORDER + " and (t.checked_in_at < p.paid_at or t.checked_in_at > '" + now + "')",
                "select count(*) from showtimes s join movies m on m.id = s.movie_id where m.release_date is not null and s.start_time < m.release_date",
                // Hoàn tiền: vé đã xóa, ghi hoàn và giao dịch âm đúng số tiền
                "select count(*) from orders o where " + SAMPLE_ORDER + " and o.payment_status = 'REFUNDED' and (exists (select 1 from tickets t where t.order_id = o.id) or not exists (select 1 from refunds r where r.order_id = o.id and r.amount = o.final_amount) or not exists (select 1 from payments p where p.order_id = o.id and p.status = 'REFUNDED' and p.amount = -o.final_amount))",
                // Điểm: số dư = tổng biến động = số dư sau dòng cuối; hạng theo điểm tích lũy
                "select count(*) from users u left join (select user_id, sum(points_change) s from point_histories group by user_id) h on h.user_id = u.id where u.email like 'khachmau%@bbcinema.vn' and u.current_points <> coalesce(h.s, 0)",
                "select count(*) from users u join (select distinct on (user_id) user_id, balance_after from point_histories order by user_id, created_at desc, id desc) h on h.user_id = u.id where u.email like 'khachmau%@bbcinema.vn' and u.current_points <> h.balance_after",
                """
                select count(*) from users u join (select h.user_id, sum(h.points_change) filter (where h.reason = 'EARN_FROM_ORDER'
                        and not exists (select 1 from point_histories x where x.order_id = h.order_id and x.reason = 'REVOKE_EARN')) lifetime
                    from point_histories h group by h.user_id) l on l.user_id = u.id
                where u.email like 'khachmau%@bbcinema.vn' and u.tier_id is distinct from (select t.id from membership_tiers t
                    where t.is_active and t.min_points_required <= coalesce(l.lifetime, 0) order by t.min_points_required desc limit 1)""",
                // Ca: không chồng giờ, doanh thu quầy và tiền mặt khớp, bàn giao chuyển đúng tiền, đơn quầy nằm trong ca
                "select count(*) from staff_shifts a join staff_shifts b on a.staff_id = b.staff_id and a.id < b.id and a.shift_start < b.shift_end and b.shift_start < a.shift_end",
                "select count(*) from staff_shifts s join users u on u.id = s.staff_id where u.email like 'nhanvien.%@bbcinema.vn' and s.total_pos_revenue <> coalesce((select sum(final_amount) from orders o where o.shift_id = s.id and o.order_channel = 'POS_COUNTER' and o.payment_status = 'PAID'), 0)",
                "select count(*) from staff_shifts s join users u on u.id = s.staff_id where u.email like 'nhanvien.%@bbcinema.vn' and s.closing_cash is not null and s.closing_cash <> s.opening_cash + coalesce((select sum(p.amount) from payments p join orders o on o.id = p.order_id where o.shift_id = s.id and p.status = 'SUCCESS' and p.payment_method = 'CASH_AT_COUNTER'), 0)",
                "select count(*) from staff_shifts e join staff_shifts m on m.handed_over_to_shift_id = e.id where e.actual_start is not null and e.opening_cash <> m.closing_cash",
                "select count(*) from orders o join staff_shifts s on s.id = o.shift_id join payments p on p.order_id = o.id where " + SAMPLE_ORDER + " and (p.paid_at < s.actual_start or (s.closed_at is not null and p.paid_at > s.closed_at))",
                "select count(*) from orders o where " + SAMPLE_ORDER + " and o.served_by_staff_id is not null and not exists (select 1 from staff_shifts s where s.staff_id = o.served_by_staff_id and o.served_at between s.actual_start and coalesce(s.closed_at, '" + now + "'))",
                // Suất sắp chiếu ở rạp có nhân viên mẫu không bị Quản lý cảnh báo thiếu người phủ 15 phút trước và sau giờ chiếu
                "select count(*) from showtimes s join auditoriums a on a.id = s.auditorium_id where s.status <> 'CANCELLED' and s.end_time > '" + now + "' and s.start_time < '" + now.toLocalDate().plusDays(SampleActivityService.SHIFT_DAYS_AHEAD) + "' and exists (select 1 from users u where u.assigned_cinema_id = a.cinema_id and u.email like 'nhanvien.%@bbcinema.vn') and not exists (select 1 from staff_shifts sh where sh.cinema_id = a.cinema_id and sh.status <> 'ABSENT' and sh.shift_start <= s.start_time - interval '15 minutes' and sh.shift_end >= s.start_time + interval '15 minutes')");
        for (String check : checks) assertEquals(0L, scalar(check), check);
    }

    private long scalar(String sql, Object... args) {
        Long value = jdbc.queryForObject(sql, Long.class, args);
        return value == null ? 0 : value;
    }
}
