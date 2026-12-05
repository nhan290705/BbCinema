package com.example.bbcinema.repository;

import com.example.bbcinema.model.user.PointHistory;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

import java.util.Optional;

public interface PointHistoryRepository
        extends JpaRepository<PointHistory, Long> {

    @Override
    Optional<PointHistory> findById(Long id);

    boolean existsByOrderIdAndReason(Long orderId, String reason);

    /** Lifetime points earned from orders; tiers are based on this, not on the spendable balance. */
    @Query("select coalesce(sum(h.pointsChange), 0) from PointHistory h where h.user.id = :userId and h.reason = :reason")
    long sumByUserIdAndReason(Long userId, String reason);

    /** Lifetime points, leaving out what was earned on orders that were later refunded. */
    @Query("""
            select coalesce(sum(h.pointsChange), 0) from PointHistory h where h.user.id = :userId and h.reason = 'EARN_FROM_ORDER'
            and not exists (select 1 from PointHistory r where r.order.id = h.order.id and r.reason = 'REVOKE_EARN')
            """)
    long lifetimeEarned(Long userId);

    @Query("select coalesce(sum(h.pointsChange), 0) from PointHistory h where h.order.id = :orderId and h.reason = :reason")
    long sumByOrderIdAndReason(Long orderId, String reason);

    @Query(value = "select h from PointHistory h left join fetch h.order where h.user.id = :userId order by h.createdAt desc, h.id desc",
            countQuery = "select count(h) from PointHistory h where h.user.id = :userId")
    Page<PointHistory> findHistory(Long userId, Pageable pageable);
}
