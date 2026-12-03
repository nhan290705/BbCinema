package com.example.bbcinema;

import com.example.bbcinema.config.LoginOpenApiConfig;
import com.example.bbcinema.config.PasswordConfig;
import com.example.bbcinema.controller.ApiExceptionHandler;
import com.example.bbcinema.controller.BookingController;
import com.example.bbcinema.controller.DemoPaymentController;
import com.example.bbcinema.controller.HomepageBannerController;
import com.example.bbcinema.controller.HomepageBannerAdminController;
import com.example.bbcinema.service.HomepageBannerService;
import com.example.bbcinema.service.MoviePosterStorage;
import com.example.bbcinema.dto.BookingDtos.*;
import com.example.bbcinema.enums.*;
import com.example.bbcinema.model.booking.*;
import com.example.bbcinema.model.cinema.*;
import com.example.bbcinema.model.movie.*;
import com.example.bbcinema.model.user.*;
import com.example.bbcinema.repository.*;
import com.example.bbcinema.security.SecurityConfig;
import com.example.bbcinema.service.BookingExpiryJob;
import com.example.bbcinema.service.BookingService;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.*;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.autoconfigure.EnableAutoConfiguration;
import org.springframework.boot.autoconfigure.domain.EntityScan;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Import;
import org.springframework.data.jpa.repository.config.EnableJpaRepositories;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.provisioning.InMemoryUserDetailsManager;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.web.server.ResponseStatusException;

import java.io.IOException;
import java.math.BigDecimal;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.time.Duration;
import java.time.LocalDateTime;
import java.util.*;
import java.util.concurrent.*;
import java.util.function.Supplier;

import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

/** Opt-in PostgreSQL tests create/drop only a new, randomly named schema; public data is untouched. */
@EnabledIfEnvironmentVariable(named = "BBCINEMA_DATABASE_TEST", matches = "true")
@SpringBootTest(classes = BookingDatabaseTest.Config.class, properties = {
        "spring.jpa.hibernate.ddl-auto=create", "spring.jpa.show-sql=false",
        "bbcinema.open-browser=false", "bbcinema.demo-data.enabled=false", "bbcinema.payment-demo.enabled=true",
        "spring.datasource.hikari.maximum-pool-size=6", "BBCINEMA_MAIL_FROM=noreply@example.test",
        "bbcinema.staff.demo-checkin.enabled=true"
})
@AutoConfigureMockMvc
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_CLASS)
class BookingDatabaseTest {
    private static final String SCHEMA = "bb_booking_test_" + UUID.randomUUID().toString().replace("-", "");
    private static final Properties DB = databaseProperties();

    @Configuration(proxyBeanMethods = false)
    @EnableAutoConfiguration
    @EntityScan("com.example.bbcinema.model")
    @EnableJpaRepositories("com.example.bbcinema.repository")
    @Import({com.example.bbcinema.service.CustomerCart.class, com.example.bbcinema.service.CustomerMessages.class,
            BookingController.class, DemoPaymentController.class,
            com.example.bbcinema.service.CatalogApprovalService.class,
            com.example.bbcinema.service.CinemaManagementService.class,
            com.example.bbcinema.service.MovieManagementService.class,
            com.example.bbcinema.service.ShowtimeManagementService.class,
            com.example.bbcinema.service.SeatLayoutService.class,
            com.example.bbcinema.controller.CatalogApprovalController.class,
            com.example.bbcinema.controller.AuthPageController.class,
            com.example.bbcinema.controller.CinemaManagementController.class,
            com.example.bbcinema.controller.MovieAdminController.class,
            com.example.bbcinema.controller.ShowtimeAdminController.class,
            com.example.bbcinema.service.StaffOperations.class,
            com.example.bbcinema.service.ManagerOperationsService.class,
            com.example.bbcinema.controller.ManagerOperationsController.class,
            com.example.bbcinema.controller.StaffOperationsController.class,
            com.example.bbcinema.controller.CustomerOrderController.class,
            com.example.bbcinema.controller.CustomerAccountController.class,
            com.example.bbcinema.service.CustomerAccountService.class, BookingService.class, ApiExceptionHandler.class,
            SecurityConfig.class, PasswordConfig.class, LoginOpenApiConfig.class,
            HomepageBannerController.class, HomepageBannerAdminController.class, HomepageBannerService.class, MoviePosterStorage.class})
    static class Config {
        @Bean BookingFlowTest.MutableClock cinemaClock() { return new BookingFlowTest.MutableClock(); }
        @Bean org.springframework.mail.javamail.JavaMailSender mailSender() {
            return org.mockito.Mockito.mock(org.springframework.mail.javamail.JavaMailSender.class);
        }
        @Bean UserDetailsService userDetails() { return new InMemoryUserDetailsManager(); }
    }

    @DynamicPropertySource
    static void isolatedSchema(DynamicPropertyRegistry registry) throws SQLException {
        try (var connection = DriverManager.getConnection(DB.getProperty("url"), DB.getProperty("username"), DB.getProperty("password"));
             var statement = connection.createStatement()) {
            statement.execute("CREATE SCHEMA " + SCHEMA);
        }
        registry.add("spring.datasource.url", () -> DB.getProperty("url")
                + (DB.getProperty("url").contains("?") ? "&" : "?") + "currentSchema=" + SCHEMA);
        registry.add("spring.datasource.username", () -> DB.getProperty("username"));
        registry.add("spring.datasource.password", () -> DB.getProperty("password"));
        registry.add("spring.jpa.properties.hibernate.default_schema", () -> SCHEMA);
    }

    @Autowired MockMvc mvc;
    @Autowired ObjectMapper mapper;
    @Autowired BookingService service;
    @Autowired BookingFlowTest.MutableClock clock;
    @Autowired BookingSessionRepository sessions;
    @Autowired SeatHoldRepository holds;
    @Autowired OrderRepository orders;
    @Autowired TicketRepository tickets;
    @Autowired PaymentRepository payments;
    @Autowired com.example.bbcinema.service.StaffOperations operations;
    @Autowired AuditLogRepository audit;
    @Autowired com.example.bbcinema.service.ManagerOperationsService managerOps;
    @Autowired StaffShiftRepository staffShifts;
    @Autowired ProductRepository products;
    @Autowired CinemaInventoryRepository inventory;
    @Autowired PromotionRepository promotions;
    @Autowired org.springframework.security.crypto.password.PasswordEncoder passwordEncoder;
    @Autowired org.springframework.mail.javamail.JavaMailSender mailSender;
    @Autowired RoleRepository roles;
    @Autowired UserRepository users;
    @Autowired ProvinceRepository provinces;
    @Autowired GenreRepository genreRepository;
    @Autowired CinemaRepository cinemas;
    @Autowired AuditoriumRepository auditoriums;
    @Autowired SeatRepository seats;
    @Autowired SeatTypeRepository types;
    @Autowired MovieRepository movies;
    @Autowired ShowtimeRepository showtimes;
    @Autowired ShowtimePriceRepository prices;
    @Autowired HomepageBannerService bannerService;
    @Autowired HomepageBannerRepository banners;

    @BeforeEach void resetClock() { clock.reset(); prepareOtpMailer(); }

    @AfterAll
    void removeOnlyIsolatedTestSchema() throws SQLException {
        try (var connection = DriverManager.getConnection(DB.getProperty("url"), DB.getProperty("username"), DB.getProperty("password"));
             var statement = connection.createStatement()) {
            statement.execute("DROP SCHEMA " + SCHEMA + " CASCADE");
        }
    }

