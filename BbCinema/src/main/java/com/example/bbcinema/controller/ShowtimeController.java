package com.example.bbcinema.controller;

import com.example.bbcinema.dto.ShowtimeDtos;
import com.example.bbcinema.service.ShowtimeService;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/showtimes")
public class ShowtimeController {

    private final ShowtimeService showtimeService;

    public ShowtimeController(ShowtimeService showtimeService) {
        this.showtimeService = showtimeService;
    }

    @GetMapping("/on-sale-movies")
    public java.util.List<Long> onSaleMovies(@RequestParam Long cinemaId) {
        return showtimeService.getOnSaleMovieIds(cinemaId);
    }

    @GetMapping
    public ShowtimeDtos.MovieScheduleResponse getSchedule(
            @RequestParam("cinemaId") Long cinemaId,
            @RequestParam("movieId") Long movieId) {

        return showtimeService.getSchedule(cinemaId, movieId);
    }
}