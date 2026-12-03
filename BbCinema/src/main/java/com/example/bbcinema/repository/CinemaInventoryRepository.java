package com.example.bbcinema.repository;

import com.example.bbcinema.model.fnb.CinemaInventory;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.Optional;

public interface CinemaInventoryRepository
        extends JpaRepository<CinemaInventory, Long> {

    @org.springframework.data.jpa.repository.EntityGraph(attributePaths = "product")
    java.util.List<CinemaInventory> findByCinemaIdOrderByProductId(Long cinemaId);

    @org.springframework.data.jpa.repository.Lock(jakarta.persistence.LockModeType.PESSIMISTIC_WRITE)
    @org.springframework.data.jpa.repository.Query("select i from CinemaInventory i where i.cinema.id = :cinemaId and i.product.id in :ids order by i.product.id")
    java.util.List<CinemaInventory> lockStock(Long cinemaId, java.util.Collection<Long> ids);

    @Override
    Optional<CinemaInventory> findById(Long id);
}