    @Test
    void homepageBannersPersistWithAdminRightsVersionsReorderingAndDeletion() throws Exception {
        bannerService.initializeDefaults();
        assertEquals(3, banners.count());
        mvc.perform(get("/api/banners")).andExpect(status().isOk()).andExpect(jsonPath("$.length()").value(3));
        mvc.perform(get("/api/admin/banners")).andExpect(status().isUnauthorized());
        mvc.perform(get("/api/admin/banners").with(user("customer").roles("CUSTOMER"))).andExpect(status().isForbidden());
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("title", "Banner kiểm thử"); body.put("image", "/demo/posters/galaxy-code.svg");
        body.put("active", true); body.put("tone", "green"); body.put("badge", "P"); body.put("sortOrder", 3);
        mvc.perform(post("/api/admin/banners").with(user("customer").roles("CUSTOMER")).with(csrf())
                .contentType("application/json").content(mapper.writeValueAsString(body))).andExpect(status().isForbidden());
        JsonNode created = mapper.readTree(mvc.perform(post("/api/admin/banners").with(user("admin").roles("ADMIN")).with(csrf())
                        .contentType("application/json").content(mapper.writeValueAsString(body)))
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString());
        long id = created.path("id").asLong();
        body.put("version", created.path("version").asLong()); body.put("active", false); body.put("title", "Banner đã sửa");
        mvc.perform(put("/api/admin/banners/" + id).with(user("admin").roles("ADMIN")).with(csrf())
                .contentType("application/json").content(mapper.writeValueAsString(body)))
                .andExpect(status().isOk()).andExpect(jsonPath("$.title").value("Banner đã sửa"));
        mvc.perform(get("/api/banners")).andExpect(jsonPath("$.length()").value(3));
        mvc.perform(put("/api/admin/banners/" + id).with(user("admin").roles("ADMIN")).with(csrf())
                .contentType("application/json").content(mapper.writeValueAsString(body))).andExpect(status().isConflict());
        var items = new ArrayList<>(bannerService.list(true));
        Collections.reverse(items);
        var order = items.stream().map(b -> Map.of("id", b.id(), "version", b.version())).toList();
        mvc.perform(put("/api/admin/banners/order").with(user("admin").roles("ADMIN")).with(csrf())
                .contentType("application/json").content(mapper.writeValueAsString(Map.of("banners", order))))
                .andExpect(status().isOk()).andExpect(jsonPath("$[0].id").value(id));
        for (var b : bannerService.list(true)) {
            mvc.perform(delete("/api/admin/banners/" + b.id()).param("version", b.version().toString())
                    .with(user("admin").roles("ADMIN")).with(csrf())).andExpect(status().isNoContent());
        }
        bannerService.initializeDefaults();
        assertTrue(bannerService.list(true).isEmpty(), "Deleted banners must not reappear after initialization/restart");
        mvc.perform(get("/api/banners")).andExpect(jsonPath("$.length()").value(0));
    }

    @Test
    void swaggerPublishesFlowAndHttpEnforcesAuthenticationCsrfValidationAndOwnership() throws Exception {
        Fixture f = fixture();
        mvc.perform(get("/v3/api-docs")).andExpect(status().isOk())
                .andExpect(jsonPath("$.paths['/api/showtimes/{showtimeId}/booking-sessions'].post").exists())
                .andExpect(jsonPath("$.paths['/api/booking-sessions/{sessionId}/checkout'].post").exists())
                .andExpect(jsonPath("$.paths['/api/booking-sessions/{sessionId}'].get.responses['200'].content['*/*'].schema['$ref']")
                        .value("#/components/schemas/SessionResponse"));
        mvc.perform(get("/api/showtimes/" + f.showtime() + "/seat-map")).andExpect(status().isUnauthorized());
        mvc.perform(post("/api/showtimes/" + f.showtime() + "/booking-sessions").with(csrf()))
                .andExpect(status().isUnauthorized());
        mvc.perform(post("/api/showtimes/" + f.showtime() + "/booking-sessions").with(user(f.first()).roles("CUSTOMER")))
                .andExpect(status().isForbidden());
        JsonNode started = mapper.readTree(mvc.perform(post("/api/showtimes/" + f.showtime() + "/booking-sessions")
                        .with(user(f.first()).roles("CUSTOMER")).with(csrf()))
                .andExpect(status().isOk()).andExpect(jsonPath("$.sessionRemainingSeconds").value(600))
                .andExpect(jsonPath("$.seatMap.settings.screenPosition").value("TOP"))
                .andReturn().getResponse().getContentAsString());
        String id = started.path("sessionId").asText();
        mvc.perform(get("/api/booking-sessions/" + id).with(user(f.second()).roles("CUSTOMER")))
                .andExpect(status().isNotFound());
        mvc.perform(put("/api/booking-sessions/" + id + "/seats").with(user(f.first()).roles("CUSTOMER")).with(csrf())
                .contentType("application/json").content("{\"seatIds\":[null]}"))
                .andExpect(status().isBadRequest());
        mvc.perform(put("/api/booking-sessions/" + id + "/seats").with(user(f.first()).roles("CUSTOMER")).with(csrf())
                .contentType("application/json").content("{\"seatIds\":[" + f.a1() + "," + f.a2() + "]}"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.holdRemainingSeconds").value(300))
                .andExpect(jsonPath("$.ticketSubtotal").value(180000));
        clock.advance(Duration.ofMinutes(10));
        mvc.perform(put("/api/booking-sessions/" + id + "/seats").with(user(f.first()).roles("CUSTOMER")).with(csrf())
                .contentType("application/json").content("{\"seatIds\":[" + f.a1() + "]}"))
                .andExpect(status().isGone());
        assertEquals(BookingSessionStatus.EXPIRED, sessions.findById(UUID.fromString(id)).orElseThrow().getStatus(),
                "Expiry is committed even when the mutation returns HTTP 410");
    }

    @Test
    void twoCustomersRacingForTheSameSeatProduceExactlyOneLiveHold() throws Exception {
        Fixture f = fixture();
        var first = service.startSession(f.showtime(), f.first());
        var second = service.startSession(f.showtime(), f.second());
        var result = race(() -> trySelect(first.sessionId(), f.a1(), f.first()),
                () -> trySelect(second.sessionId(), f.a1(), f.second()));
        assertEquals(List.of(200, 409), result.stream().sorted().toList());
        assertEquals(1, holds.findByShowtimeIdAndStatus(f.showtime(), HoldStatus.HOLDING).size());
        assertEquals(f.physicalSeats() - 1, showtimes.countAvailableSeats(f.room(), f.showtime(), LocalDateTime.now(clock)));
    }

    @Test
    void concurrentOpeningAndCheckoutRetriesReuseTheSameSessionAndOrder() throws Exception {
        Fixture f = fixture();
        var opened = race(() -> service.startSession(f.showtime(), f.first()), () -> service.startSession(f.showtime(), f.first()));
        assertEquals(opened.get(0).sessionId(), opened.get(1).sessionId());
        UUID id = opened.get(0).sessionId();
        service.selectSeats(id, new SelectSeatsRequest(List.of(f.a1(), f.a2())), f.first());
        var checked = race(() -> service.checkout(id, f.first()), () -> service.checkout(id, f.first()));
        assertEquals(checked.get(0).order().orderId(), checked.get(1).order().orderId());
        assertEquals(PaymentStatus.PENDING, checked.get(0).order().paymentStatus());
        assertFalse(tickets.existsByShowtimeId(f.showtime()));
        var stored = holds.findByShowtimeIdAndStatus(f.showtime(), HoldStatus.HOLDING);
        assertEquals(2, stored.size());
        assertTrue(stored.stream().allMatch(h -> h.getOrder().getId().equals(checked.get(0).order().orderId())));
    }

    @Test
    void jobReleasesExpiredSeatsAndOrdersWithoutAnyBrowserRequestAndASecondShowtimeIsIndependent() {
        Fixture f = fixture();
        var first = service.startSession(f.showtime(), f.first());
        service.selectSeats(first.sessionId(), new SelectSeatsRequest(List.of(f.a1())), f.first());
        var checked = service.checkout(first.sessionId(), f.first());
        assertEquals(Availability.AVAILABLE, service.getSeatMap(f.secondShowtime(), f.second()).seats().get(0).availability());
        assertEquals(f.physicalSeats() - 1, showtimes.countAvailableSeats(f.room(), f.showtime(), LocalDateTime.now(clock)));
        clock.advance(Duration.ofMinutes(5));
        new BookingExpiryJob(sessions, holds, service, clock).releaseExpired();
        assertEquals(PaymentStatus.EXPIRED, orders.findById(checked.order().orderId()).orElseThrow().getPaymentStatus());
        assertEquals(BookingSessionStatus.EXPIRED, sessions.findById(first.sessionId()).orElseThrow().getStatus());
        assertTrue(holds.findByShowtimeIdAndStatus(f.showtime(), HoldStatus.HOLDING).isEmpty());
        assertEquals(f.physicalSeats(), showtimes.countAvailableSeats(f.room(), f.showtime(), LocalDateTime.now(clock)));
        var second = service.startSession(f.showtime(), f.second());
        assertEquals(List.of(f.a1()), service.selectSeats(second.sessionId(), new SelectSeatsRequest(List.of(f.a1())), f.second()).selectedSeatIds());
    }

    @Test
    void failedReplacementKeepsPreviousHoldAndCancelPersistsImmediateRelease() {
        Fixture f = fixture();
        var first = service.startSession(f.showtime(), f.first());
        var second = service.startSession(f.showtime(), f.second());
        service.selectSeats(first.sessionId(), new SelectSeatsRequest(List.of(f.a1())), f.first());
        service.selectSeats(second.sessionId(), new SelectSeatsRequest(List.of(f.a2())), f.second());
        assertThrows(ResponseStatusException.class, () -> service.selectSeats(first.sessionId(),
                new SelectSeatsRequest(List.of(f.a1(), f.a2())), f.first()));
        assertEquals(List.of(f.a1()), service.getSession(first.sessionId(), f.first()).selectedSeatIds());
        var checked = service.checkout(first.sessionId(), f.first());
        service.cancelSession(first.sessionId(), f.first());
        assertEquals(PaymentStatus.EXPIRED, orders.findById(checked.order().orderId()).orElseThrow().getPaymentStatus());
        assertEquals(List.of(f.a1(), f.a2()), service.selectSeats(second.sessionId(),
                new SelectSeatsRequest(List.of(f.a1(), f.a2())), f.second()).selectedSeatIds());
    }

    @Test
    void anonymousPhoneCanConfirmDemoPaymentExactlyOnceAndOwnerSeesTickets() throws Exception {
        Fixture f = fixture();
        UUID session = service.startSession(f.showtime(), f.first()).sessionId();
        service.selectSeats(session, new SelectSeatsRequest(List.of(f.a1(), f.a2())), f.first());
        PendingOrder order = service.checkout(session, f.first()).order();
        String endpoint = "/api/pay/demo/" + order.demoPaymentToken();
        mvc.perform(get("/pay/demo/" + order.demoPaymentToken())).andExpect(status().isOk())
                .andExpect(forwardedUrl("/demo-payment.html"));
        mvc.perform(get(endpoint)).andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("PENDING"))
                .andExpect(jsonPath("$.amount").value(180000));
        mvc.perform(post(endpoint)).andExpect(status().isForbidden());
        var results = race(() -> service.confirmDemoPayment(order.demoPaymentToken()),
                           () -> service.confirmDemoPayment(order.demoPaymentToken()));
        assertTrue(results.stream().allMatch(result -> result.status() == PaymentStatus.PAID));
        mvc.perform(post(endpoint).with(csrf())).andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("PAID"));
        assertEquals(1, payments.findAll().stream().filter(p -> p.getTransactionRef().equals("DEMO-" + order.orderCode())).count());
        assertEquals(2, service.getSession(session, f.first()).order().ticketCodes().size());
        assertTrue(holds.findByShowtimeIdAndStatus(f.showtime(), HoldStatus.HOLDING).isEmpty());
        assertNotEquals(session, service.startSession(f.showtime(), f.first()).sessionId());
        clock.advance(Duration.ofMinutes(10));
        service.expireShowtime(f.showtime());
        assertEquals(PaymentStatus.PAID, service.cancelSession(session, f.first()).order().paymentStatus());
    }

