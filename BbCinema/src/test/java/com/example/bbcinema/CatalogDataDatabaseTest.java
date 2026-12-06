package com.example.bbcinema;

import com.example.bbcinema.config.PasswordConfig;
import com.example.bbcinema.enums.MovieStatus;
import com.example.bbcinema.enums.ShowtimeStatus;
import com.example.bbcinema.model.movie.Movie;
import com.example.bbcinema.model.movie.Showtime;
import com.example.bbcinema.service.CatalogDataService;
import com.example.bbcinema.service.DemoDataService;
import com.example.bbcinema.service.ShowtimeManagementService;
import jakarta.persistence.EntityManager;
import org.junit.jupiter.api.BeforeEach;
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
import org.springframework.test.context.transaction.AfterTransaction;
import org.springframework.transaction.annotation.Transactional;

import java.time.*;
import java.util.*;

import static org.junit.jupiter.api.Assertions.*;

/** Explicit opt-in: runs against the configured database inside a transaction that is rolled back. */
@EnabledIfEnvironmentVariable(named = "BBCINEMA_DATABASE_TEST", matches = "true")
@SpringBootTest(classes = CatalogDataDatabaseTest.DatabaseConfig.class, properties = {
        "spring.jpa.hibernate.ddl-auto=validate", "spring.jpa.show-sql=false", "bbcinema.open-browser=false"
})
@Transactional
class CatalogDataDatabaseTest {
    @Configuration(proxyBeanMethods = false)
    @EnableAutoConfiguration
    @EntityScan("com.example.bbcinema.model")
    @EnableJpaRepositories("com.example.bbcinema.repository")
    @Import({CatalogDataService.class, DemoDataService.class, ShowtimeManagementService.class, PasswordConfig.class,
            com.example.bbcinema.service.TicketPricing.class})
    static class DatabaseConfig {
        // 08:00 in Vietnam on Friday 2026-12-04.
        @Bean Clock cinemaClock() { return Clock.fixed(Instant.parse("2026-12-04T01:00:00Z"), ZoneId.of("Asia/Ho_Chi_Minh")); }
    }

    private static final LocalDate TODAY = LocalDate.of(2026, 12, 4);
    private static final List<String> TABLES = List.of("provinces", "cinemas", "auditoriums", "seats", "genres", "movies",
            "showtimes", "showtime_prices", "products", "cinema_inventories", "promotions");

    @Autowired CatalogDataService catalog;
    @Autowired DemoDataService demo;
    @Autowired EntityManager em;
    private final Map<String, Set<Long>> before = new LinkedHashMap<>(), added = new LinkedHashMap<>();

    @BeforeEach
    void baseline() { TABLES.forEach(table -> before.put(table, ids(table))); }

