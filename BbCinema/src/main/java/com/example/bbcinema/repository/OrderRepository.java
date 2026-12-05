package com.example.bbcinema.repository;

import com.example.bbcinema.model.booking.Order;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import java.util.Optional;
import java.util.UUID;

public interface OrderRepository extends JpaRepository<Order, Long> {

    @Override
    Optional<Order> findById(Long id);

    Optional<Order> findByDemoPaymentToken(UUID token);

    Optional<Order> findByOrderCode(String orderCode);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select o from Order o where o.demoPaymentToken = :token")
    Optional<Order> lockByDemoPaymentToken(@Param("token") UUID token);
}
