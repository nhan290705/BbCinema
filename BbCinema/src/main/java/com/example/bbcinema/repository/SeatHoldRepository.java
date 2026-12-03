package com.example.bbcinema.repository;

import com.example.bbcinema.model.booking.SeatHold;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.Optional;

public interface SeatHoldRepository extends JpaRepository<SeatHold, Long> {
    java.util.List<SeatHold> findByShowtimeIdAndStatus(Long showtimeId, com.example.bbcinema.enums.HoldStatus status);

    @org.springframework.data.jpa.repository.Query("select distinct h.showtime.id from SeatHold h "
            + "where h.status = com.example.bbcinema.enums.HoldStatus.HOLDING and h.expiresAt <= :now")
    java.util.List<Long> findExpiredShowtimeIds(@org.springframework.data.repository.query.Param("now")
            java.time.LocalDateTime now, org.springframework.data.domain.Pageable page);

    java.util.List<SeatHold> findByOrderIdOrderById(Long orderId);

    boolean existsBySeatAuditoriumId(Long auditoriumId);
    boolean existsByShowtimeIdAndStatusAndExpiresAtAfter(Long showtimeId,
            com.example.bbcinema.enums.HoldStatus status, java.time.LocalDateTime now);

    @Override
    Optional<SeatHold> findById(Long id);
}
