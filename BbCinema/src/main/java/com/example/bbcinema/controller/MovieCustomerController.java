package com.example.bbcinema.controller;

import com.example.bbcinema.dto.MovieDtos.MovieCardResponse;
import com.example.bbcinema.service.MovieCustomer;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/api/movies")
public class MovieCustomerController {

    private final MovieCustomer movieCustomer;

    public MovieCustomerController(MovieCustomer movieCustomer) {
        this.movieCustomer = movieCustomer;
    }

    @GetMapping("/now-showing")
    public List<MovieCardResponse> nowShowing() {
        return movieCustomer.getNowShowingMovies();
    }

    @GetMapping("/coming-soon")
    public List<MovieCardResponse> comingSoon(){
        return movieCustomer.getComingSoonMovies();
    }
}