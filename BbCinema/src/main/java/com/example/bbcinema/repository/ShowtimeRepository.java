package com.example.bbcinema.repository;

import com.example.bbcinema.model.movie.Showtime;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.repository.query.Param;
import jakarta.persistence.LockModeType;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

public interface ShowtimeRepository extends JpaRepository<Showtime, Long>, JpaSpecificationExecutor<Showtime> {
    boolean existsByAuditoriumIdAndStatusInAndEndTimeAfter(Long auditoriumId,
            java.util.Collection<com.example.bbcinema.enums.ShowtimeStatus> statuses, LocalDateTime now);
    long countByStatusAndStartTimeAfter(com.example.bbcinema.enums.ShowtimeStatus status, LocalDateTime startTime);

    java.util.List<Showtime> findTop6ByStatusAndStartTimeAfterOrderByStartTimeAscIdAsc(
            com.example.bbcinema.enums.ShowtimeStatus status, LocalDateTime startTime);
    @Query("select s.auditorium.id from Showtime s where s.id = :id")
    Optional<Long> findAuditoriumIdById(@Param("id") Long id);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select s from Showtime s where s.id = :id")
    Optional<Showtime> findByIdForUpdate(@Param("id") Long id);

    @Query("select (count(s) > 0) from Showtime s where s.auditorium.id = :auditoriumId "
            + "and s.status <> com.example.bbcinema.enums.ShowtimeStatus.CANCELLED "
            + "and s.startTime < :end and s.endTime > :start and s.id <> :excludeId")
    boolean hasOverlap(@Param("auditoriumId") Long auditoriumId, @Param("start") LocalDateTime start,
                       @Param("end") LocalDateTime end, @Param("excludeId") Long excludeId);

    @Override
    Optional<Showtime> findById(Long id);

    List<Showtime> findAllByAuditorium_Cinema_IdAndMovie_IdOrderByStartTimeAsc(
            Long cinemaId,
            Long movieId
    );

    @Query("""
            select distinct s.movie.id from Showtime s
            where s.auditorium.cinema.id = :cinemaId and s.startTime > :now
              and s.status = com.example.bbcinema.enums.ShowtimeStatus.OPEN_FOR_SALE
              and s.auditorium.status = com.example.bbcinema.enums.AuditoriumStatus.ACTIVE
              and s.auditorium.cinema.status = com.example.bbcinema.enums.CinemaStatus.ACTIVE
              and s.movie.status in (com.example.bbcinema.enums.MovieStatus.NOW_SHOWING, com.example.bbcinema.enums.MovieStatus.COMING_SOON)
            """)
    List<Long> findOnSaleMovieIds(@Param("cinemaId") Long cinemaId, @Param("now") LocalDateTime now);

    @Query(value = """
            SELECT COUNT(*)
            FROM seats s
            WHERE s.auditorium_id = :auditoriumId
              AND s.status = 'AVAILABLE'
              AND NOT EXISTS (
                  SELECT 1
                  FROM tickets t
                  WHERE t.showtime_id = :showtimeId
                    AND t.seat_id = s.id
              )
              AND NOT EXISTS (
                  SELECT 1
                  FROM seat_holds h
                  WHERE h.showtime_id = :showtimeId
                    AND h.seat_id = s.id
                    AND h.status = 'HOLDING'
                    AND h.expires_at > :now
              )
            """, nativeQuery = true)
    int countAvailableSeats(
            @Param("auditoriumId") Long auditoriumId,
            @Param("showtimeId") Long showtimeId,
            @Param("now") LocalDateTime now
    );

}
