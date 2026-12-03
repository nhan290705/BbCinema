package com.example.bbcinema.repository;

import com.example.bbcinema.model.movie.HomepageBanner;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;

public interface HomepageBannerRepository extends JpaRepository<HomepageBanner, Long> {
    List<HomepageBanner> findByDeletedFalseOrderBySortOrderAscIdAsc();
    List<HomepageBanner> findByDeletedFalseAndActiveTrueOrderBySortOrderAscIdAsc();

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select b from HomepageBanner b where b.id = :id and b.deleted = false")
    Optional<HomepageBanner> findByIdForUpdate(@Param("id") Long id);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select b from HomepageBanner b where b.deleted = false order by b.id")
    List<HomepageBanner> findAllForUpdate();
}
