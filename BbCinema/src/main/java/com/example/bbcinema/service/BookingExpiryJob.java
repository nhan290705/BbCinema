package com.example.bbcinema.service;

import com.example.bbcinema.repository.BookingSessionRepository;
import com.example.bbcinema.repository.SeatHoldRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.data.domain.PageRequest;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.time.Clock;
import java.time.LocalDateTime;
import java.util.LinkedHashSet;
import java.util.Set;

@Component
@ConditionalOnProperty(name = "bbcinema.booking.cleanup-enabled", havingValue = "true", matchIfMissing = true)
public class BookingExpiryJob {
    private static final Logger log = LoggerFactory.getLogger(BookingExpiryJob.class);
    private final BookingSessionRepository sessions;
    private final SeatHoldRepository holds;
    private final BookingService service;
    private final Clock clock;

    public BookingExpiryJob(BookingSessionRepository sessions, SeatHoldRepository holds, BookingService service, Clock clock) {
        this.sessions = sessions;
        this.holds = holds;
        this.service = service;
        this.clock = clock;
    }

    @Scheduled(fixedDelayString = "${bbcinema.booking.cleanup-delay-ms:15000}")
    public void releaseExpired() {
        LocalDateTime now = LocalDateTime.now(clock);
        var page = PageRequest.of(0, 100);
        Set<Long> ids = new LinkedHashSet<>(holds.findExpiredShowtimeIds(now, page));
        ids.addAll(sessions.findExpiredShowtimeIds(BookingService.LIVE_STATUSES, now, page));
        for (Long id : ids) {
            try { service.expireShowtime(id); }
            catch (RuntimeException ex) { log.warn("Chưa thể giải phóng giữ ghế cho suất {}: {}", id, ex.getMessage()); }
        }
        try { service.expireCounterProductQrOrders(); }
        catch (RuntimeException ex) { log.warn("Chưa thể giải phóng tồn kho của đơn QR tại quầy: {}", ex.getMessage()); }
    }
}