    @Test
    void seedsRealCatalogWithAWeekOfSalesAndIsIdempotent() {
        boolean fresh = scalar("select count(*) from cinemas where cinema_name = 'BB Cinema Hoàn Kiếm'") == 0;
        demo.seed();
        em.flush();
        catalog.seed();
        em.flush();

        assertEquals(6L, scalar("select count(*) from cinemas where cinema_name like 'BB Cinema %' and status = 'ACTIVE'"));
        assertEquals(18L, scalar("""
                select count(*) from auditoriums a join cinemas c on c.id = a.cinema_id
                where c.cinema_name like 'BB Cinema %' and a.name in ('Phòng 01','Phòng 02','Phòng 03')"""));
        assertEquals(10L, scalar("select count(*) from movies where poster_url like '/catalog/posters/%.webp'"));
        assertEquals(10L, scalar("select count(*) from movies where poster_url like '/catalog/posters/%.webp' and trailer_url like 'https://www.youtube.com/watch?v=%'"));
        // Films of an earlier catalog list are no longer offered.
        assertEquals(0L, scalar("select count(*) from movies where poster_url like '/catalog/posters/%.svg' and status in ('NOW_SHOWING','COMING_SOON')"));
        assertTrue(scalar("select count(*) from promotions where promo_code in ('BBCINEMA10','CHAOBAN30K','BBCOMBO15','GIANGSINH2026') and approval_status = 'APPROVED'") == 4);
        assertEquals(4L, scalar("select count(*) from products where sku like 'BB-COMBO-%' and is_combo"));
        // Combo Gia Đình = 2 bắp lớn + 4 nước. Bản cài mới không còn khoai tây trong combo (CSDL cũ giữ nguyên dòng đã có).
        assertEquals(6L, scalar("""
                select coalesce(sum(ci.quantity), 0) from combo_items ci join products p on p.id = ci.combo_product_id
                join products c on c.id = ci.child_product_id
                where p.sku = 'BB-COMBO-FAMILY' and c.sku in ('BB-POP-BUTTER-L', 'BB-DRINK-COKE-L')"""));
        if (fresh) assertEquals(2L, scalar("select count(*) from combo_items ci join products p on p.id = ci.combo_product_id where p.sku = 'BB-COMBO-FAMILY'"));
        assertEquals(15L * 6, scalar("""
                select count(*) from cinema_inventories i join cinemas c on c.id = i.cinema_id join products p on p.id = i.product_id
                where c.cinema_name like 'BB Cinema %' and p.sku like 'BB-%' and p.sku not like 'BB-DEMO-%'"""));

        Movie dune = movie("dune-phan-3"), heist = movie("phi-vu-bong-tuyet-vang"), horror = movie("con-mat-thu-ba");
        if (fresh) {
            assertEquals(MovieStatus.COMING_SOON, dune.getStatus());
            assertEquals(MovieStatus.COMING_SOON, heist.getStatus());
            assertEquals(MovieStatus.NOW_SHOWING, horror.getStatus());
            // The fictional sample catalog is retired the first time the real branches appear.
            assertEquals(0L, scalar("select count(*) from cinemas where cinema_name like '%(Mẫu)' and status = 'ACTIVE'"));
            assertEquals(0L, scalar("select count(*) from movies where poster_url like '/demo/posters/%' and status in ('NOW_SHOWING','COMING_SOON')"));
        }

        List<Showtime> shows = em.createQuery("""
                select s from Showtime s join fetch s.movie join fetch s.auditorium a join fetch a.cinema c
                where c.cinemaName like 'BB Cinema %' and s.startTime >= :from and s.startTime < :to and s.status <> :cancelled
                order by a.id, s.startTime""", Showtime.class)
                .setParameter("from", TODAY.atStartOfDay()).setParameter("to", TODAY.plusDays(7).atStartOfDay())
                .setParameter("cancelled", ShowtimeStatus.CANCELLED).getResultList();
        assertTrue(shows.size() > 18 * 6 * 4, "every room plays several shows a day: " + shows.size());
        Set<LocalDate> days = new TreeSet<>();
        for (int i = 0; i < shows.size(); i++) {
            Showtime show = shows.get(i);
            days.add(show.getStartTime().toLocalDate());
            assertEquals(ShowtimeStatus.OPEN_FOR_SALE, show.getStatus());
            assertTrue(show.getStartTime().isAfter(TODAY.atTime(8, 0)));
            assertTrue(!show.getEndTime().isAfter(show.getStartTime().toLocalDate().atTime(23, 59)), "ends before midnight");
            assertEquals(0, show.getStartTime().getMinute() % 5);
            if (show.getMovie().getReleaseDate() != null)
                assertFalse(show.getStartTime().toLocalDate().isBefore(show.getMovie().getReleaseDate()), show.getMovie().getTitle());
            if (i > 0 && shows.get(i - 1).getAuditorium().getId().equals(show.getAuditorium().getId()))
                assertTrue(!show.getStartTime().isBefore(shows.get(i - 1).getEndTime().plusMinutes(15)), "turnaround time");
        }
        assertEquals(7, days.size());
        // Both open after the 7-day window (04/12–10/12); a later start schedules them from their release day.
        assertTrue(shows.stream().noneMatch(s -> s.getMovie().getId().equals(heist.getId())), "opens on the 11th");
        assertTrue(shows.stream().noneMatch(s -> s.getMovie().getId().equals(dune.getId())), "opens on the 18th");
        assertEquals(8L, shows.stream().map(s -> s.getMovie().getId()).distinct().count(), "every released film is on sale");
        // Couple seat = 2 standard + 20.000đ, VIP = standard + 20.000đ: 95.000đ standard on a Friday evening.
        assertEquals(3L, scalar("""
                select count(distinct sp.price) from showtime_prices sp join showtimes s on s.id = sp.showtime_id
                join auditoriums a on a.id = s.auditorium_id join cinemas c on c.id = a.cinema_id
                where c.cinema_name = 'BB Cinema Hoàn Kiếm' and s.start_time = (select min(s2.start_time) from showtimes s2
                  join auditoriums a2 on a2.id = s2.auditorium_id where a2.cinema_id = c.id and s2.start_time >= '2026-12-04 18:00')
                  and sp.price in (95000, 115000, 210000)"""));

        Map<String, Long> counts = new LinkedHashMap<>();
        TABLES.forEach(table -> counts.put(table, count(table)));
        var repeat = catalog.seed();
        em.flush();
        assertEquals(0, repeat.totalCreated());
        TABLES.forEach(table -> assertEquals(counts.get(table), count(table), table));
        rememberAdded();
    }

