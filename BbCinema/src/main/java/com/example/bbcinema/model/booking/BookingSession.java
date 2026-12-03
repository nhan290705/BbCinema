package com.example.bbcinema.model.booking;

import com.example.bbcinema.enums.BookingSessionStatus;
import com.example.bbcinema.model.movie.Showtime;
import com.example.bbcinema.model.user.User;
import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.LocalDateTime;
import java.util.UUID;

@Entity
@Table(name = "booking_sessions", indexes = {
        @Index(name = "idx_booking_session_owner", columnList = "showtime_id,user_id,status"),
        @Index(name = "idx_booking_session_expiry", columnList = "status,expires_at")
})
@Getter @Setter @NoArgsConstructor
public class BookingSession {
    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "showtime_id", nullable = false)
    private Showtime showtime;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "user_id", nullable = false)
    private User user;

    @OneToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "order_id", unique = true)
    private Order order;

    @Column(name = "started_at", nullable = false)
    private LocalDateTime startedAt;

    @Column(name = "expires_at", nullable = false)
    private LocalDateTime expiresAt;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 30)
    private BookingSessionStatus status = BookingSessionStatus.ACTIVE;
}
