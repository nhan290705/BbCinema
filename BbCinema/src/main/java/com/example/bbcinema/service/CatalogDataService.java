package com.example.bbcinema.service;

import com.example.bbcinema.dto.ShowtimeDtos.*;
import com.example.bbcinema.enums.*;
import com.example.bbcinema.model.cinema.*;
import com.example.bbcinema.model.fnb.*;
import com.example.bbcinema.model.movie.Genre;
import com.example.bbcinema.model.movie.Movie;
import com.example.bbcinema.model.movie.Showtime;
import jakarta.persistence.EntityManager;
import jakarta.persistence.LockModeType;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.*;
import java.util.*;

/**
 * Production-like catalog: films showing in Vietnamese cinemas in December 2026 (metadata and posters from public
 * listings, trailers from the studio's or film team's YouTube channel, or a film magazine's, instead of a cinema
 * chain's wherever one exists, synopses written for BB Cinema), BB Cinema
 * branches with street addresses, a snack bar menu, vouchers and a rolling week of showtimes. Idempotent: rows are
 * matched by natural keys and not overwritten, except that a film still carrying the drawn poster card of an earlier
 * catalog gets its official poster, trailer and synopsis. A room/day that already has any showtime (including
 * cancelled ones) is left alone. A catalog film dropped from the list leaves the cinemas (see {@link #retireDroppedFilms}).
 */
@Service
public class CatalogDataService {
    private static final Logger log = LoggerFactory.getLogger(CatalogDataService.class);
    public static final String POSTER_PREFIX = "/catalog/posters/";
    static final int SCHEDULE_DAYS = 7;
    private static final LocalTime FIRST_SHOW = LocalTime.of(9, 0);
    private static final LocalTime LAST_END = LocalTime.of(23, 59);
    private static final int CLEANING_MINUTES = 20;

    private final ShowtimeManagementService scheduling;
    private final Clock clock;
    private final EntityManager em;
    private final TicketPricing pricing;

    public CatalogDataService(ShowtimeManagementService scheduling, Clock clock, EntityManager em, TicketPricing pricing) {
        this.scheduling = scheduling; this.clock = clock; this.em = em; this.pricing = pricing;
    }

    public record SeedReport(int provinces, int cinemas, int auditoriums, int seats, int genres, int movies,
                             int products, int promotions, int showtimes, int retiredDemoCinemas, int retiredDemoMovies,
                             int upgradedMovies, int retiredFilms, int replannedDays, int reassignedShowtimes, int removedShowtimes) {
        public int totalCreated() { return provinces + cinemas + auditoriums + seats + genres + movies + products + promotions + showtimes; }
    }

    record Film(String slug, String title, int minutes, String age, LocalDate release, String director, String cast,
                List<String> genres, String synopsis, String trailer) {}
    record Branch(String provinceCode, String province, String name, String address) {}
    record Room(String name, int rows, int cols) {}
    record Item(String sku, String name, ProductCategory category, long price, Map<String, Integer> parts) {}

    private static String youtube(String id) { return "https://www.youtube.com/watch?v=" + id; }