    @Test
    void aFilmDroppedFromTheCatalogEndsAndItsUnbookedShowtimesAreReplanned() {
        demo.seed();
        em.flush();
        catalog.seed();
        em.flush();
        Movie dropped = film("Phim Rời Rạp (kiểm thử)", CatalogDataService.POSTER_PREFIX + "phim-roi-rap.svg");
        Movie manual = film("Phim Quản Lý Xếp (kiểm thử)", null);
        // Room A keeps a manager's showtime between two of the dropped film's: those two are handled one by one.
        List<Showtime> roomA = unbooked("BB Cinema Cầu Giấy", TODAY.plusDays(2), 3);
        roomA.get(0).setMovie(dropped); roomA.get(1).setMovie(manual); roomA.get(2).setMovie(dropped);
        // Room B only has catalog films left: its whole day is planned again.
        Showtime roomB = unbooked("BB Cinema Bến Thành", TODAY.plusDays(3), 1).get(0);
        roomB.setMovie(dropped);
        Long roomBId = roomB.getAuditorium().getId();
        em.flush();

        var report = catalog.seed();
        em.flush();
        em.clear();

        assertEquals(1, report.retiredFilms());
        assertEquals(1, report.replannedDays());
        assertTrue(report.showtimes() > 0, "the cleared day is planned again");
        assertEquals(MovieStatus.ENDED, em.find(Movie.class, dropped.getId()).getStatus());
        Set<Long> listed = ids("movies where poster_url like '/catalog/posters/%.webp'");
        assertEquals(10, listed.size());

        assertEquals(manual.getId(), em.find(Showtime.class, roomA.get(1).getId()).getMovie().getId());
        int handled = 0;
        for (Showtime before : List.of(roomA.get(0), roomA.get(2))) {
            Showtime show = em.find(Showtime.class, before.getId());
            handled++;
            if (show == null) continue;
            assertTrue(listed.contains(show.getMovie().getId()), "handed to a listed film");
            assertEquals(show.getStartTime().plusMinutes(show.getMovie().getDurationMinutes()), show.getEndTime());
            LocalDateTime next = em.createQuery("""
                    select min(s.startTime) from Showtime s where s.auditorium.id = :room and s.startTime > :start""", LocalDateTime.class)
                    .setParameter("room", show.getAuditorium().getId()).setParameter("start", show.getStartTime()).getSingleResult();
            if (next != null) assertFalse(show.getEndTime().plusMinutes(20).isAfter(next), "turnaround before the next show");
        }
        assertEquals(2, handled);

        assertNull(em.find(Showtime.class, roomB.getId()));
        List<Showtime> replanned = em.createQuery("""
                select s from Showtime s where s.auditorium.id = :room and s.startTime >= :from and s.startTime < :to""", Showtime.class)
                .setParameter("room", roomBId).setParameter("from", TODAY.plusDays(3).atStartOfDay())
                .setParameter("to", TODAY.plusDays(4).atStartOfDay()).getResultList();
        assertFalse(replanned.isEmpty());
        replanned.forEach(show -> assertTrue(listed.contains(show.getMovie().getId()), "planned with listed films"));
        assertEquals(0, catalog.seed().retiredFilms(), "idempotent");
    }

    private Movie film(String title, String poster) {
        Movie movie = new Movie();
        movie.setTitle(title); movie.setDurationMinutes(100); movie.setAgeRating("P"); movie.setPosterUrl(poster);
        movie.setReleaseDate(TODAY.minusDays(30)); movie.setStatus(MovieStatus.NOW_SHOWING);
        em.persist(movie);
        return movie;
    }

    /** The first unbooked showtimes of a day in the first room of a branch that has some. */
    private List<Showtime> unbooked(String cinema, LocalDate date, int count) {
        List<Showtime> found = em.createQuery("""
                select s from Showtime s join fetch s.auditorium a join a.cinema c
                where c.cinemaName = :cinema and s.startTime >= :from and s.startTime < :to and s.status = :open
                  and not exists (select t.id from Ticket t where t.showtime = s)
                  and not exists (select b.id from BookingSession b where b.showtime = s)
                order by a.id, s.startTime""", Showtime.class)
                .setParameter("cinema", cinema).setParameter("from", date.atStartOfDay()).setParameter("to", date.plusDays(1).atStartOfDay())
                .setParameter("open", ShowtimeStatus.OPEN_FOR_SALE).setMaxResults(count).getResultList();
        assertEquals(count, found.size());
        Long room = found.get(0).getAuditorium().getId();
        found.forEach(show -> assertEquals(room, show.getAuditorium().getId()));
        return found;
    }

    private Movie movie(String slug) {
        return em.createQuery("select m from Movie m where m.posterUrl = :poster", Movie.class)
                .setParameter("poster", CatalogDataService.POSTER_PREFIX + slug + ".webp").getSingleResult();
    }

    private Set<Long> ids(String table) {
        Set<Long> result = new HashSet<>();
        for (Object value : em.createNativeQuery("select id from " + table).getResultList()) result.add(((Number) value).longValue());
        return result;
    }
    private long count(String table) { return scalar("select count(*) from " + table); }
    private long scalar(String sql) { return ((Number) em.createNativeQuery(sql).getSingleResult()).longValue(); }
    private void rememberAdded() {
        em.flush();
        TABLES.forEach(table -> { Set<Long> fresh = ids(table); fresh.removeAll(before.get(table)); added.put(table, fresh); });
    }

    @AfterTransaction
    void rollbackLeavesNoCreatedRecords() {
        added.forEach((table, fresh) -> {
            if (!fresh.isEmpty()) {
                Number remaining = (Number) em.createNativeQuery("select count(*) from " + table + " where id in (:ids)")
                        .setParameter("ids", fresh).getSingleResult();
                assertEquals(0L, remaining.longValue(), "All catalog test inserts must roll back: " + table);
            }
        });
    }
}