    @Test
    void expiredDemoPaymentCannotIssueTickets() throws Exception {
        Fixture f = fixture();
        UUID session = service.startSession(f.showtime(), f.first()).sessionId();
        service.selectSeats(session, new SelectSeatsRequest(List.of(f.a1())), f.first());
        PendingOrder order = service.checkout(session, f.first()).order();
        clock.advance(Duration.ofMinutes(5));
        String endpoint = "/api/pay/demo/" + order.demoPaymentToken();
        mvc.perform(get(endpoint)).andExpect(status().isOk()).andExpect(jsonPath("$.status").value("EXPIRED"));
        mvc.perform(post(endpoint).with(csrf())).andExpect(status().isGone());
        assertFalse(tickets.existsByShowtimeId(f.showtime()));
    }

    @Test
    void customerCheckoutStoresRecipientComboAndVoucherAndReturnsReservationsOnCancel() throws Exception {
        Fixture f = fixture();
        var cinema = auditoriums.findById(f.room()).orElseThrow().getCinema();
        var product = new com.example.bbcinema.model.fnb.Product();
        product.setSku("snack-" + UUID.randomUUID());
        product.setName("Bắp và nước");
        product.setCategory(ProductCategory.COMBO);
        product.setPrice(BigDecimal.valueOf(60000));
        product = products.save(product);
        var item = new com.example.bbcinema.model.fnb.CinemaInventory();
        item.setCinema(cinema);
        item.setProduct(product);
        item.setStockQuantity(2);
        Long inventoryId = inventory.save(item).getId();
        var promo = new com.example.bbcinema.model.fnb.Promotion();
        promo.setPromoCode("TEST-" + UUID.randomUUID());
        promo.setTitle("Mã thử");
        promo.setDiscountType("PERCENTAGE");
        promo.setDiscountValue(BigDecimal.TEN);
        promo.setStartDate(LocalDateTime.now(clock).minusHours(1));
        promo.setEndDate(LocalDateTime.now(clock).plusHours(1));
        promo.setUsageLimit(1);
        promo.setApprovalStatus(ApprovalStatus.APPROVED);
        promo = promotions.save(promo);

        UUID session = service.startSession(f.showtime(), f.first()).sessionId();
        service.selectSeats(session, new SelectSeatsRequest(List.of(f.a1())), f.first());
        var input = new CheckoutInput(new Recipient("Người nhận vé", f.first(), "0912345678"),
                new CartInput(Map.of(product.getId(), 1), promo.getPromoCode()));
        assertEquals(0, service.quote(session, f.first(), input.cart()).total().compareTo(BigDecimal.valueOf(135000)));
        var order = service.checkout(session, f.first(), input).order();
        assertEquals(0, order.finalAmount().compareTo(BigDecimal.valueOf(135000)));
        assertEquals(1, inventory.findById(inventoryId).orElseThrow().getStockQuantity());
        assertEquals(1, promotions.findById(promo.getId()).orElseThrow().getUsedCount());
        mvc.perform(get("/api/customer/orders").with(user(f.first()).roles("CUSTOMER")))
                .andExpect(status().isOk()).andExpect(jsonPath("$.items[0].contact.fullName").value("Người nhận vé"))
                .andExpect(jsonPath("$.items[0].products[0].quantity").value(1));
        mvc.perform(get("/api/customer/orders/" + order.orderCode()).with(user(f.second()).roles("CUSTOMER")))
                .andExpect(status().isNotFound());
        for (String role : List.of("ADMIN", "MANAGER", "STAFF")) {
            mvc.perform(post("/api/showtimes/" + f.showtime() + "/booking-sessions").with(user(f.second()).roles(role)).with(csrf()))
                    .andExpect(status().isForbidden());
        }
        service.cancelSession(session, f.first());
        service.cancelSession(session, f.first());
        assertEquals(2, inventory.findById(inventoryId).orElseThrow().getStockQuantity());
        assertEquals(0, promotions.findById(promo.getId()).orElseThrow().getUsedCount());
        mvc.perform(get("/api/customer/orders").param("status", "EXPIRED").with(user(f.first()).roles("CUSTOMER")))
                .andExpect(status().isOk()).andExpect(jsonPath("$.totalItems").value(1));

        UUID second = service.startSession(f.showtime(), f.first()).sessionId();
        service.selectSeats(second, new SelectSeatsRequest(List.of(f.a1())), f.first());
        var paidOrder = service.checkout(second, f.first(), input).order();
        assertEquals(0, service.confirmDemoPayment(paidOrder.demoPaymentToken()).amount().compareTo(BigDecimal.valueOf(135000)));
        mvc.perform(get("/api/customer/orders").param("status", "PAID").with(user(f.first()).roles("CUSTOMER")))
                .andExpect(status().isOk()).andExpect(jsonPath("$.items[0].ticketCodes.length()").value(1));
        mvc.perform(get("/api/customer/notifications").with(user(f.first()).roles("CUSTOMER")))
                .andExpect(status().isOk()).andExpect(jsonPath("$.items[0].read").value(false));
        mvc.perform(post("/api/customer/orders/" + paidOrder.orderCode() + "/email").with(user(f.first()).roles("CUSTOMER")).with(csrf()))
                .andExpect(status().isNoContent());
        assertEquals(1, inventory.findById(inventoryId).orElseThrow().getStockQuantity());
    }