    /** Now showing on 04/12/2026 at Vietnamese cinemas, then two December releases. Trailers: official uploads. */
    static final List<Film> FILMS = List.of(
            new Film("trai-giam-hanh-phuc", "Trại Giam Hạnh Phúc", 127, "T16", LocalDate.of(2026, 11, 20), "Nhật Trung (Trung Lùn)",
                    "Tuấn Trần, Ma Ran Đô, Lương Thế Thành, Khuyến Dương, Sally Hồng Anh", List.of("Hài", "Gia đình", "Tâm lý"),
                    "Thầy giáo hiền lành Phúc vào tù vì lỡ gây án mạng khi bảo vệ em gái. Sau song sắt, tấm lòng của anh dần cảm hóa bạn tù lẫn viên quản giáo nguyên tắc, trong khi một tay anh chị trong trại vẫn chờ dịp trả thù.",
                    youtube("gXfaBKCL9z4")),
            new Film("me-min-giao-keo-voi-quy", "Mẹ Mìn: Giao Kèo Với Quỷ", 113, "T18", LocalDate.of(2026, 12, 2), "Jack Carry On",
                    "Minh Hằng, Nhật Kim Anh, Rima Thanh Vy, Khương Lê, Phát La", List.of("Tâm lý", "Bí ẩn"),
                    "Người ta đồn Mẹ Mìn có thể biến mọi điều ước thành sự thật. Nhưng mỗi lời ước đều đi kèm một điều kiện, và những ai đã ký giao kèo với bà sớm nhận ra cái giá phải trả đắt hơn họ tưởng.",
                    youtube("eRMQCTw6fjY")),
            new Film("con-mat-thu-ba", "Con Mắt Thứ Ba", 124, "T18", LocalDate.of(2026, 12, 4), "Hàm Trần",
                    "Quang Tuấn, Minh Anh, Ngọc Phước, Trần Nghĩa, Ba Tây", List.of("Kinh dị"),
                    "Một nữ podcaster chuyên kể chuyện tâm linh bàng hoàng phát hiện những câu chuyện cô kể về người bạn nhìn thấy được hồn ma đang tiếp sức cho một gã đồ tể cuồng tín mang dấu ấn con mắt thứ ba.",
                    youtube("k8yhYJrpYkk")),
            new Film("bat-ca-ba-tay", "Bắt Cá Ba Tay", 119, "T16", LocalDate.of(2026, 12, 4), "Như Trang",
                    "Thúy Ngân, Steven Nguyễn, Ngô Kiến Huy, Otis", List.of("Lãng mạn", "Tâm lý"),
                    "Ba người yêu cũ cùng lúc muốn quay lại, và cô gái quyết định cho mỗi người một cơ hội, kéo theo chuỗi tình huống dở khóc dở cười.",
                    youtube("hqPiXeacSR0")),
            new Film("wildwood", "Wildwood: Lời Tiên Tri Của Khu Rừng", 132, "T13", LocalDate.of(2026, 12, 4), "Travis Knight",
                    "Peyton Elizabeth Lee, Jacob Tremblay, Carey Mulligan, Mahershala Ali, Richard E. Grant", List.of("Hoạt hình", "Phiêu lưu", "Thần thoại"),
                    "Khi em trai bị đàn quạ bắt đi, một cô bé cùng người bạn thân dấn thân vào khu rừng phép thuật cấm lối để đưa em trở về.",
                    youtube("dtr5JL1zkiM")),
            new Film("tuy-dao-doc-hanh", "Túy Đao Độc Hành", 92, "T18", LocalDate.of(2026, 12, 4), "Li Bingyuan",
                    "Li Bingyuan, Sun Yiran", List.of("Hành động"),
                    "Một kiếm khách cô độc trở lại thị trấn sa mạc bị thổ phỉ hoành hành để trả món nợ ân tình năm xưa.",
                    youtube("MtLd-USmnFQ")),
            new Film("dau-truong-sinh-tu-binh-minh-ngay-chieu-quan", "Đấu Trường Sinh Tử: Bình Minh Ngày Chiêu Quân", 158, "T16",
                    LocalDate.of(2026, 11, 20), "Francis Lawrence",
                    "Joseph Zada, Ralph Fiennes, Jesse Plemons, Mckenna Grace, Whitney Peak", List.of("Hành động", "Phiêu lưu", "Khoa học viễn tưởng"),
                    "Trở lại Panem 24 năm trước phần phim đầu tiên, câu chuyện bắt đầu vào buổi sáng Lễ Chiêu Quân lần thứ 50, kỳ Huyết trường Tứ phân thứ hai và cũng là một trong những mùa đấu tàn khốc nhất.",
                    youtube("fS35YSjopjE")),
            new Film("hexed-the-gioi-phep-thuat", "Hexed Thế Giới Phép Thuật", 110, "P", LocalDate.of(2026, 11, 27), "Jason Hand, Fawn Veerasunthorn",
                    "Hailee Steinfeld, Rashida Jones, Jodie Foster, Walton Goggins", List.of("Hoạt hình", "Hài", "Phiêu lưu", "Gia đình"),
                    "Cô bé Billie bất ngờ phát hiện mình có phép thuật và bị cuốn tới Hexe, một thế giới phù thủy rộng lớn. Đồng hành cùng người mẹ cẩn trọng, cô lần ra bí mật gia đình có thể thay đổi cả thế giới ấy.",
                    youtube("KXO21xZdUaM")),
            new Film("phi-vu-bong-tuyet-vang", "Phi Vụ Bông Tuyết Vàng", 85, "T16", LocalDate.of(2026, 12, 11), "Dương Khắc Linh, Phạm Hồ Sơn",
                    "Steven Nguyễn, Vân Trang, Peter Phạm, Kim Xuân, Đình Khang", List.of("Hành động", "Hài"),
                    "Đêm Giáng sinh, một gia đình kinh doanh trang sức lên du thuyền đấu giá để chuộc lại món gia bảo thất lạc thì con tàu bị cướp biển khống chế.",
                    youtube("mbUIutlu4NI")),
            new Film("dune-phan-3", "Dune: Hành Tinh Cát - Phần 3", 150, "T16", LocalDate.of(2026, 12, 18), "Denis Villeneuve",
                    "Timothée Chalamet, Zendaya, Florence Pugh, Anya Taylor-Joy, Jason Momoa", List.of("Phiêu lưu", "Khoa học viễn tưởng"),
                    "Gần hai mươi năm sau khi lên ngôi, Paul Atreides phải gánh hậu quả từ triều đại của mình khi một âm mưu nhắm vào Chani đe dọa những người anh yêu thương.",
                    youtube("of4DM5WWv4M")));

    static final List<Branch> BRANCHES = List.of(
            new Branch("01", "Hà Nội", "BB Cinema Hoàn Kiếm", "72 Tràng Thi, phường Hoàn Kiếm, Hà Nội"),
            new Branch("01", "Hà Nội", "BB Cinema Cầu Giấy", "241 Xuân Thủy, phường Cầu Giấy, Hà Nội"),
            new Branch("79", "TP. Hồ Chí Minh", "BB Cinema Bến Thành", "135 Nam Kỳ Khởi Nghĩa, phường Bến Thành, TP. Hồ Chí Minh"),
            new Branch("79", "TP. Hồ Chí Minh", "BB Cinema Thủ Đức", "216 Võ Văn Ngân, phường Thủ Đức, TP. Hồ Chí Minh"),
            new Branch("48", "Đà Nẵng", "BB Cinema Hải Châu", "255 Hùng Vương, phường Hải Châu, Đà Nẵng"),
            new Branch("92", "Cần Thơ", "BB Cinema Ninh Kiều", "38 Hòa Bình, phường Ninh Kiều, Cần Thơ"));

