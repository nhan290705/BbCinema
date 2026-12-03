package com.example.bbcinema.repository;

import com.example.bbcinema.model.fnb.Promotion;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.Optional;

public interface PromotionRepository extends JpaRepository<Promotion, Long> {

    Optional<Promotion> findByPromoCodeIgnoreCase(String promoCode);

    @org.springframework.data.jpa.repository.Lock(jakarta.persistence.LockModeType.PESSIMISTIC_WRITE)
    @org.springframework.data.jpa.repository.Query("select p from Promotion p where upper(p.promoCode) = upper(:code)")
    Optional<Promotion> lockByCode(String code);

    @org.springframework.data.jpa.repository.Lock(jakarta.persistence.LockModeType.PESSIMISTIC_WRITE)
    @org.springframework.data.jpa.repository.Query("select p from Promotion p where p.id = :id")
    Optional<Promotion> lockById(Long id);

    @Override
    Optional<Promotion> findById(Long id);
}