    @Test
    void emailedOtpMustBeVerifiedBeforeResetAndBothSecretsAreSingleUse() throws Exception {
        Fixture f = fixture();
        prepareOtpMailer();
        String base = "/api/auth/password-reset";
        String email = mapper.writeValueAsString(Map.of("email", f.first()));
        mvc.perform(post(base).with(csrf()).contentType("application/json").content(email)).andExpect(status().isNoContent());
        mvc.perform(post(base).with(csrf()).contentType("application/json").content(email)).andExpect(status().isNoContent());
        String code = mailedOtp();
        var stored = users.findByEmailIgnoreCase(f.first()).orElseThrow();
        assertNotEquals(code, stored.getPasswordOtpHash());
        assertNull(stored.getPasswordResetHash());
        String input = mapper.writeValueAsString(Map.of("email", f.first(), "code", code));
        String verified = mvc.perform(post(base + "/verify").with(csrf()).contentType("application/json").content(input))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        String token = mapper.readTree(verified).path("token").asText();
        assertEquals(72, token.length());
        mvc.perform(post(base + "/verify").with(csrf()).contentType("application/json").content(input))
                .andExpect(status().isBadRequest());
        String body = mapper.writeValueAsString(Map.of("token", token, "next", "CustomerTestPassword123"));
        mvc.perform(post(base + "/confirm").with(csrf()).contentType("application/json").content(body))
                .andExpect(status().isNoContent());
        assertTrue(passwordEncoder.matches("CustomerTestPassword123", users.findByEmailIgnoreCase(f.first()).orElseThrow().getPasswordHash()));
        mvc.perform(post(base + "/confirm").with(csrf()).contentType("application/json").content(body))
                .andExpect(status().isBadRequest());
    }

    @Test
    void expiredAndExhaustedOtpCannotAuthorizePasswordReset() throws Exception {
        Fixture f = fixture();
        String base = "/api/auth/password-reset";
        prepareOtpMailer();
        String email = mapper.writeValueAsString(Map.of("email", f.first()));
        mvc.perform(post(base).with(csrf()).contentType("application/json").content(email)).andExpect(status().isNoContent());
        String code = mailedOtp();
        String wrongCode = code.equals("000000") ? "000001" : "000000";
        String wrong = mapper.writeValueAsString(Map.of("email", f.first(), "code", wrongCode));
        for (int i = 0; i < 5; i++) {
            mvc.perform(post(base + "/verify").with(csrf()).contentType("application/json").content(wrong))
                    .andExpect(status().isBadRequest());
        }
        String correct = mapper.writeValueAsString(Map.of("email", f.first(), "code", code));
        mvc.perform(post(base + "/verify").with(csrf()).contentType("application/json").content(correct))
                .andExpect(status().isBadRequest());
        assertEquals(5, users.findByEmailIgnoreCase(f.first()).orElseThrow().getPasswordOtpAttempts());

        clock.advance(Duration.ofMinutes(1));
        prepareOtpMailer();
        mvc.perform(post(base).with(csrf()).contentType("application/json").content(email)).andExpect(status().isNoContent());
        String fresh = mapper.writeValueAsString(Map.of("email", f.first(), "code", mailedOtp()));
        clock.advance(Duration.ofMinutes(10));
        mvc.perform(post(base + "/verify").with(csrf()).contentType("application/json").content(fresh))
                .andExpect(status().isBadRequest());
    }

    @Test
    void smtpFailureDoesNotPreventImmediateOtpRetry() throws Exception {
        Fixture f = fixture();
        prepareOtpMailer();
        org.mockito.Mockito.doThrow(new org.springframework.mail.MailSendException("test SMTP failure"))
                .doNothing().when(mailSender).send(org.mockito.ArgumentMatchers.any(jakarta.mail.internet.MimeMessage.class));
        String email = mapper.writeValueAsString(Map.of("email", f.first()));
        String base = "/api/auth/password-reset";
        mvc.perform(post(base).with(csrf()).contentType("application/json").content(email)).andExpect(status().isBadGateway());
        assertNull(users.findByEmailIgnoreCase(f.first()).orElseThrow().getPasswordOtpHash());
        mvc.perform(post(base).with(csrf()).contentType("application/json").content(email)).andExpect(status().isNoContent());
        assertNotNull(users.findByEmailIgnoreCase(f.first()).orElseThrow().getPasswordOtpHash());
    }

    private void prepareOtpMailer() {
        org.mockito.Mockito.reset(mailSender);
        org.mockito.Mockito.when(mailSender.createMimeMessage())
                .thenAnswer(invocation -> new jakarta.mail.internet.MimeMessage(jakarta.mail.Session.getInstance(new Properties())));
    }

    private String mailedOtp() throws Exception {
        var mail = org.mockito.ArgumentCaptor.forClass(jakarta.mail.internet.MimeMessage.class);
        org.mockito.Mockito.verify(mailSender).send(mail.capture());
        var message = mail.getValue();
        message.saveChanges();
        var mixed = (jakarta.mail.Multipart) message.getContent();
        var alternative = (jakarta.mail.Multipart) mixed.getBodyPart(0).getContent();
        String text = alternative.getBodyPart(0).getContent().toString();
        String html = alternative.getBodyPart(1).getContent().toString();
        var match = java.util.regex.Pattern.compile("[0-9]{6}").matcher(text);
        assertTrue(match.find());
        assertTrue(html.contains("BB CINEMA"));
        assertTrue(html.contains(match.group()));
        assertTrue(text.contains("10 phút") && html.contains("10 phút"));
        return match.group();
    }