    static final List<Room> ROOMS = List.of(new Room("Phòng 01", 8, 12), new Room("Phòng 02", 8, 12), new Room("Phòng 03", 10, 14));

    static final List<Item> MENU = List.of(
            new Item("BB-POP-BUTTER-M", "Bắp rang bơ (vừa)", ProductCategory.POPCORN, 55000, Map.of()),
            new Item("BB-POP-BUTTER-L", "Bắp rang bơ (lớn)", ProductCategory.POPCORN, 65000, Map.of()),
            new Item("BB-POP-CHEESE-L", "Bắp phô mai (lớn)", ProductCategory.POPCORN, 75000, Map.of()),
            new Item("BB-POP-CARAMEL-L", "Bắp caramel (lớn)", ProductCategory.POPCORN, 75000, Map.of()),
            new Item("BB-DRINK-COKE-L", "Coca-Cola (lớn)", ProductCategory.DRINK, 35000, Map.of()),
            new Item("BB-DRINK-SPRITE-L", "Sprite (lớn)", ProductCategory.DRINK, 35000, Map.of()),
            new Item("BB-DRINK-PEACH-TEA", "Trà đào cam sả", ProductCategory.DRINK, 45000, Map.of()),
            new Item("BB-DRINK-WATER", "Nước suối", ProductCategory.DRINK, 20000, Map.of()),
            new Item("BB-SNACK-NACHOS", "Nachos sốt phô mai", ProductCategory.SNACK, 59000, Map.of()),
            new Item("BB-SNACK-SAUSAGE", "Xúc xích nướng", ProductCategory.SNACK, 39000, Map.of()),
            new Item("BB-SNACK-FRIES", "Khoai tây chiên", ProductCategory.SNACK, 45000, Map.of()),
            new Item("BB-COMBO-SOLO", "Combo Solo (1 bắp lớn + 1 Coca-Cola lớn)", ProductCategory.COMBO, 89000,
                    Map.of("BB-POP-BUTTER-L", 1, "BB-DRINK-COKE-L", 1)),
            new Item("BB-COMBO-COUPLE", "Combo Couple (1 bắp lớn + 2 Coca-Cola lớn)", ProductCategory.COMBO, 109000,
                    Map.of("BB-POP-BUTTER-L", 1, "BB-DRINK-COKE-L", 2)),
            new Item("BB-COMBO-CHEESE", "Combo Phô Mai (1 bắp phô mai + 1 trà đào)", ProductCategory.COMBO, 105000,
                    Map.of("BB-POP-CHEESE-L", 1, "BB-DRINK-PEACH-TEA", 1)),
            new Item("BB-COMBO-FAMILY", "Combo Gia Đình (2 bắp lớn + 4 nước)", ProductCategory.COMBO, 229000,
                    Map.of("BB-POP-BUTTER-L", 2, "BB-DRINK-COKE-L", 4)));

    /** Photos of the seeded snacks (static/images/fnb, from Unsplash; sources in NGUON-ANH.txt there). */
    static final Map<String, String> MENU_IMAGES = Map.ofEntries(
            Map.entry("BB-POP-BUTTER-M", "/images/fnb/bap-bo-vua.jpg"),
            Map.entry("BB-POP-BUTTER-L", "/images/fnb/bap-bo-lon.jpg"),
            Map.entry("BB-POP-CHEESE-L", "/images/fnb/bap-pho-mai.jpg"),
            Map.entry("BB-POP-CARAMEL-L", "/images/fnb/bap-caramel.jpg"),
            Map.entry("BB-DRINK-COKE-L", "/images/fnb/coca-cola.jpg"),
            Map.entry("BB-DRINK-SPRITE-L", "/images/fnb/sprite.jpg"),
            Map.entry("BB-DRINK-PEACH-TEA", "/images/fnb/tra-dao.jpg"),
            Map.entry("BB-DRINK-WATER", "/images/fnb/nuoc-suoi.jpg"),
            Map.entry("BB-SNACK-NACHOS", "/images/fnb/nachos.jpg"),
            Map.entry("BB-SNACK-SAUSAGE", "/images/fnb/xuc-xich.jpg"),
            Map.entry("BB-SNACK-FRIES", "/images/fnb/khoai-tay.jpg"),
            Map.entry("BB-COMBO-SOLO", "/images/fnb/combo-solo.jpg"),
            Map.entry("BB-COMBO-COUPLE", "/images/fnb/combo-couple.jpg"),
            Map.entry("BB-COMBO-CHEESE", "/images/fnb/combo-pho-mai.jpg"),
            Map.entry("BB-COMBO-FAMILY", "/images/fnb/combo-gia-dinh.jpg"),
            Map.entry("BB-DEMO-ONE", "/images/fnb/combo-solo.jpg"),
            Map.entry("BB-DEMO-PAIR", "/images/fnb/combo-couple.jpg"),
            Map.entry("BB-DEMO-GROUP", "/images/fnb/combo-hoi-ban.jpg"));

    /** Gives a seeded snack its photo while it has none, so an image an admin set is never replaced. */
    static void defaultImage(Product product) {
        String image = MENU_IMAGES.get(product.getSku());
        if (image != null && (product.getImageUrl() == null || product.getImageUrl().isBlank())) product.setImageUrl(image);
    }

