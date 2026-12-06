package com.example.bbcinema.repository;

import com.example.bbcinema.model.booking.Ticket;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.Optional;

public interface TicketRepository extends JpaRepository<Ticket, Long> {
    @org.springframework.data.jpa.repository.Query("select t.seat.id from Ticket t where t.showtime.id = :showtimeId")
    java.util.List<Long> findBookedSeatIds(@org.springframework.data.repository.query.Param("showtimeId") Long showtimeId);

    java.util.List<Ticket> findByOrderIdOrderById(Long orderId);

    /** Locks an order's tickets so a check-in cannot slip in while they are being refunded. */
    @org.springframework.data.jpa.repository.Lock(jakarta.persistence.LockModeType.PESSIMISTIC_WRITE)
    @org.springframework.data.jpa.repository.Query("select t from Ticket t where t.order.id = :orderId order by t.id")
    java.util.List<Ticket> lockByOrderId(@org.springframework.data.repository.query.Param("orderId") Long orderId);

    @org.springframework.data.jpa.repository.Query("select distinct t.order.id from Ticket t where t.showtime.id = :showtimeId")
    java.util.List<Long> findOrderIdsByShowtimeId(@org.springframework.data.repository.query.Param("showtimeId") Long showtimeId);

    boolean existsByShowtimeId(Long showtimeId);

    boolean existsBySeatAuditoriumId(Long auditoriumId);

    @Override
    Optional<Ticket> findById(Long id);
}
