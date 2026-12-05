package com.example.bbcinema.model.booking;

import com.example.bbcinema.model.user.User;
import jakarta.persistence.*;
import lombok.*;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/**
 * The money given back for a paid order. The voided tickets are deleted so their seats can be sold again; what they
 * were (seats, ticket codes, check-ins) is kept here in {@code detailsJson}.
 */
@Entity
@Table(name = "refunds")
@Getter @Setter @NoArgsConstructor @AllArgsConstructor @Builder
public class Refund {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @OneToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "order_id", nullable = false, unique = true)
    private Order order;

    /** CUSTOMER_CANCEL, SHOWTIME_CANCELLED or MANAGER. */
    @Column(nullable = false, length = 30)
    private String kind;

    @Column(name = "refund_percent", nullable = false)
    private Integer percent;

    @Column(precision = 12, scale = 2, nullable = false)
    private BigDecimal amount;

    /** The part of the payment the cinema keeps. */
    @Column(precision = 12, scale = 2, nullable = false)
    private BigDecimal fee;

    @Column(name = "payment_method", nullable = false, length = 50)
    private String paymentMethod;

    @Column(nullable = false, length = 500)
    private String reason;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "requested_by_id")
    private User requestedBy;

    @Column(name = "created_at", nullable = false)
    private LocalDateTime createdAt;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "details_json", columnDefinition = "jsonb")
    private String detailsJson;
}