    /** Snacks a new install creates as not for sale (taken off the menu). Admin can sell them again. */
    static final Set<String> OFF_MENU = Set.of("BB-SNACK-NACHOS", "BB-SNACK-SAUSAGE", "BB-SNACK-FRIES");

    @Transactional
    public SeedReport seed() {
        // Same advisory lock as the demo seed: two local processes never seed concurrently.
        em.createNativeQuery("select 1 from pg_advisory_xact_lock(2026102904)").getSingleResult();
        Counts added = new Counts();
        LocalDate today = LocalDate.now(clock);
        List<Movie> films = new ArrayList<>();
        for (Film film : FILMS) films.add(movie(film, today, added));
        promoteReleased(films, today);
        SeatType standard = seatType("STANDARD", 1, BigDecimal.ZERO);
        SeatType vip = seatType("VIP", 1, new BigDecimal("20000"));
        SeatType couple = seatType("COUPLE", 2, new BigDecimal("20000"));
        TicketPricing.repairLegacyZeroSurcharges(vip, couple); // trước khi sinh lịch, để giá VIP/đôi không bằng ghế thường
        Map<String, Product> menu = menu(added);
        List<Auditorium> rooms = new ArrayList<>();
        List<Cinema> branches = new ArrayList<>();
        for (Branch branch : BRANCHES) {
            Cinema cinema = cinema(branch, added);
            branches.add(cinema);
            for (Room spec : ROOMS) rooms.add(room(cinema, spec, added));
        }
        if (added.cinemas > 0) retireDemoCatalog(added);
        rooms.sort(Comparator.comparing(Auditorium::getId));
        // Same ordered room locks as the scheduling service uses when a showtime changes rooms.
        for (Auditorium room : rooms) em.refresh(room, LockModeType.PESSIMISTIC_WRITE);
        for (int index = 0; index < rooms.size(); index++) {
            Room spec = ROOMS.get(index % ROOMS.size());
            seatsIfEmpty(rooms.get(index), spec, standard, vip, couple, added);
        }
        for (Cinema cinema : branches) stock(cinema, menu.values());
        vouchers(today, added);
        retireDroppedFilms(films, today, added);
        schedule(rooms, films, today, added);
        SeedReport report = added.report();
        log.info("BB Cinema catalog: added {}", report);
        return report;
    }

    // ---- Movies ----------------------------------------------------------------------------------------------

    static String poster(Film film) { return POSTER_PREFIX + film.slug() + ".webp"; }

    /** The drawn poster card an earlier version of this catalog gave the film. */
    private static String posterCard(Film film) { return POSTER_PREFIX + film.slug() + ".svg"; }

    private Movie movie(Film film, LocalDate today, Counts added) {
        List<Movie> found = em.createQuery("select m from Movie m where m.posterUrl in :posters or lower(m.title) = lower(:title) order by m.id", Movie.class)
                .setParameter("posters", List.of(poster(film), posterCard(film))).setParameter("title", film.title())
                .setMaxResults(1).getResultList();
        if (!found.isEmpty()) return upgrade(found.get(0), film, added);
        Movie movie = new Movie();
        movie.setTitle(film.title()); movie.setDurationMinutes(film.minutes()); movie.setAgeRating(film.age());
        movie.setDescription(film.synopsis()); movie.setDirector(film.director()); movie.setCastList(film.cast());
        movie.setPosterUrl(poster(film)); movie.setTrailerUrl(film.trailer()); movie.setReleaseDate(film.release());
        movie.setStatus(film.release().isAfter(today) ? MovieStatus.COMING_SOON : MovieStatus.NOW_SHOWING);
        for (String name : film.genres()) movie.getGenres().add(genre(name, added));
        em.persist(movie); added.movies++;
        return movie;
    }

    /**
     * A film still showing the drawn card gets the official poster with the current synopsis and credits; one without a
     * trailer gets the official trailer. Anything an admin has changed is kept, and the running time never changes here
     * because existing showtimes were planned with it.
     */
    private Movie upgrade(Movie movie, Film film, Counts added) {
        boolean changed = false;
        if (posterCard(film).equals(movie.getPosterUrl())) {
            movie.setPosterUrl(poster(film));
            movie.setDescription(film.synopsis()); movie.setDirector(film.director()); movie.setCastList(film.cast());
            changed = true;
        }
        if (movie.getTrailerUrl() == null || movie.getTrailerUrl().isBlank()) {
            movie.setTrailerUrl(film.trailer());
            changed = true;
        }
        if (changed) added.upgradedMovies++;
        return movie;
    }

