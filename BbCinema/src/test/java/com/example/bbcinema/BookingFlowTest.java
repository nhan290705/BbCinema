package com.example.bbcinema;

import com.example.bbcinema.dto.BookingDtos.*;
import com.example.bbcinema.enums.*;
import com.example.bbcinema.model.booking.*;
import com.example.bbcinema.model.cinema.*;
import com.example.bbcinema.model.movie.*;
import com.example.bbcinema.model.user.User;
import com.example.bbcinema.repository.*;
import com.example.bbcinema.service.BookingService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.web.server.ResponseStatusException;

import java.math.BigDecimal;
import java.time.*;
import java.util.*;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class BookingFlowTest {
    private final BookingSessionRepository sessions = mock(BookingSessionRepository.class);
    private final ShowtimeRepository showtimes = mock(ShowtimeRepository.class);
    private final AuditoriumRepository auditoriums = mock(AuditoriumRepository.class);
    private final SeatRepository seats = mock(SeatRepository.class);
    private final SeatHoldRepository holds = mock(SeatHoldRepository.class);
    private final TicketRepository tickets = mock(TicketRepository.class);
    private final ShowtimePriceRepository prices = mock(ShowtimePriceRepository.class);
    private final UserRepository users = mock(UserRepository.class);
    private final OrderRepository orders = mock(OrderRepository.class);
    private final MutableClock clock = new MutableClock();
    private final Map<UUID, BookingSession> storedSessions = new LinkedHashMap<>();
    private final List<SeatHold> storedHolds = new ArrayList<>();
    private final List<Order> storedOrders = new ArrayList<>();
    private final Set<Long> bookedIds = new HashSet<>();
    private BookingService service;
    private Showtime showtime;
    private List<Seat> layout;

    @BeforeEach
    void setup() {
        Cinema cinema = new Cinema(); cinema.setId(1L); cinema.setCinemaName("Rạp 1");
        Auditorium room = new Auditorium(); room.setId(2L); room.setCinema(cinema); room.setName("Phòng 1");
        room.setTotalRows(2); room.setTotalCols(8);
        Movie movie = new Movie(); movie.setId(3L); movie.setTitle("Phim 1"); movie.setStatus(MovieStatus.NOW_SHOWING);
        showtime = new Showtime(); showtime.setId(30L); showtime.setAuditorium(room); showtime.setMovie(movie);
        showtime.setStartTime(LocalDateTime.now(clock).plusHours(1)); showtime.setEndTime(showtime.getStartTime().plusHours(2));
        showtime.setStatus(ShowtimeStatus.OPEN_FOR_SALE);
        SeatType standard = new SeatType(); standard.setId(1); standard.setTypeName("STANDARD");
        SeatType couple = new SeatType(); couple.setId(2); couple.setTypeName("COUPLE"); couple.setSeatSpan(2);
        couple.setDefaultSurcharge(new BigDecimal("50000"));
        layout = new ArrayList<>(List.of(seat(10, standard, "A", 1, 0, 0, 1, SeatStatus.AVAILABLE),
                seat(11, standard, "A", 2, 1, 0, 1, SeatStatus.AVAILABLE),
                seat(12, couple, "A", 3, 2, 0, 2, SeatStatus.AVAILABLE),
                seat(13, standard, "A", 4, 4, 0, 1, SeatStatus.AVAILABLE),
                seat(14, standard, "A", 5, 5, 0, 1, SeatStatus.AISLE),
                seat(15, standard, "A", 6, 6, 0, 1, SeatStatus.AVAILABLE),
                seat(20, standard, "B", 1, 0, 1, 1, SeatStatus.AVAILABLE),
                seat(21, standard, "B", 2, 1, 1, 1, SeatStatus.BROKEN),
                seat(22, standard, "B", 3, 2, 1, 1, SeatStatus.BLOCKED)));
        layout.forEach(s -> s.setAuditorium(room));
        when(showtimes.findById(30L)).thenReturn(Optional.of(showtime));
        when(showtimes.findByIdForUpdate(30L)).thenReturn(Optional.of(showtime));
        when(showtimes.findAuditoriumIdById(30L)).thenReturn(Optional.of(2L));
        when(auditoriums.findByIdForUpdate(2L)).thenReturn(Optional.of(room));
        when(seats.findByAuditoriumIdOrderByGridYAscGridXAsc(2L)).thenAnswer(inv -> layout);
        when(tickets.findBookedSeatIds(30L)).thenAnswer(inv -> new ArrayList<>(bookedIds));
        when(prices.findByShowtimeIdOrderBySeatTypeIdAsc(30L)).thenReturn(List.of(price(standard, "90000"), price(couple, "150000")));
        for (long id = 1; id <= 2; id++) {
            User user = new User(); user.setId(id); user.setFullName("Khách kiểm thử"); user.setEmail("user" + id + "@test.vn");
            when(users.findByEmailIgnoreCase(user.getEmail())).thenReturn(Optional.of(user));
        }
        when(sessions.save(any(BookingSession.class))).thenAnswer(inv -> {
            BookingSession s = inv.getArgument(0); s.setId(UUID.randomUUID()); storedSessions.put(s.getId(), s); return s;
        });
        when(sessions.findById(any(UUID.class))).thenAnswer(inv -> Optional.ofNullable(storedSessions.get(inv.getArgument(0))));
        when(sessions.findOwnedShowtimeId(any(UUID.class), anyLong())).thenAnswer(inv -> {
            BookingSession s = storedSessions.get(inv.getArgument(0));
            return s != null && s.getUser().getId().equals(inv.getArgument(1)) ? Optional.of(30L) : Optional.empty();
        });
        when(sessions.findByShowtimeIdAndStatusIn(eq(30L), anyCollection())).thenAnswer(inv -> storedSessions.values().stream()
                .filter(s -> BookingService.LIVE_STATUSES.contains(s.getStatus())).toList());
        when(sessions.findFirstByShowtimeIdAndUserIdAndStatusInOrderByStartedAtDesc(eq(30L), anyLong(), anyCollection()))
                .thenAnswer(inv -> storedSessions.values().stream().filter(s -> s.getUser().getId().equals(inv.getArgument(1))
                        && BookingService.LIVE_STATUSES.contains(s.getStatus())).findFirst());
        when(holds.findByShowtimeIdAndStatus(30L, HoldStatus.HOLDING)).thenAnswer(inv -> storedHolds.stream()
                .filter(h -> h.getStatus() == HoldStatus.HOLDING).toList());
        when(holds.save(any(SeatHold.class))).thenAnswer(inv -> {
            SeatHold h = inv.getArgument(0); h.setId((long) storedHolds.size() + 1); storedHolds.add(h); return h;
        });
        when(orders.save(any(Order.class))).thenAnswer(inv -> {
            Order o = inv.getArgument(0); o.setId((long) storedOrders.size() + 1); storedOrders.add(o); return o;
        });
        service = new BookingService(sessions, showtimes, auditoriums, seats, holds, tickets, prices, users, orders, clock, mock(PaymentRepository.class),
                mock(com.example.bbcinema.service.CustomerCart.class), mock(com.example.bbcinema.service.CustomerMessages.class), mock(com.example.bbcinema.service.LoyaltyService.class));
    }

    @Test
    void mapExposesCoordinatesAislesCouplesAndAvailabilityPerShowtime() {
        bookedIds.add(11L);
        var map = service.getSeatMap(30L, "user1@test.vn");
        assertEquals(9, map.seats().size());
        assertEquals(Availability.BOOKED, view(map, 11).availability());
        assertEquals(Availability.AISLE, view(map, 14).availability());
        assertEquals(Availability.UNAVAILABLE, view(map, 21).availability());
        assertEquals(Availability.UNAVAILABLE, view(map, 22).availability());
        assertEquals(2, view(map, 12).widthUnits());
        assertEquals(2, view(map, 12).seatSpan());
        assertEquals(new BigDecimal("150000"), view(map, 12).price());
        assertEquals(ZoneOffset.ofHours(7), map.serverTime().getOffset());
        assertTrue(storedSessions.isEmpty(), "Reading the map does not start the countdown");
    }

    @Test
    void reloadAndReselectDoNotResetEitherCountdownAndOtherUsersSeeHeldSeats() {
        var start = start(1);
        assertEquals(600, start.sessionRemainingSeconds());
        var held = select(start, 10L, 11L);
        assertEquals(300, held.holdRemainingSeconds());
        assertEquals(Availability.HELD_BY_YOU, view(held.seatMap(), 10).availability());
        assertEquals(Availability.HELD, view(service.getSeatMap(30L, "user2@test.vn"), 10).availability());
        clock.advance(Duration.ofMinutes(1));
        var reopen = start(1);
        assertEquals(start.sessionId(), reopen.sessionId());
        assertEquals(540, reopen.sessionRemainingSeconds());
        var replaced = select(start, 11L, 12L);
        assertEquals(240, replaced.holdRemainingSeconds());
        assertEquals(held.holdExpiresAt(), replaced.holdExpiresAt());
        assertEquals(Availability.AVAILABLE, view(replaced.seatMap(), 10).availability());
        assertEquals(3, replaced.occupantCount());
        assertEquals(new BigDecimal("240000"), replaced.ticketSubtotal(), "Couple seat has one final price");
        var unchanged = select(start, 11L, 12L);
        assertEquals(3, storedHolds.size(), "Retries keep existing holds instead of creating duplicates");
        assertEquals(replaced.holdExpiresAt(), unchanged.holdExpiresAt());
    }

    static Stream<List<Long>> nonAdjacent() {
        return Stream.of(List.of(10L, 12L), List.of(13L, 15L), List.of(10L, 20L), List.of(12L, 15L));
    }

    @ParameterizedTest @MethodSource("nonAdjacent")
    void selectionMustBePhysicallyAdjacentInOneRow(List<Long> ids) {
        var s = start(1);
        assertStatus(400, () -> service.selectSeats(s.sessionId(), new SelectSeatsRequest(ids), "user1@test.vn"));
        assertTrue(storedHolds.isEmpty());
    }

    @Test
    void adjacentCoupleSeatsUseTheirPhysicalWidthAndRequestOrderDoesNotMatter() {
        var result = select(start(1), 13L, 12L, 11L);
        assertEquals(List.of(11L, 12L, 13L), result.selectedSeatIds());
        assertEquals(4, result.occupantCount());
        assertEquals(new BigDecimal("330000"), result.ticketSubtotal());
    }

    @Test
    void duplicatesForeignRoomAislesBrokenBlockedBookedAndOtherHoldsAreRejected() {
        var first = start(1);
        assertStatus(400, () -> select(first, 10L, 10L));
        assertStatus(400, () -> select(first, 999L));
        for (long id : List.of(14L, 21L, 22L)) assertStatus(409, () -> select(first, id));
        bookedIds.add(20L);
        assertStatus(409, () -> select(first, 20L));
        var second = start(2);
        service.selectSeats(second.sessionId(), new SelectSeatsRequest(List.of(12L)), "user2@test.vn");
        select(first, 10L);
        assertStatus(409, () -> select(first, 11L, 12L));
        assertEquals(List.of(10L), service.getSession(first.sessionId(), "user1@test.vn").selectedSeatIds(),
                "An invalid replacement preserves the previous selection");
    }

    @Test
    void expiredHoldIsImmediatelyAvailableAndAnotherCustomerCanTakeItAtExactlyFiveMinutes() {
        var first = start(1);
        select(first, 10L);
        clock.advance(Duration.ofMinutes(5));
        assertEquals(Availability.AVAILABLE, view(service.getSeatMap(30L, "user2@test.vn"), 10).availability());
        var second = start(2);
        var held = service.selectSeats(second.sessionId(), new SelectSeatsRequest(List.of(10L)), "user2@test.vn");
        assertEquals(List.of(10L), held.selectedSeatIds());
        var expired = service.getSession(first.sessionId(), "user1@test.vn");
        assertEquals(BookingSessionStatus.ACTIVE, expired.status());
        assertEquals(300, expired.sessionRemainingSeconds());
        assertTrue(expired.selectedSeatIds().isEmpty());
        assertStatus(410, () -> service.checkout(first.sessionId(), "user1@test.vn"));
    }

    @Test
    void tenMinuteDeadlineCapsLateHoldsAndExpiredMutationsCannotReviveTheSession() {
        var s = start(1);
        clock.advance(Duration.ofMinutes(8));
        var held = select(s, 10L);
        assertEquals(120, held.holdRemainingSeconds());
        assertEquals(s.sessionExpiresAt(), held.holdExpiresAt());
        clock.advance(Duration.ofMinutes(2));
        assertStatus(410, () -> select(s, 10L));
        var expired = service.getSession(s.sessionId(), "user1@test.vn");
        assertEquals(BookingSessionStatus.EXPIRED, expired.status());
        assertEquals(0, expired.sessionRemainingSeconds());
        assertTrue(expired.selectedSeatIds().isEmpty());
        assertNotEquals(s.sessionId(), start(1).sessionId());
    }

    @Test
    void pendingOrderIsIdempotentDoesNotExtendHoldAndExpiresWithoutIssuingTickets() {
        var s = start(1);
        var held = select(s, 11L, 12L);
        clock.advance(Duration.ofMinutes(2));
        var checkout = service.checkout(s.sessionId(), "user1@test.vn");
        assertEquals(BookingSessionStatus.CHECKOUT, checkout.status());
        assertEquals(PaymentStatus.PENDING, checkout.order().paymentStatus());
        assertEquals(new BigDecimal("240000"), checkout.order().finalAmount());
        assertEquals(held.holdExpiresAt(), checkout.order().expiresAt());
        assertEquals(checkout.order().orderId(), service.checkout(s.sessionId(), "user1@test.vn").order().orderId());
        assertEquals(1, storedOrders.size());
        assertStatus(409, () -> select(s, 10L));
        verify(tickets, never()).save(any());
        clock.advance(Duration.ofMinutes(3));
        service.expireShowtime(30L);
        var expired = service.getSession(s.sessionId(), "user1@test.vn");
        assertEquals(BookingSessionStatus.EXPIRED, expired.status());
        assertEquals(PaymentStatus.EXPIRED, expired.order().paymentStatus());
        assertTrue(expired.selectedSeatIds().isEmpty());
    }

    @Test
    void ownershipCancellationAndExplicitReleaseAreEnforced() {
        var s = start(1);
        select(s, 10L);
        assertStatus(404, () -> service.getSession(s.sessionId(), "user2@test.vn"));
        assertStatus(404, () -> service.cancelSession(s.sessionId(), "user2@test.vn"));
        service.releaseSeats(s.sessionId(), "user1@test.vn");
        assertEquals(Availability.AVAILABLE, view(service.getSeatMap(30L, "user2@test.vn"), 10).availability());
        assertEquals(s.sessionExpiresAt(), service.getSession(s.sessionId(), "user1@test.vn").sessionExpiresAt());
        select(s, 10L);
        service.checkout(s.sessionId(), "user1@test.vn");
        var cancelled = service.cancelSession(s.sessionId(), "user1@test.vn");
        assertEquals(BookingSessionStatus.CANCELLED, cancelled.status());
        assertEquals(PaymentStatus.EXPIRED, cancelled.order().paymentStatus());
        assertTrue(service.cancelSession(s.sessionId(), "user1@test.vn").selectedSeatIds().isEmpty());
    }

    @Test
    void showtimeStartCapsCountdown() {
        showtime.setStartTime(LocalDateTime.now(clock).plusMinutes(3));
        var s = start(1);
        assertEquals(180, s.sessionRemainingSeconds());
        assertEquals(180, select(s, 10L).holdRemainingSeconds());
        clock.advance(Duration.ofMinutes(3));
        assertStatus(409, () -> start(2));
        assertStatus(410, () -> select(s, 10L));
    }

    @Test
    void inactiveResourcesUnpricedSeatsAndNonSellingShowsCannotBeSelected() {
        showtime.setStatus(ShowtimeStatus.SCHEDULED);
        assertStatus(409, () -> start(1));
        showtime.setStatus(ShowtimeStatus.OPEN_FOR_SALE);
        showtime.getAuditorium().setStatus(AuditoriumStatus.MAINTENANCE);
        assertStatus(409, () -> start(1));
        showtime.getAuditorium().setStatus(AuditoriumStatus.ACTIVE);
        showtime.getMovie().setStatus(MovieStatus.HIDDEN);
        assertStatus(409, () -> start(1));
        showtime.getMovie().setStatus(MovieStatus.NOW_SHOWING);
        var s = start(1);
        when(prices.findByShowtimeIdOrderBySeatTypeIdAsc(30L)).thenReturn(List.of());
        assertStatus(409, () -> select(s, 10L));
        assertEquals(Availability.UNAVAILABLE, view(service.getSeatMap(30L, "user1@test.vn"), 10).availability());
    }

    private SessionResponse start(int user) { return service.startSession(30L, "user" + user + "@test.vn"); }
    private SessionResponse select(SessionResponse s, Long... ids) {
        return service.selectSeats(s.sessionId(), new SelectSeatsRequest(Arrays.asList(ids)), "user1@test.vn");
    }
    private SeatView view(SeatMapResponse map, long id) { return map.seats().stream().filter(s -> s.seatId() == id).findFirst().orElseThrow(); }
    private void assertStatus(int status, Runnable action) {
        assertEquals(status, assertThrows(ResponseStatusException.class, action::run).getStatusCode().value());
    }
    private Seat seat(long id, SeatType type, String row, int col, int x, int y, int width, SeatStatus status) {
        Seat s = new Seat(); s.setId(id); s.setSeatType(type); s.setRowLabel(row); s.setColNumber(col);
        s.setGridX(x); s.setGridY(y); s.setWidthUnits(width); s.setStatus(status); return s;
    }
    private ShowtimePrice price(SeatType type, String value) {
        ShowtimePrice p = new ShowtimePrice(); p.setSeatType(type); p.setShowtime(showtime); p.setPrice(new BigDecimal(value)); return p;
    }

    static class MutableClock extends Clock {
        private volatile Instant value = Instant.parse("2030-01-01T00:00:00Z");
        void advance(Duration duration) { value = value.plus(duration); }
        void reset() { value = Instant.parse("2030-01-01T00:00:00Z"); }
        @Override public ZoneId getZone() { return ZoneId.of("Asia/Ho_Chi_Minh"); }
        @Override public Clock withZone(ZoneId zone) { return Clock.fixed(value, zone); }
        @Override public Instant instant() { return value; }
    }
}