    @Test
    void staffCounterCheckInComboAndHandoffUseAssignedCinemaAndSharedBooking() throws Exception {
        Fixture f = fixture();
        Fixture other = fixture();
        var cinema = auditoriums.findById(f.room()).orElseThrow().getCinema();
        var outside = auditoriums.findById(other.room()).orElseThrow().getCinema();
        User employee = employee("Staff", cinema);
        User coworker = employee("Staff", cinema);
        User outsider = employee("Staff", outside);
        User manager = employee("Manager", cinema);
        User otherManager = employee("Manager", outside);
        var now = LocalDateTime.now(clock);
        var shift = operations.assignShift(manager.getEmail(), employee.getId(), now.minusMinutes(30), now.plusHours(3));
        assertThrows(ResponseStatusException.class, () -> operations.assignShift(otherManager.getEmail(),
                employee.getId(), now, now.plusHours(1)));
        assertThrows(ResponseStatusException.class, () -> operations.assignShift(manager.getEmail(),
                employee.getId(), now, now.plusHours(1)));
        assertEquals(2, operations.screenings(employee.getEmail(), now.toLocalDate()).size());
        assertThrows(ResponseStatusException.class, () -> service.startSession(f.showtime(), outsider.getEmail()));

        var product = new com.example.bbcinema.model.fnb.Product();
        product.setSku("POS-" + UUID.randomUUID());
        product.setName("Combo test");
        product.setCategory(ProductCategory.COMBO);
        product.setPrice(BigDecimal.valueOf(50000));
        product = products.save(product);
        var item = new com.example.bbcinema.model.fnb.CinemaInventory();
        item.setCinema(cinema);
        item.setProduct(product);
        item.setStockQuantity(2);
        inventory.save(item);
        var cart = new CartInput(Map.of(product.getId(), 1), null);

        UUID online = service.startSession(f.showtime(), f.first()).sessionId();
        UUID counter = service.startSession(f.showtime(), employee.getEmail()).sessionId();
        assertEquals(List.of(200, 409), race(() -> trySelect(online, f.a1(), f.first()),
                () -> trySelect(counter, f.a1(), employee.getEmail())).stream().sorted().toList());
        service.cancelSession(online, f.first());
        service.selectSeats(counter, new SelectSeatsRequest(List.of(f.a1(), f.a2())), employee.getEmail());
        var quote = service.quote(counter, employee.getEmail(), cart);
        assertEquals(0, quote.total().compareTo(BigDecimal.valueOf(230000)));
        assertThrows(ResponseStatusException.class, () -> service.counterCheckout(counter, employee.getEmail(),
                null, cart, BigDecimal.ONE));
        var result = service.counterCheckout(counter, employee.getEmail(), null, cart, quote.total());
        var order = result.order();
        assertEquals(PaymentStatus.PAID, order.paymentStatus());
        assertEquals(2, order.ticketCodes().stream().distinct().count());
        assertEquals(order.orderId(), service.counterCheckout(counter, employee.getEmail(), null, cart, quote.total()).order().orderId());
        assertEquals(0, staffShifts.findById(shift.id()).orElseThrow().getTotalPosRevenue().compareTo(quote.total()));
        assertEquals(OrderChannel.POS_COUNTER, operations.order(employee.getEmail(), order.ticketCodes().get(0)).channel());
        assertThrows(ResponseStatusException.class, () -> operations.order(outsider.getEmail(), order.orderCode()));
        assertEquals("WRONG_CINEMA", operations.scan(outsider.getEmail(), order.ticketCodes().get(0), f.showtime(), false, false).status());
        assertEquals("WRONG_SHOWTIME", operations.scan(employee.getEmail(), order.ticketCodes().get(0), f.secondShowtime(), false, false).status());

        clock.advance(Duration.ofMinutes(30));
        String code = order.ticketCodes().get(0);
        var checked = race(() -> operations.scan(employee.getEmail(), code, f.showtime(), false, true),
                           () -> operations.scan(coworker.getEmail(), code, f.showtime(), false, true));
        assertEquals(List.of("CHECKED_IN", "USED"), checked.stream().map(com.example.bbcinema.service.StaffOperations.Scan::status).sorted().toList());
        assertEquals("VALID", operations.scan(employee.getEmail(), order.ticketCodes().get(1), f.showtime(), false, false).status());
        assertEquals(FnbStatus.SERVED, operations.deliver(employee.getEmail(), order.orderCode()).fnb());
        assertThrows(ResponseStatusException.class, () -> operations.deliver(coworker.getEmail(), order.orderCode()));
        operations.reprint(employee.getEmail(), order.orderCode(), false);
        assertTrue(audit.findAll().stream().anyMatch(log -> log.getAction().equals("REPRINT_TICKET") && log.getEntityId().equals(order.orderId())));
        var handoff = operations.handoff(employee.getEmail(), shift.id());
        assertEquals(1, handoff.counterOrders());
        assertEquals(0, handoff.combosPending());

        var issue = operations.report(employee.getEmail(), com.example.bbcinema.model.management.StaffIncident.Kind.SEAT,
                "Ghế cần kiểm tra", f.showtime(), order.orderCode());
        assertFalse(operations.incidents(manager.getEmail(), "MANAGER", true).isEmpty());
        assertThrows(ResponseStatusException.class, () -> operations.resolve(otherManager.getEmail(), issue.id(), "Không cùng rạp"));
        assertNotNull(operations.resolve(manager.getEmail(), issue.id(), "Đã kiểm tra").resolvedAt());

        mvc.perform(get("/api/staff/operations").with(user(employee.getEmail()).roles("STAFF")))
                .andExpect(status().isOk()).andExpect(jsonPath("$.cinemaId").value(cinema.getId()));
        mvc.perform(get("/api/staff/operations").with(user(manager.getEmail()).roles("MANAGER")))
                .andExpect(status().isForbidden());
    }

    @Test
    void customerGetsOnePngAndEmailAndStaffChecksInTheWholeOrder() throws Exception {
        Fixture f = fixture();
        var cinema = auditoriums.findById(f.room()).orElseThrow().getCinema();
        var employee = employee("Staff", cinema);
        UUID session = service.startSession(f.showtime(), f.first()).sessionId();
        service.selectSeats(session, new SelectSeatsRequest(List.of(f.a1(), f.a2())), f.first());
        var order = service.checkout(session, f.first()).order();
        service.confirmDemoPayment(order.demoPaymentToken());
        var codes = service.customerOrder(f.first(), order.orderCode()).admissionTickets();
        assertEquals(1, codes.size());
        assertEquals("A1, A2", codes.get(0).seat());
        assertEquals(order.orderCode(), codes.get(0).code());
        assertEquals("DEMO_ONLY", operations.scan(employee.getEmail(), order.orderCode(), f.showtime(), false, false).status());
        assertEquals("A1, A2", operations.scan(employee.getEmail(), order.orderCode(), f.showtime(), true, false).seat());
        assertEquals("CHECKED_IN", operations.scan(employee.getEmail(), order.orderCode(), f.showtime(), true, true).status());
        assertEquals("USED", operations.scan(employee.getEmail(), order.orderCode(), f.showtime(), true, true).status());

        String download = "/api/customer/orders/" + order.orderCode() + "/ticket.png";
        mvc.perform(get(download).with(user(f.second()).roles("CUSTOMER"))).andExpect(status().isNotFound());
        byte[] png = mvc.perform(get(download).with(user(f.first()).roles("CUSTOMER")))
                .andExpect(status().isOk()).andExpect(content().contentType("image/png"))
                .andExpect(header().string("Content-Disposition", org.hamcrest.Matchers.containsString(".png")))
                .andReturn().getResponse().getContentAsByteArray();
        var image = javax.imageio.ImageIO.read(new java.io.ByteArrayInputStream(png)).getSubimage(685, 143, 265, 265);
        var luminance = new com.google.zxing.RGBLuminanceSource(265, 265, image.getRGB(0, 0, 265, 265, null, 0, 265));
        assertEquals(order.orderCode(), new com.google.zxing.qrcode.QRCodeReader().decode(
                new com.google.zxing.BinaryBitmap(new com.google.zxing.common.HybridBinarizer(luminance))).getText());

        service.confirmDemoPayment(order.demoPaymentToken());
        var mail = org.mockito.ArgumentCaptor.forClass(jakarta.mail.internet.MimeMessage.class);
        org.mockito.Mockito.verify(mailSender).send(mail.capture());
        mail.getValue().saveChanges();
        assertEquals(f.first(), mail.getValue().getAllRecipients()[0].toString());
        var multipart = (jakarta.mail.Multipart) mail.getValue().getContent();
        var attachment = multipart.getBodyPart(1);
        assertEquals(order.orderCode() + ".png", attachment.getFileName());
        assertArrayEquals(png, attachment.getInputStream().readAllBytes());
    }

    private User employee(String name, Cinema cinema) {
        Role role = roles.findByRoleNameIgnoreCase(name).orElseGet(() -> {
            Role created = new Role();
            created.setRoleName(name);
            return roles.save(created);
        });
        User actor = new User();
        actor.setRole(role);
        actor.setAssignedCinema(cinema);
        actor.setEmail(UUID.randomUUID() + "@example.test");
        actor.setFullName(name + " test");
        actor.setPhone(UUID.randomUUID().toString().replace("-", "").substring(0, 18));
        actor.setPasswordHash("test-only");
        return users.save(actor);
    }