    /**
     * A catalog film no longer in {@link #FILMS} leaves the cinemas and is marked ended. Its future showtimes that nobody
     * has booked are re-planned: a room/day of the coming week whose showtimes are all catalog films, all still ahead and
     * all unbooked is cleared so {@link #schedule} plans it again with the current films. Elsewhere each such showtime
     * goes to a listed film that fits before the room's next showtime (fewest showtimes ahead first), or is removed when
     * none fits. Showtimes in use (see {@link #IN_USE}) are kept, so sold tickets stay valid.
     */
    private void retireDroppedFilms(List<Movie> listed, LocalDate today, Counts added) {
        Set<Long> listedIds = new HashSet<>();
        listed.forEach(movie -> listedIds.add(movie.getId()));
        added.retiredFilms = em.createQuery("""
                update Movie m set m.status = :ended
                where m.posterUrl like :prefix and m.status in :visible and m.id not in :listed""")
                .setParameter("ended", MovieStatus.ENDED).setParameter("prefix", POSTER_PREFIX + "%")
                .setParameter("visible", List.of(MovieStatus.NOW_SHOWING, MovieStatus.COMING_SOON))
                .setParameter("listed", listedIds).executeUpdate();

        LocalDateTime earliest = LocalDateTime.now(clock).plusMinutes(10);
        List<Showtime> orphaned = em.createQuery("""
                select s from Showtime s join fetch s.auditorium join s.movie m
                where m.posterUrl like :prefix and m.id not in :listed and s.startTime > :earliest and s.status in :open
                  and not (""" + IN_USE + """
                ) order by s.auditorium.id, s.startTime""", Showtime.class)
                .setParameter("prefix", POSTER_PREFIX + "%").setParameter("listed", listedIds).setParameter("earliest", earliest)
                .setParameter("open", List.of(ShowtimeStatus.SCHEDULED, ShowtimeStatus.OPEN_FOR_SALE))
                .setParameter("holding", HoldStatus.HOLDING).setParameter("live", LIVE_SESSIONS).getResultList();
        if (orphaned.isEmpty()) return;

        Map<Long, Set<LocalDate>> days = new TreeMap<>();
        for (Showtime show : orphaned) {
            LocalDate date = show.getStartTime().toLocalDate();
            if (date.isBefore(today.plusDays(SCHEDULE_DAYS))) days.computeIfAbsent(show.getAuditorium().getId(), room -> new TreeSet<>()).add(date);
        }
        Set<String> cleared = new HashSet<>();
        days.forEach((room, dates) -> dates.forEach(date -> {
            if (clearForReplanning(room, date, earliest, added)) cleared.add(room + "/" + date);
        }));

        Map<Long, Long> ahead = new HashMap<>();
        listed.forEach(movie -> ahead.put(movie.getId(), 0L));
        for (Object[] row : em.createQuery("""
                select s.movie.id, count(s) from Showtime s
                where s.movie.id in :listed and s.startTime > :earliest and s.status <> :cancelled group by s.movie.id""", Object[].class)
                .setParameter("listed", listedIds).setParameter("earliest", earliest)
                .setParameter("cancelled", ShowtimeStatus.CANCELLED).getResultList()) {
            ahead.put((Long) row[0], (Long) row[1]);
        }
        for (Showtime show : orphaned) {
            LocalDate date = show.getStartTime().toLocalDate();
            if (cleared.contains(show.getAuditorium().getId() + "/" + date)) continue;
            LocalDateTime limit = date.atTime(LAST_END);
            List<LocalDateTime> next = em.createQuery("""
                    select min(s.startTime) from Showtime s
                    where s.auditorium.id = :room and s.startTime > :start and s.status <> :cancelled""", LocalDateTime.class)
                    .setParameter("room", show.getAuditorium().getId()).setParameter("start", show.getStartTime())
                    .setParameter("cancelled", ShowtimeStatus.CANCELLED).getResultList();
            if (!next.isEmpty() && next.get(0) != null && next.get(0).minusMinutes(CLEANING_MINUTES).isBefore(limit)) {
                limit = next.get(0).minusMinutes(CLEANING_MINUTES);
            }
            LocalDateTime cutoff = limit;
            Movie replacement = listed.stream()
                    .filter(movie -> bookable(movie, date) && !show.getStartTime().plusMinutes(movie.getDurationMinutes()).isAfter(cutoff))
                    .min(Comparator.comparing((Movie movie) -> ahead.get(movie.getId()))).orElse(null);
            if (replacement == null) {
                // An expired session or hold is history that points at this showtime: then it stays as it is.
                if (em.createQuery("select count(s) from Showtime s where s = :show and " + REFERENCED, Long.class)
                        .setParameter("show", show).getSingleResult() > 0) continue;
                em.createQuery("delete from ShowtimePrice p where p.showtime = :show").setParameter("show", show).executeUpdate();
                em.remove(show);
                added.removedShowtimes++;
            } else {
                show.setMovie(replacement);
                show.setEndTime(show.getStartTime().plusMinutes(replacement.getDurationMinutes()));
                ahead.merge(replacement.getId(), 1L, Long::sum);
                added.reassignedShowtimes++;
            }
        }
        em.flush();
    }

    /**
     * JPQL condition on showtime {@code s}: someone booked it or is booking it. Tickets, a seat being held, a booking
     * session still open, any hold or session that became an order (also a refunded one, whose history names the film),
     * or a staff incident. Expired sessions that never became an order do not count.
     */
    private static final String IN_USE = """
            (exists (select t.id from Ticket t where t.showtime = s)
             or exists (select h.id from SeatHold h where h.showtime = s and (h.status = :holding or h.order is not null))
             or exists (select b.id from BookingSession b where b.showtime = s and (b.status in :live or b.order is not null))
             or exists (select i.id from StaffIncident i where i.showtime = s))""";
    private static final List<BookingSessionStatus> LIVE_SESSIONS = List.of(BookingSessionStatus.ACTIVE, BookingSessionStatus.CHECKOUT);
    /** JPQL condition on showtime {@code s}: rows that keep it from being deleted, expired holds and sessions included (history). */
    private static final String REFERENCED = """
            (exists (select h.id from SeatHold h where h.showtime = s) or exists (select b.id from BookingSession b where b.showtime = s))""";

