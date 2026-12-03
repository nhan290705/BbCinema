package com.example.bbcinema.repository;

import com.example.bbcinema.model.booking.Ticket;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.Optional;

public interface TicketRepository extends JpaRepository<Ticket, Long> {
    @org.springframework.data.jpa.repository.Query("select t.seat.id from Ticket t where t.showtime.id = :showtimeId")
    java.util.List<Long> findBookedSeatIds(@org.springframework.data.repository.query.Param("showtimeId") Long showtimeId);

    java.util.List<Ticket> findByOrderIdOrderById(Long orderId);

    boolean existsByShowtimeId(Long showtimeId);

    boolean existsBySeatAuditoriumId(Long auditoriumId);

    @Override
    Optional<Ticket> findById(Long id);
}
