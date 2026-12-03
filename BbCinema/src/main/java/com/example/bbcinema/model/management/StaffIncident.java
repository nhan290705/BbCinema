package com.example.bbcinema.model.management;

import com.example.bbcinema.model.booking.Order;
import com.example.bbcinema.model.cinema.Cinema;
import com.example.bbcinema.model.movie.Showtime;
import com.example.bbcinema.model.user.User;
import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import org.hibernate.annotations.CreationTimestamp;

import java.time.LocalDateTime;
import java.math.BigDecimal;

@Entity
@Table(name = "staff_incidents", indexes = @Index(columnList = "cinema_id,resolved_at"))
@Getter @Setter @NoArgsConstructor
public class StaffIncident {
    public enum Kind { SEAT, PAYMENT, COMBO, OPERATIONS, HANDOFF, MAINTENANCE }
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    @ManyToOne(fetch = FetchType.LAZY, optional = false) @JoinColumn(name = "cinema_id")
    private Cinema cinema;
    @ManyToOne(fetch = FetchType.LAZY, optional = false) @JoinColumn(name = "reporter_id")
    private User reporter;
    @ManyToOne(fetch = FetchType.LAZY) @JoinColumn(name = "showtime_id")
    private Showtime showtime;
    @ManyToOne(fetch = FetchType.LAZY) @JoinColumn(name = "auditorium_id")
    private com.example.bbcinema.model.cinema.Auditorium auditorium;
    @ManyToOne(fetch = FetchType.LAZY) @JoinColumn(name = "order_id")
    private Order order;
    @Enumerated(EnumType.STRING) @Column(nullable = false, length = 30)
    private Kind kind;
    @Column(nullable = false, length = 1000)
    private String description;
    @CreationTimestamp
    private LocalDateTime createdAt;
    private LocalDateTime resolvedAt;
    @Column(length = 1000)
    private String resolution;
    @Column(name = "maintenance_status", length = 30)
    private String maintenanceStatus = "OPEN";
    @Column(name = "maintenance_cost", precision = 12, scale = 2)
    private BigDecimal maintenanceCost = BigDecimal.ZERO;
    @ManyToOne(fetch = FetchType.LAZY) @JoinColumn(name = "resolved_by_id")
    private User resolvedBy;
}