    /** Deletes a room/day's showtimes when every one is a catalog film, still ahead and referenced by nothing. */
    private boolean clearForReplanning(Long room, LocalDate date, LocalDateTime earliest, Counts added) {
        long kept = em.createQuery("""
                select count(s) from Showtime s join s.movie m
                where s.auditorium.id = :room and s.startTime >= :from and s.startTime < :to
                  and (s.startTime <= :earliest or s.status not in :open or m.posterUrl is null or m.posterUrl not like :prefix
                       or """ + IN_USE + " or " + REFERENCED + """
                )""", Long.class)
                .setParameter("room", room).setParameter("from", date.atStartOfDay()).setParameter("to", date.plusDays(1).atStartOfDay())
                .setParameter("earliest", earliest).setParameter("prefix", POSTER_PREFIX + "%")
                .setParameter("open", List.of(ShowtimeStatus.SCHEDULED, ShowtimeStatus.OPEN_FOR_SALE))
                .setParameter("holding", HoldStatus.HOLDING).setParameter("live", LIVE_SESSIONS).getSingleResult();
        if (kept > 0) return false;
        em.createQuery("""
                delete from ShowtimePrice p where p.showtime.id in (select s.id from Showtime s
                  where s.auditorium.id = :room and s.startTime >= :from and s.startTime < :to)""")
                .setParameter("room", room).setParameter("from", date.atStartOfDay()).setParameter("to", date.plusDays(1).atStartOfDay())
                .executeUpdate();
        added.removedShowtimes += em.createQuery("delete from Showtime s where s.auditorium.id = :room and s.startTime >= :from and s.startTime < :to")
                .setParameter("room", room).setParameter("from", date.atStartOfDay()).setParameter("to", date.plusDays(1).atStartOfDay())
                .executeUpdate();
        added.replannedDays++;
        return true;
    }

    /** A catalog film still marked coming soon goes on show once its release date arrives. Other statuses are left as set. */
    private void promoteReleased(List<Movie> films, LocalDate today) {
        for (Movie movie : films) {
            if (movie.getPosterUrl() != null && movie.getPosterUrl().startsWith(POSTER_PREFIX)
                    && movie.getStatus() == MovieStatus.COMING_SOON
                    && movie.getReleaseDate() != null && !movie.getReleaseDate().isAfter(today)) {
                movie.setStatus(MovieStatus.NOW_SHOWING);
            }
        }
    }

    private Genre genre(String name, Counts added) {
        List<Genre> found = em.createQuery("select g from Genre g where lower(g.genreName) = lower(:name)", Genre.class)
                .setParameter("name", name).setMaxResults(1).getResultList();
        if (!found.isEmpty()) return found.get(0);
        Genre genre = new Genre(); genre.setGenreName(name); em.persist(genre); added.genres++;
        return genre;
    }

    // ---- Cinemas, rooms, seats ---------------------------------------------------------------------------------

    private Cinema cinema(Branch branch, Counts added) {
        List<Cinema> found = em.createQuery("select c from Cinema c where lower(c.cinemaName) = lower(:name) order by c.id", Cinema.class)
                .setParameter("name", branch.name()).setMaxResults(1).getResultList();
        if (!found.isEmpty()) return found.get(0);
        Cinema cinema = new Cinema();
        cinema.setCinemaName(branch.name()); cinema.setAddress(branch.address()); cinema.setHotline("1900 0000");
        cinema.setProvince(province(branch, added)); cinema.setStatus(CinemaStatus.ACTIVE);
        em.persist(cinema); added.cinemas++;
        return cinema;
    }

    private Province province(Branch branch, Counts added) {
        List<Province> found = em.createQuery("select p from Province p where p.code = :code or (p.provinceName = :name and (p.code is null or p.code not like 'DEMO%')) order by p.id", Province.class)
                .setParameter("code", branch.provinceCode()).setParameter("name", branch.province()).setMaxResults(1).getResultList();
        if (!found.isEmpty()) return found.get(0);
        Province province = new Province(); province.setProvinceName(branch.province()); province.setCode(branch.provinceCode());
        em.persist(province); added.provinces++;
        return province;
    }

    private Auditorium room(Cinema cinema, Room spec, Counts added) {
        List<Auditorium> found = em.createQuery("select a from Auditorium a where a.cinema.id = :cinema and a.name = :name order by a.id", Auditorium.class)
                .setParameter("cinema", cinema.getId()).setParameter("name", spec.name()).setMaxResults(1).getResultList();
        if (!found.isEmpty()) return found.get(0);
        Auditorium room = new Auditorium();
        room.setCinema(cinema); room.setName(spec.name()); room.setTotalRows(spec.rows()); room.setTotalCols(spec.cols());
        room.setStatus(AuditoriumStatus.ACTIVE);
        em.persist(room); added.auditoriums++;
        return room;
    }

