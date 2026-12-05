package com.example.bbcinema;

import com.example.bbcinema.service.AdminReportService;
import com.example.bbcinema.service.AdminReportService.GroupBy;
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
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.*;

import static org.junit.jupiter.api.Assertions.*;

/** Chỉ đọc dữ liệu thật (opt-in): báo cáo phải khớp với một phép tính SQL độc lập và tự nhất quán. */
@EnabledIfEnvironmentVariable(named = "BBCINEMA_DATABASE_TEST", matches = "true")
@SpringBootTest(classes = AdminReportDatabaseTest.DatabaseConfig.class, properties = {
        "spring.jpa.hibernate.ddl-auto=validate", "spring.jpa.show-sql=false", "bbcinema.open-browser=false"
})
@Transactional
class AdminReportDatabaseTest {
    @Configuration(proxyBeanMethods = false)
    @EnableAutoConfiguration
    @EntityScan("com.example.bbcinema.model")
    @EnableJpaRepositories("com.example.bbcinema.repository")
    @Import(AdminReportService.class)
    static class DatabaseConfig {
        @Bean Clock cinemaClock() { return Clock.system(ZoneId.of("Asia/Ho_Chi_Minh")); }
    }

    @Autowired AdminReportService reports;
    @Autowired EntityManager em;

    @Test
    void reportMatchesPaidOrdersAndItsPartsAddUp() {
        LocalDate to = LocalDate.now(ZoneId.of("Asia/Ho_Chi_Minh")).plusDays(1), from = to.minusDays(365);
        for (GroupBy groupBy : GroupBy.values()) {
            var report = reports.revenue(from, to, groupBy, null);
            Object[] expected = (Object[]) em.createNativeQuery("""
                    select count(*), coalesce(sum(p.amount), 0) from orders o join payments p on p.order_id = o.id
                    where o.payment_status = 'PAID' and p.status = 'SUCCESS' and p.paid_at >= :from and p.paid_at < :to
                      and p.id = (select min(q.id) from payments q where q.order_id = o.id and q.status = 'SUCCESS')
                    """).setParameter("from", from.atStartOfDay()).setParameter("to", to.plusDays(1).atStartOfDay()).getSingleResult();
            assertEquals(((Number) expected[0]).longValue(), report.totals().orders(), "refunded/unpaid orders are excluded");
            assertEquals(0, ((BigDecimal) expected[1]).compareTo(report.totals().revenue()));
            assertEquals(0, report.series().stream().map(AdminReportService.Bucket::revenue).reduce(BigDecimal.ZERO, BigDecimal::add)
                    .compareTo(report.totals().revenue()), groupBy + " buckets add up to the total");
            assertEquals(report.totals().tickets(), report.series().stream().mapToLong(AdminReportService.Bucket::tickets).sum());
            assertEquals(report.totals().tickets(), report.movies().stream().mapToLong(AdminReportService.MovieRow::tickets).sum());
            assertEquals(report.totals().tickets(), report.cinemas().stream().mapToLong(AdminReportService.CinemaRow::tickets).sum());
            assertEquals(from, report.series().get(0).start());
            assertEquals(to, report.series().get(report.series().size() - 1).end());
            if (report.totals().occupancy() != null) assertTrue(report.totals().occupancy() >= 0 && report.totals().occupancy() <= 1);
        }
        var firstCinema = reports.revenue(from, to, GroupBy.MONTH, null).cinemas().stream().findFirst();
        firstCinema.ifPresent(cinema -> {
            var scoped = reports.revenue(from, to, GroupBy.MONTH, cinema.cinemaId());
            assertEquals(0, cinema.revenue().compareTo(scoped.totals().revenue()));
            assertTrue(scoped.cinemas().stream().allMatch(row -> row.cinemaId().equals(cinema.cinemaId())));
        });
    }
}