    @Test
    void managerCanOperateItsCinemaAndAdminReviewsScheduleProposals() throws Exception {
        Fixture f = fixture(), other = fixture();
        var cinema = auditoriums.findById(f.room()).orElseThrow().getCinema();
        var outside = auditoriums.findById(other.room()).orElseThrow().getCinema();
        var manager = employee("Manager", cinema);
        var otherManager = employee("Manager", outside);
        var staff = employee("Staff", cinema);
        var admin = employee("Admin", outside);
        String email = manager.getEmail();
        var now = LocalDateTime.now(clock);
        var date = now.toLocalDate();
        assertEquals(2, managerOps.overview(email, date).showtimes().size());
        assertEquals(1, managerOps.rooms(email).size());
        assertEquals(4, managerOps.seats(email, f.room()).size());
        assertThrows(ResponseStatusException.class, () -> managerOps.seats(email, other.room()));
        assertThrows(ResponseStatusException.class, () -> managerOps.setSeat(email, other.a1(), SeatStatus.BLOCKED, "Sai rạp"));
        assertThrows(ResponseStatusException.class, () -> managerOps.setRoom(email, f.room(), AuditoriumStatus.MAINTENANCE, "đang chiếu"));

        var shift = operations.assignShift(email, staff.getId(), now.minusMinutes(5), now.plusMinutes(45));
        var future = operations.assignShift(email, staff.getId(), now.plusHours(3), now.plusHours(5));
        assertEquals(now.plusHours(4), managerOps.moveShift(email, future.id(), now.plusHours(4), now.plusHours(6), "Bù ca").start());
        assertThrows(ResponseStatusException.class, () -> managerOps.moveShift(email, future.id(), now.plusMinutes(10), now.plusHours(2), "Trùng"));

        UUID counter = service.startSession(f.showtime(), staff.getEmail()).sessionId();
        service.selectSeats(counter, new SelectSeatsRequest(List.of(f.a1())), staff.getEmail());
        var impact = managerOps.setSeat(email, f.a1(), SeatStatus.BLOCKED, "Kiểm tra ghế");
        assertEquals("HELD", impact.get(0).state());
        var customer = service.startSession(f.showtime(), f.first());
        assertEquals(409, trySelect(customer.sessionId(), f.a1(), f.first()));
        var paid = service.counterCheckout(counter, staff.getEmail(), null, null, BigDecimal.valueOf(90000)).order();
        assertEquals("SOLD", managerOps.seatImpact(email, f.a1()).get(0).state());

        var product = new com.example.bbcinema.model.fnb.Product();
        product.setSku("MAN-" + UUID.randomUUID());
        product.setName("Bắp thử");
        product.setCategory(ProductCategory.COMBO);
        product.setPrice(BigDecimal.valueOf(60000));
        product = products.save(product);
        var item = new com.example.bbcinema.model.fnb.CinemaInventory();
        item.setCinema(cinema);
        item.setProduct(product);
        item.setStockQuantity(2);
        Long itemId = inventory.save(item).getId();
        managerOps.stock(email, itemId, 4, "AVAILABLE", "Nhập kho");
        assertThrows(ResponseStatusException.class, () -> managerOps.stock(otherManager.getEmail(), itemId, 4, "AVAILABLE", "Sai rạp"));

        service.selectSeats(customer.sessionId(), new SelectSeatsRequest(List.of(f.a2())), f.first());
        var demo = service.checkout(customer.sessionId(), f.first(),
                new CheckoutInput(new Recipient("Khách", f.first(), "0912345678"), new CartInput(Map.of(product.getId(), 1), null))).order();
        assertEquals(1, managerOps.inventory(email).get(0).reserved());
        service.confirmDemoPayment(demo.demoPaymentToken());
        assertEquals(0, managerOps.inventory(email).get(0).reserved());
        assertEquals(5, managerOps.inventory(email).get(0).available());
        assertEquals(1, managerOps.deliveries(email, false).size());
        operations.deliver(staff.getEmail(), demo.orderCode());
        assertEquals(1, managerOps.deliveries(email, true).size());

        clock.advance(Duration.ofMinutes(30));
        operations.scan(staff.getEmail(), paid.ticketCodes().get(0), f.showtime(), false, true);
        assertEquals(1, managerOps.checks(email, f.showtime(), paid.orderCode()).size());
        assertTrue(managerOps.checks(otherManager.getEmail(), null, paid.orderCode()).isEmpty());
        var report = managerOps.report(email, date, date, null, null, null, null);
        assertEquals(2, report.rows().size());
        assertEquals(0, report.cash().compareTo(BigDecimal.valueOf(90000)));
        assertEquals(0, report.simulated().compareTo(BigDecimal.valueOf(150000)));
        assertEquals(1, managerOps.report(email, date, date, shift.id(), null, null, OrderChannel.POS_COUNTER).rows().size());
        assertTrue(managerOps.reportOptions(email, date, date).shifts().stream().anyMatch(r -> r.id().equals(shift.id())));

        clock.advance(Duration.ofMinutes(20));
        assertThrows(ResponseStatusException.class, () -> managerOps.closeShift(email, shift.id(),
                BigDecimal.valueOf(10000), BigDecimal.valueOf(99000), ""));
        var closed = managerOps.closeShift(email, shift.id(), BigDecimal.valueOf(10000), BigDecimal.valueOf(99000), "Thiếu 1.000");
        assertEquals(0, closed.difference().compareTo(BigDecimal.valueOf(-1000)));
        assertThrows(ResponseStatusException.class, () -> managerOps.closeShift(email, shift.id(), BigDecimal.ZERO, BigDecimal.ZERO, "Lặp"));

        var proposal = managerOps.propose(email, f.secondShowtime(), now.plusHours(7), "Bố trí lại ca");
        assertTrue(managerOps.proposals(otherManager.getEmail(), false, null).isEmpty());
        assertThrows(ResponseStatusException.class, () -> managerOps.review(email, proposal.id(), true, "Không có quyền"));
        assertEquals(ApprovalStatus.DRAFT, managerOps.review(admin.getEmail(), proposal.id(), true, "Đồng ý").status());
        assertEquals(now.plusHours(4), showtimes.findById(f.secondShowtime()).orElseThrow().getStartTime());
        assertThrows(ResponseStatusException.class, () -> managerOps.finalizeProposal(otherManager.getEmail(), proposal.id(), true, "Ngoài rạp"));
        assertEquals(ApprovalStatus.APPROVED, managerOps.finalizeProposal(email, proposal.id(), true, "Đồng ý lịch mới").status());
        assertEquals(now.plusHours(7), showtimes.findById(f.secondShowtime()).orElseThrow().getStartTime());

        var auditDate = java.time.LocalDate.now(clock.getZone());
        assertFalse(managerOps.audit(email, auditDate, auditDate, "CLOSE_SHIFT").isEmpty());
        assertTrue(managerOps.audit(otherManager.getEmail(), auditDate, auditDate, "CLOSE_SHIFT").isEmpty());
        mvc.perform(get("/api/manager/management/report.csv").param("from", date.toString()).param("to", date.toString())
                .with(user(email).roles("MANAGER"))).andExpect(status().isOk())
                .andExpect(content().contentTypeCompatibleWith("text/csv"))
                .andExpect(content().string(org.hamcrest.Matchers.containsString(paid.orderCode())));
        mvc.perform(get("/api/admin/schedule-proposals").with(user(email).roles("MANAGER"))).andExpect(status().isForbidden());
        mvc.perform(get("/api/manager/management/overview").with(user(staff.getEmail()).roles("STAFF"))).andExpect(status().isForbidden());
    }