    /** Front rows standard, the rows before the back VIP, the back row couple seats. */
    private void seatsIfEmpty(Auditorium room, Room spec, SeatType standard, SeatType vip, SeatType couple, Counts added) {
        long existing = em.createQuery("select count(s) from Seat s where s.auditorium.id = :room", Long.class)
                .setParameter("room", room.getId()).getSingleResult();
        if (existing > 0) return;
        if (!room.getTotalRows().equals(spec.rows()) || !room.getTotalCols().equals(spec.cols()) || couple.getSeatSpan() != 2
                || standard.getSeatSpan() != 1 || vip.getSeatSpan() != 1) {
            log.warn("Preserving edited room/seat type configuration for auditorium {}", room.getId());
            return;
        }
        int vipFrom = spec.rows() - 1 - (spec.rows() >= 10 ? 3 : 2);
        for (int row = 0; row < spec.rows(); row++) {
            SeatType type = row == spec.rows() - 1 ? couple : row >= vipFrom ? vip : standard;
            for (int column = 0; column < spec.cols(); column += type.getSeatSpan()) {
                Seat seat = new Seat();
                seat.setAuditorium(room); seat.setSeatType(type);
                seat.setRowLabel(String.valueOf((char) ('A' + row))); seat.setColNumber(column + 1);
                seat.setGridX(column); seat.setGridY(row); seat.setStatus(SeatStatus.AVAILABLE);
                em.persist(seat); added.seats++;
            }
        }
        em.flush();
    }

    private SeatType seatType(String name, int span, BigDecimal surcharge) {
        List<SeatType> found = em.createQuery("select t from SeatType t where lower(t.typeName) = lower(:name) order by t.id", SeatType.class)
                .setParameter("name", name).setMaxResults(1).getResultList();
        if (!found.isEmpty()) return found.get(0);
        SeatType type = new SeatType(); type.setTypeName(name); type.setSeatSpan(span); type.setDefaultSurcharge(surcharge);
        em.persist(type);
        return type;
    }

    /** The first time the real branches are created, the fictional "(Mẫu)" sample cinemas and films stop being offered. */
    private void retireDemoCatalog(Counts added) {
        added.retiredDemoCinemas = em.createQuery("""
                update Cinema c set c.status = :archived where c.status = :active and c.cinemaName like '%(Mẫu)'
                  and c.province.id in (select p.id from Province p where p.code like 'DEMO%')""")
                .setParameter("archived", CinemaStatus.ARCHIVED).setParameter("active", CinemaStatus.ACTIVE).executeUpdate();
        added.retiredDemoMovies = em.createQuery("""
                update Movie m set m.status = :hidden where m.posterUrl like '/demo/posters/%' and m.status in :visible""")
                .setParameter("hidden", MovieStatus.HIDDEN)
                .setParameter("visible", List.of(MovieStatus.NOW_SHOWING, MovieStatus.COMING_SOON)).executeUpdate();
    }

    // ---- Snack bar and vouchers --------------------------------------------------------------------------------

    private Map<String, Product> menu(Counts added) {
        Map<String, Product> result = new LinkedHashMap<>();
        for (Item item : MENU) {
            Product product = em.createQuery("from Product p where p.sku = :sku", Product.class)
                    .setParameter("sku", item.sku()).getResultStream().findFirst().orElse(null);
            if (product == null) {
                product = new Product();
                product.setSku(item.sku()); product.setName(item.name()); product.setCategory(item.category());
                product.setIsCombo(item.category() == ProductCategory.COMBO); product.setPrice(BigDecimal.valueOf(item.price()));
                if (OFF_MENU.contains(item.sku())) product.setStatus(ProductStatus.DISCONTINUED);
                em.persist(product); added.products++;
                for (var part : item.parts().entrySet()) {
                    Product child = result.get(part.getKey());
                    ComboItem line = new ComboItem();
                    line.setId(new ComboItemId(product.getId(), child.getId()));
                    line.setComboProduct(product); line.setChildProduct(child); line.setQuantity(part.getValue());
                    em.persist(line);
                }
            }
            defaultImage(product);
            result.put(item.sku(), product);
        }
        return result;
    }

    private void stock(Cinema cinema, Collection<Product> products) {
        Set<Long> stocked = new HashSet<>(em.createQuery("select i.product.id from CinemaInventory i where i.cinema.id = :cinema", Long.class)
                .setParameter("cinema", cinema.getId()).getResultList());
        for (Product product : products) {
            if (stocked.contains(product.getId())) continue;
            CinemaInventory inventory = new CinemaInventory();
            inventory.setCinema(cinema); inventory.setProduct(product); inventory.setStockQuantity(200);
            em.persist(inventory);
        }
    }

    private void vouchers(LocalDate today, Counts added) {
        // The customer site advertises this code on the offers page and at checkout.
        voucher("BBCINEMA10", "Giảm 10% cho đơn từ 100.000 đ", "PERCENTAGE", 10, 30000L, 100000,
                today.atStartOfDay(), today.plusYears(1).atStartOfDay(), null, added);
        voucher("CHAOBAN30K", "Giảm 30.000đ cho đơn từ 150.000đ", "FIXED_AMOUNT", 30000, null, 150000,
                today.atStartOfDay(), today.plusMonths(6).atStartOfDay(), 1000, added);
        voucher("BBCOMBO15", "Giảm 15%, tối đa 50.000đ cho đơn từ 200.000đ", "PERCENTAGE", 15, 50000L, 200000,
                today.atStartOfDay(), today.plusMonths(3).atStartOfDay(), 500, added);
        voucher("GIANGSINH2026", "Giáng sinh: giảm 20%, tối đa 40.000đ cho đơn từ 160.000đ", "PERCENTAGE", 20, 40000L, 160000,
                LocalDate.of(2026, 12, 15).atStartOfDay(), LocalDate.of(2027, 1, 1).atStartOfDay(), 300, added);
    }

