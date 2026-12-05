package com.example.bbcinema.service;

import com.example.bbcinema.dto.MovieDtos.MovieCardResponse;
import com.example.bbcinema.enums.MovieStatus;
import com.example.bbcinema.repository.MovieRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

@Service
@Transactional(readOnly = true)
public class MovieCustomer {

    private final MovieRepository movieRepository;

    public MovieCustomer(MovieRepository movieRepository) {
        this.movieRepository = movieRepository;
    }

    public List<MovieCardResponse> getNowShowingMovies() {
        return movieRepository.findAllByStatusOrderByIdDesc(MovieStatus.NOW_SHOWING)
                .stream()
                .map(movie -> new MovieCardResponse(
                        movie.getTrailerUrl(),
                        movie.getId(),
                        movie.getTitle(),
                        movie.getPosterUrl(),
                        movie.getDurationMinutes(),
                        movie.getAgeRating(),
                        movie.getReleaseDate(),
                        movie.getGenres().stream()
                                .map(genre -> genre.getGenreName())
                                .sorted()
                                .toList(),
                        movie.getDescription(),
                        movie.getDirector(),
                        movie.getCastList()
                ))
                .toList();
    }
    public List<MovieCardResponse> getComingSoonMovies() {
        return movieRepository.findAllByStatusOrderByIdDesc(MovieStatus.COMING_SOON)
                .stream()
                .map(movie -> new MovieCardResponse(
                        movie.getTrailerUrl(),
                        movie.getId(),
                        movie.getTitle(),
                        movie.getPosterUrl(),
                        movie.getDurationMinutes(),
                        movie.getAgeRating(),
                        movie.getReleaseDate(),
                        movie.getGenres().stream()
                                .map(genre -> genre.getGenreName())
                                .sorted()
                                .toList(),
                        movie.getDescription(),
                        movie.getDirector(),
                        movie.getCastList()
                ))
                .toList();
    }
}