    @Test
    void catalogRequestsPublishOnlyAfterAssignedManagerApproves() throws Exception {
        Fixture f = fixture(), other = fixture();
        Cinema cinema = cinemas.findById(auditoriums.findById(f.room()).orElseThrow().getCinema().getId()).orElseThrow();
        Cinema foreignCinema = cinemas.findById(auditoriums.findById(other.room()).orElseThrow().getCinema().getId()).orElseThrow();
        User admin = employee("Admin", null);
        User manager = employee("Manager", cinema);
        User foreignManager = employee("Manager", foreignCinema);
        var adminSession = user(admin.getEmail()).roles("ADMIN");
        var managerSession = user(manager.getEmail()).roles("MANAGER");
        String managerPath = "/api/manager/catalog-approvals";
        String proposal = mvc.perform(post(managerPath).with(managerSession).with(csrf())
                .contentType("application/json").content(mapper.writeValueAsString(Map.of("kind", "ROOM", "proposal", "Thêm phòng 3"))))
                .andExpect(status().isCreated()).andExpect(jsonPath("$.status").value("DRAFT"))
                .andReturn().getResponse().getContentAsString();
        Long proposalId = mapper.readTree(proposal).path("id").asLong();
        String roomPath = "/api/cinemas/" + cinema.getId() + "/auditoriums";
        String approval = mapper.writeValueAsString(Map.of("approved", true, "note", "Đã kiểm tra"));
        mvc.perform(post(managerPath + "/" + proposalId + "/review").with(managerSession).with(csrf())
                .contentType("application/json").content(approval)).andExpect(status().isConflict());
        var before = auditoriums.count();
        mvc.perform(post(roomPath).param("proposalId", proposalId.toString()).with(adminSession).with(csrf())
                .contentType("application/json").content(mapper.writeValueAsString(Map.of(
                        "name", "Phòng 3", "totalRows", 8, "totalCols", 10, "status", "ACTIVE"))))
                .andExpect(status().isAccepted()).andExpect(jsonPath("$.status").value("PENDING_APPROVAL"))
                .andExpect(jsonPath("$.id").value(proposalId.intValue()));
        assertEquals(before, auditoriums.count());
        mvc.perform(get(managerPath).with(user(foreignManager.getEmail()).roles("MANAGER")))
                .andExpect(status().isOk()).andExpect(jsonPath("$").isEmpty());
        mvc.perform(post(managerPath + "/" + proposalId + "/review").with(user(foreignManager.getEmail()).roles("MANAGER"))
                .with(csrf()).contentType("application/json").content(approval)).andExpect(status().isNotFound());
        mvc.perform(post(managerPath + "/" + proposalId + "/review").with(managerSession).with(csrf())
                .contentType("application/json").content(approval)).andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("APPROVED")).andExpect(jsonPath("$.targetId").isNumber());
        mvc.perform(post(managerPath + "/" + proposalId + "/review").with(managerSession).with(csrf())
                .contentType("application/json").content(approval)).andExpect(status().isConflict());
        assertEquals(before + 1, auditoriums.count());
    }

    @Test
    void movieAndShowtimeStayOutOfCatalogUntilApprovalAndShowtimeOpensForSale() throws Exception {
        Fixture f = fixture();
        Long cinemaId = auditoriums.findById(f.room()).orElseThrow().getCinema().getId();
        User admin = employee("Admin", null);
        User manager = employee("Manager", cinemas.findById(cinemaId).orElseThrow());
        var adminSession = user(admin.getEmail()).roles("ADMIN");
        var managerSession = user(manager.getEmail()).roles("MANAGER");
        var genre = new com.example.bbcinema.model.movie.Genre();
        genre.setGenreName("Workflow " + UUID.randomUUID().toString().substring(0, 10));
        Integer genreId = genreRepository.save(genre).getId();
        String title = "Phim kiểm thử " + UUID.randomUUID().toString().substring(0, 10);
        String movieBody = mapper.writeValueAsString(Map.of("title", title, "durationMinutes", 105,
                "ageRating", "P", "status", "NOW_SHOWING", "genreIds", List.of(genreId)));
        long beforeMovies = movies.count();
        String movieQueued = mvc.perform(post("/api/admin/movies").param("cinemaId", cinemaId.toString())
                .with(adminSession).with(csrf()).contentType("application/json").content(movieBody))
                .andExpect(status().isAccepted()).andReturn().getResponse().getContentAsString();
        assertEquals(beforeMovies, movies.count());
        String approve = mapper.writeValueAsString(Map.of("approved", true, "note", "Đã kiểm tra nội dung"));
        var path = "/api/manager/catalog-approvals/";
        long movieRequest = mapper.readTree(movieQueued).path("id").asLong();
        String approvedMovie = mvc.perform(post(path + movieRequest + "/review").with(managerSession).with(csrf())
                .contentType("application/json").content(approve)).andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        Long movieId = mapper.readTree(approvedMovie).path("targetId").asLong();
        assertEquals(title, movies.findById(movieId).orElseThrow().getTitle());
        var seatType = seats.findById(f.a1()).orElseThrow().getSeatType().getId();
        String showtimeBody = mapper.writeValueAsString(Map.of("movieId", movieId, "cinemaId", cinemaId,
                "auditoriumId", f.room(), "startTime", LocalDateTime.now(clock).plusHours(10).toString(),
                "basePrice", 90000, "prices", List.of(Map.of("seatTypeId", seatType, "price", 90000))));
        long beforeShowtimes = showtimes.count();
        var occupied = showtimes.findById(f.showtime()).orElseThrow();
        var tooSoon = occupied.getEndTime().plusMinutes(14);
        String slot = mapper.writeValueAsString(Map.of("kind", "SHOWTIME", "proposal", "Thêm suất",
                "slot", Map.of("movieId", movieId, "auditoriumId", f.room(), "startTime", tooSoon.toString())));
        mvc.perform(post("/api/manager/catalog-approvals").with(managerSession).with(csrf())
                .contentType("application/json").content(slot)).andExpect(status().isConflict());
        String conflicting = showtimeBody.replace(LocalDateTime.now(clock).plusHours(10).toString(), tooSoon.toString());
        mvc.perform(post("/api/admin/showtimes").with(adminSession).with(csrf())
                .contentType("application/json").content(conflicting)).andExpect(status().isConflict());
        var existing = showtimes.findById(f.secondShowtime()).orElseThrow();
        assertThrows(ResponseStatusException.class, () -> managerOps.propose(manager.getEmail(), existing.getId(), tooSoon, "Đổi giờ"));
        String showtimeQueued = mvc.perform(post("/api/admin/showtimes").with(adminSession).with(csrf())
                .contentType("application/json").content(showtimeBody)).andExpect(status().isAccepted())
                .andReturn().getResponse().getContentAsString();
        assertEquals(beforeShowtimes, showtimes.count());
        long showtimeRequest = mapper.readTree(showtimeQueued).path("id").asLong();
        var foreignRoom = auditoriums.findById(fixture().room()).orElseThrow();
        var foreignManager = user(employee("Manager", foreignRoom.getCinema()).getEmail()).roles("MANAGER");
        mvc.perform(get("/api/manager/catalog-approvals").with(foreignManager))
                .andExpect(status().isOk()).andExpect(jsonPath("$").isEmpty());
        mvc.perform(get("/api/manager/catalog-approvals").with(managerSession))
                .andExpect(status().isOk()).andExpect(jsonPath("$[0].screening.movieTitle").value(title))
                .andExpect(jsonPath("$[0].screening.roomName").isString())
                .andExpect(jsonPath("$[0].screening.readyTime").isString());
        mvc.perform(post(path + showtimeRequest + "/review").with(foreignManager).with(csrf())
                .contentType("application/json").content(approve)).andExpect(status().isNotFound());
        mvc.perform(get("/api/auditoriums/" + foreignRoom.getId() + "/seat-map").with(managerSession))
                .andExpect(status().isForbidden());
        mvc.perform(get("/manager-catalog-approvals.html").with(managerSession))
                .andExpect(status().is3xxRedirection()).andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrl("/manager/operations#approvals"));
        String approvedShowtime = mvc.perform(post(path + showtimeRequest + "/review").with(managerSession).with(csrf())
                .contentType("application/json").content(approve)).andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        Long showtimeId = mapper.readTree(approvedShowtime).path("targetId").asLong();
        assertEquals(ShowtimeStatus.OPEN_FOR_SALE, showtimes.findById(showtimeId).orElseThrow().getStatus());
    }

    @Test
    void onlyFutureOpenShowtimesInSelectedCinemaEnableTicketActions() {
        Fixture first = fixture(), second = fixture();
        var show = showtimes.findById(first.showtime()).orElseThrow();
        var other = showtimes.findById(second.showtime()).orElseThrow();
        Long cinemaId = auditoriums.findById(first.room()).orElseThrow().getCinema().getId();
        Long movieId = show.getMovie().getId();
        var now = LocalDateTime.now(clock);
        assertEquals(List.of(movieId), showtimes.findOnSaleMovieIds(cinemaId, now));
        assertEquals(List.of(other.getMovie().getId()),
                showtimes.findOnSaleMovieIds(auditoriums.findById(second.room()).orElseThrow().getCinema().getId(), now));

        var later = showtimes.findById(first.secondShowtime()).orElseThrow();
        later.setStatus(ShowtimeStatus.SCHEDULED);
        showtimes.save(later);
        assertTrue(showtimes.findOnSaleMovieIds(cinemaId, now.plusHours(2)).isEmpty());
    }

    @Test
    void customerCanHoldConsecutiveSeatsInMultipleRows() {
        Fixture f = fixture();
        var room = auditoriums.findById(f.room()).orElseThrow();
        room.setTotalRows(2);
        auditoriums.save(room);
        var type = seats.findById(f.a1()).orElseThrow().getSeatType();
        var rowB = new ArrayList<Long>();
        for (int x = 0; x < 3; x++) {
            Seat seat = new Seat();
            seat.setAuditorium(room);
            seat.setSeatType(type);
            seat.setRowLabel("B");
            seat.setColNumber(x + 1);
            seat.setGridX(x);
            seat.setGridY(1);
            seat.setWidthUnits(1);
            rowB.add(seats.save(seat).getId());
        }

        var session = service.startSession(f.showtime(), f.first()).sessionId();
        assertEquals(List.of(f.a1()),
                service.selectSeats(session, new SelectSeatsRequest(List.of(f.a1())), f.first()).selectedSeatIds());
        var singleInSecondRow = assertThrows(ResponseStatusException.class, () -> service.selectSeats(
                session, new SelectSeatsRequest(List.of(f.a1(), f.a2(), rowB.get(0))), f.first()));
        assertEquals(400, singleInSecondRow.getStatusCode().value());
        var gapInSecondRow = assertThrows(ResponseStatusException.class, () -> service.selectSeats(
                session, new SelectSeatsRequest(List.of(f.a1(), f.a2(), rowB.get(0), rowB.get(2))), f.first()));
        assertEquals(400, gapInSecondRow.getStatusCode().value());

        var expected = List.of(f.a1(), f.a2(), rowB.get(0), rowB.get(1));
        assertEquals(expected, service.selectSeats(session, new SelectSeatsRequest(expected), f.first()).selectedSeatIds());
    }

    private int trySelect(UUID session, Long seat, String email) {
        try { service.selectSeats(session, new SelectSeatsRequest(List.of(seat)), email); return 200; }
        catch (ResponseStatusException ex) { return ex.getStatusCode().value(); }
    }

    private <T> List<T> race(Supplier<T> first, Supplier<T> second) throws Exception {
        ExecutorService executor = Executors.newFixedThreadPool(2);
        CountDownLatch ready = new CountDownLatch(2), start = new CountDownLatch(1);
        try {
            List<Future<T>> futures = new ArrayList<>();
            for (Supplier<T> action : List.of(first, second)) futures.add(executor.submit(() -> {
                ready.countDown();
                if (!start.await(10, TimeUnit.SECONDS)) throw new IllegalStateException("Start barrier timeout");
                return action.get();
            }));
            assertTrue(ready.await(10, TimeUnit.SECONDS));
            start.countDown();
            return List.of(futures.get(0).get(15, TimeUnit.SECONDS), futures.get(1).get(15, TimeUnit.SECONDS));
        } finally { executor.shutdownNow(); }
    }

    private Fixture fixture() {
        String suffix = UUID.randomUUID().toString().replace("-", "").substring(0, 10);
        Role role = roles.findByRoleName("Customer").orElseGet(() -> {
            Role r = new Role(); r.setRoleName("Customer"); return roles.save(r);
        });
        String first = suffix + "a@example.com", second = suffix + "b@example.com";
        for (String email : List.of(first, second)) {
            User u = new User(); u.setEmail(email); u.setFullName("Booking test"); u.setPasswordHash("test-only");
            u.setPhone(UUID.randomUUID().toString().replace("-", "").substring(0, 18)); u.setRole(role); users.save(u);
        }
        Province province = new Province(); province.setProvinceName("Booking " + suffix); province.setCode(suffix); province = provinces.save(province);
        Cinema cinema = new Cinema(); cinema.setProvince(province); cinema.setCinemaName("Booking " + suffix); cinema.setAddress("Test"); cinema = cinemas.save(cinema);
        Auditorium room = new Auditorium(); room.setCinema(cinema); room.setName("Room"); room.setTotalRows(1); room.setTotalCols(5); room = auditoriums.save(room);
        SeatType type = new SeatType(); type.setTypeName("Booking " + suffix); type = types.save(type);
        List<Seat> layout = new ArrayList<>();
        for (int col = 0; col < 5; col++) {
            Seat seat = new Seat(); seat.setAuditorium(room); seat.setSeatType(type); seat.setRowLabel("A"); seat.setColNumber(col + 1);
            seat.setGridX(col); seat.setGridY(0); seat.setWidthUnits(1);
            if (col == 3) seat.setStatus(SeatStatus.AISLE);
            layout.add(seats.save(seat));
        }
        Movie movie = new Movie(); movie.setTitle("Booking " + suffix); movie.setDurationMinutes(120); movie.setAgeRating("P");
        movie.setStatus(MovieStatus.NOW_SHOWING); movie = movies.save(movie);
        List<Showtime> shows = new ArrayList<>();
        for (int hour : List.of(1, 4)) {
            Showtime s = new Showtime(); s.setMovie(movie); s.setAuditorium(room); s.setStartTime(LocalDateTime.now(clock).plusHours(hour));
            s.setEndTime(s.getStartTime().plusHours(2)); s.setBasePrice(new BigDecimal("90000")); s.setStatus(ShowtimeStatus.OPEN_FOR_SALE); s = showtimes.save(s);
            ShowtimePrice price = new ShowtimePrice(); price.setShowtime(s); price.setSeatType(type); price.setPrice(new BigDecimal("90000")); prices.save(price);
            shows.add(s);
        }
        return new Fixture(shows.get(0).getId(), shows.get(1).getId(), room.getId(), layout.get(0).getId(), layout.get(1).getId(), first, second, 4);
    }

    private static Properties databaseProperties() {
        Properties application = new Properties();
        try (var input = BookingDatabaseTest.class.getResourceAsStream("/application.properties")) {
            if (input == null) throw new IllegalStateException("Missing database configuration");
            application.load(input);
        } catch (IOException ex) { throw new IllegalStateException(ex); }
        Properties result = new Properties();
        result.setProperty("url", System.getenv().getOrDefault("BBCINEMA_TEST_DB_URL", application.getProperty("spring.datasource.url")));
        result.setProperty("username", System.getenv().getOrDefault("BBCINEMA_TEST_DB_USER", application.getProperty("spring.datasource.username")));
        result.setProperty("password", System.getenv().getOrDefault("BBCINEMA_TEST_DB_PASSWORD", application.getProperty("spring.datasource.password")));
        return result;
    }

    private record Fixture(Long showtime, Long secondShowtime, Long room, Long a1, Long a2, String first, String second, int physicalSeats) {}
}