    private void voucher(String code, String title, String type, long value, Long cap, long minimum,
                         LocalDateTime start, LocalDateTime end, Integer limit, Counts added) {
        if (em.createQuery("select count(p) from Promotion p where upper(p.promoCode) = :code", Long.class)
                .setParameter("code", code).getSingleResult() != 0) return;
        Promotion promo = new Promotion();
        promo.setPromoCode(code); promo.setTitle(title); promo.setDiscountType(type);
        promo.setDiscountValue(BigDecimal.valueOf(value)); promo.setMaxDiscountAmount(cap == null ? null : BigDecimal.valueOf(cap));
        promo.setConditionsJson("{\"minimumSubtotal\":" + minimum + "}");
        promo.setStartDate(start); promo.setEndDate(end); promo.setUsageLimit(limit);
        promo.setApprovalStatus(ApprovalStatus.APPROVED);
        em.persist(promo); added.promotions++;
    }

    // ---- Showtimes ---------------------------------------------------------------------------------------------

    /**
     * Fills each empty room/day of the coming week back to back from 09:00, with a 20 minute turnaround, rotating
     * the films already released on that day. Run at every start, this keeps a week of sales ahead.
     */
    private void schedule(List<Auditorium> rooms, List<Movie> films, LocalDate today, Counts added) {
        LocalDateTime earliest = LocalDateTime.now(clock).plusMinutes(10);
        for (int roomIndex = 0; roomIndex < rooms.size(); roomIndex++) {
            Auditorium room = rooms.get(roomIndex);
            if (room.getStatus() != AuditoriumStatus.ACTIVE || room.getCinema().getStatus() != CinemaStatus.ACTIVE) continue;
            List<Seat> layout = em.createQuery("select s from Seat s join fetch s.seatType where s.auditorium.id = :room order by s.gridY, s.gridX", Seat.class)
                    .setParameter("room", room.getId()).getResultList();
            if (layout.stream().noneMatch(s -> s.getStatus() == SeatStatus.AVAILABLE)) continue;
            for (int day = 0; day < SCHEDULE_DAYS; day++) {
                LocalDate date = today.plusDays(day);
                long planned = em.createQuery("select count(s) from Showtime s where s.auditorium.id = :room and s.startTime >= :from and s.startTime < :to", Long.class)
                        .setParameter("room", room.getId()).setParameter("from", date.atStartOfDay())
                        .setParameter("to", date.plusDays(1).atStartOfDay()).getSingleResult();
                if (planned > 0) continue; // Includes cancellations and manual plans: never refill a day someone touched.
                List<Movie> showing = films.stream().filter(m -> bookable(m, date)).toList();
                if (showing.isEmpty()) continue;
                LocalDateTime start = date.atTime(FIRST_SHOW).plusMinutes(15L * (roomIndex % 3));
                int pick = roomIndex + day;
                while (true) {
                    Movie movie = showing.get(pick++ % showing.size());
                    LocalDateTime end = start.plusMinutes(movie.getDurationMinutes());
                    if (end.isAfter(date.atTime(LAST_END))) break;
                    if (start.isAfter(earliest)) {
                        ShowtimeResponse created = scheduling.createShowtime(new ShowtimeRequest(movie.getId(), room.getCinema().getId(),
                                room.getId(), start, pricing.standardPrice(start, TicketPricing.DEFAULT_FORMAT), prices(layout, start)));
                        scheduling.updateStatus(created.id(), new StatusRequest(ShowtimeStatus.OPEN_FOR_SALE));
                        added.showtimes++;
                    }
                    start = roundUp(end.plusMinutes(CLEANING_MINUTES));
                }
            }
        }
    }

    private static boolean bookable(Movie movie, LocalDate date) {
        return (movie.getStatus() == MovieStatus.NOW_SHOWING || movie.getStatus() == MovieStatus.COMING_SOON)
                && movie.getDurationMinutes() != null && movie.getDurationMinutes() > 0
                && (movie.getReleaseDate() == null || !movie.getReleaseDate().isAfter(date));
    }

    static LocalDateTime roundUp(LocalDateTime time) {
        int over = time.getMinute() % 5;
        return (over == 0 ? time : time.plusMinutes(5 - over)).withSecond(0).withNano(0);
    }

    /** Giá theo bảng giá chung (TicketPricing): ghế thường theo khung giờ/ngày, ghế khác = thường × số ô + phụ thu loại ghế. */
    private List<PriceInput> prices(List<Seat> layout, LocalDateTime start) {
        BigDecimal standard = pricing.standardPrice(start, TicketPricing.DEFAULT_FORMAT);
        Map<Integer, SeatType> types = new TreeMap<>();
        layout.stream().filter(s -> s.getStatus() != SeatStatus.AISLE).forEach(s -> types.put(s.getSeatType().getId(), s.getSeatType()));
        return types.values().stream().map(type -> new PriceInput(type.getId(), TicketPricing.seatPrice(standard, type))).toList();
    }

    private static class Counts {
        int provinces, cinemas, auditoriums, seats, genres, movies, products, promotions, showtimes, retiredDemoCinemas, retiredDemoMovies,
                upgradedMovies, retiredFilms, replannedDays, reassignedShowtimes, removedShowtimes;
        SeedReport report() {
            return new SeedReport(provinces, cinemas, auditoriums, seats, genres, movies, products, promotions, showtimes,
                    retiredDemoCinemas, retiredDemoMovies, upgradedMovies, retiredFilms, replannedDays, reassignedShowtimes, removedShowtimes);
        }
    }
}
