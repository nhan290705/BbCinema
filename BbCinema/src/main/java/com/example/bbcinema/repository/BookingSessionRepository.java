package com.example.bbcinema.repository;

import com.example.bbcinema.enums.BookingSessionStatus;
import com.example.bbcinema.model.booking.BookingSession;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDateTime;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface BookingSessionRepository extends JpaRepository<BookingSession, UUID> {
    @Query("""
            select s from BookingSession s join s.order o where s.user.id = :userId
            and (:status is null or
               (:status = com.example.bbcinema.enums.PaymentStatus.EXPIRED and
                (o.paymentStatus = :status or (o.paymentStatus = com.example.bbcinema.enums.PaymentStatus.PENDING and o.expiresAt <= :now))) or
               (:status <> com.example.bbcinema.enums.PaymentStatus.EXPIRED and o.paymentStatus = :status and
                (o.paymentStatus <> com.example.bbcinema.enums.PaymentStatus.PENDING or o.expiresAt > :now)))
            order by o.createdAt desc, o.id desc
            """)
    org.springframework.data.domain.Page<BookingSession> findCustomerOrders(Long userId,
            com.example.bbcinema.enums.PaymentStatus status, LocalDateTime now, Pageable page);

    @Query("select s.id from BookingSession s join s.order o where s.user.id = :userId and o.orderCode = :code")
    Optional<UUID> findCustomerOrderId(Long userId, String code);

    @Query("select t.ticketCode from Ticket t where t.order.id = :orderId order by t.id")
    List<String> ticketCodes(Long orderId);

    @Query("select s from BookingSession s join s.order o where s.showtime.id = :showtimeId")
    List<BookingSession> findOrderedSessions(Long showtimeId);

    @Query("select s from BookingSession s join fetch s.showtime where s.order.id = :orderId order by s.startedAt desc")
    List<BookingSession> findByOrderId(@Param("orderId") Long orderId);

    @Query("select s.showtime.id from BookingSession s where s.id = :id and s.user.id = :userId")
    Optional<Long> findOwnedShowtimeId(@Param("id") UUID id, @Param("userId") Long userId);

    List<BookingSession> findByShowtimeIdAndStatusIn(Long showtimeId, Collection<BookingSessionStatus> statuses);

    @Query("select s.showtime.id from BookingSession s where s.id = :id")
    Optional<Long> findShowtimeId(@Param("id") UUID id);

    @Query("select s.id from BookingSession s join s.order o where o.demoPaymentToken = :token")
    Optional<UUID> findDemoSessionId(@Param("token") UUID token);

    @Query("""
            select s from BookingSession s left join s.order o
            where s.showtime.id = :showtimeId and s.user.id = :userId and s.status in :statuses
              and (o.id is null or o.paymentStatus = com.example.bbcinema.enums.PaymentStatus.PENDING)
            order by s.startedAt desc
            limit 1
            """)
    Optional<BookingSession> findFirstByShowtimeIdAndUserIdAndStatusInOrderByStartedAtDesc(
            Long showtimeId, Long userId, Collection<BookingSessionStatus> statuses);

    @Query("""
            select distinct s.showtime.id from BookingSession s left join s.order o
            where s.status in :statuses and s.expiresAt <= :now
              and (o.id is null or o.paymentStatus = com.example.bbcinema.enums.PaymentStatus.PENDING)
            """)
    List<Long> findExpiredShowtimeIds(@Param("statuses") Collection<BookingSessionStatus> statuses,
                                    @Param("now") LocalDateTime now, Pageable page);
}
