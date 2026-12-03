package com.example.bbcinema.service;

import com.example.bbcinema.dto.ShowtimeDtos;
import com.example.bbcinema.enums.ShowtimeStatus;
import com.example.bbcinema.model.movie.Showtime;
import com.example.bbcinema.repository.CinemaRepository;
import com.example.bbcinema.repository.MovieRepository;
import com.example.bbcinema.repository.ShowtimeRepository;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

@Service
public class ShowtimeService {

    private final ShowtimeRepository showtimeRepository;
    private final MovieRepository movieRepository;
    private final CinemaRepository cinemaRepository;

    public ShowtimeService(
            ShowtimeRepository showtimeRepository,
            MovieRepository movieRepository,
            CinemaRepository cinemaRepository) {

        this.showtimeRepository = showtimeRepository;
        this.movieRepository = movieRepository;
        this.cinemaRepository = cinemaRepository;
    }

    @Transactional(readOnly = true)
    public List<Long> getOnSaleMovieIds(Long cinemaId) {
        if (cinemaId == null || cinemaId <= 0) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "cinemaId phải lớn hơn 0");
        }
        return showtimeRepository.findOnSaleMovieIds(cinemaId, LocalDateTime.now(ZoneId.of("Asia/Ho_Chi_Minh")));
    }

    @Transactional(readOnly = true)
    public ShowtimeDtos.MovieScheduleResponse getSchedule(
            Long cinemaId,
            Long movieId) {

        if (cinemaId == null || cinemaId <= 0
                || movieId == null || movieId <= 0) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "cinemaId và movieId phải lớn hơn 0"
            );
        }

        var cinema = cinemaRepository.findById(cinemaId)
                .orElseThrow(() -> new ResponseStatusException(
                        HttpStatus.NOT_FOUND,
                        "Không tìm thấy rạp"
                ));

        var movie = movieRepository.findById(movieId)
                .orElseThrow(() -> new ResponseStatusException(
                        HttpStatus.NOT_FOUND,
                        "Không tìm thấy phim"
                ));

        LocalDateTime now = LocalDateTime.now(
                ZoneId.of("Asia/Ho_Chi_Minh")
        );

        List<Showtime> showtimes = showtimeRepository
                .findAllByAuditorium_Cinema_IdAndMovie_IdOrderByStartTimeAsc(
                        cinemaId,
                        movieId
                );

        Map<LocalDate, List<ShowtimeDtos.ShowtimeItemResponse>> byDate =
                new TreeMap<>();

        for (Showtime showtime : showtimes) {

            if (showtime.getStatus() != ShowtimeStatus.OPEN_FOR_SALE
                    || !showtime.getStartTime().isAfter(now)) {
                continue;
            }

            var auditorium = showtime.getAuditorium();

            int availableSeats = showtimeRepository.countAvailableSeats(
                    auditorium.getId(),
                    showtime.getId(),
                    now
            );

            boolean lateNight = !showtime.getStartTime()
                    .toLocalTime()
                    .isBefore(LocalTime.of(22, 0));

            var item = new ShowtimeDtos.ShowtimeItemResponse(
                    showtime.getId(),
                    auditorium.getId(),
                    auditorium.getName(),
                    showtime.getStartTime(),
                    availableSeats,
                    lateNight
            );

            LocalDate date = showtime.getStartTime().toLocalDate();

            byDate.computeIfAbsent(
                    date,
                    key -> new ArrayList<>()
            ).add(item);
        }

        List<ShowtimeDtos.ScheduleDateResponse> dates =
                new ArrayList<>();

        for (var entry : byDate.entrySet()) {

            var group = new ShowtimeDtos.ShowtimeGroupResponse(
                    "2D",
                    "PHỤ ĐỀ",
                    entry.getValue()
            );

            dates.add(new ShowtimeDtos.ScheduleDateResponse(
                    entry.getKey(),
                    List.of(group)
            ));
        }

        return new ShowtimeDtos.MovieScheduleResponse(
                movie.getId(),
                movie.getTitle(),
                cinema.getId(),
                cinema.getCinemaName(),
                dates
        );
    }
}