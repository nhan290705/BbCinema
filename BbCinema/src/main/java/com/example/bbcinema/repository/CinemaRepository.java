package com.example.bbcinema.repository;

import com.example.bbcinema.model.cinema.Cinema;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface CinemaRepository extends JpaRepository<Cinema, Long> {
    java.util.List<Cinema> findByProvinceIdOrderByCinemaNameAscIdAsc(Integer provinceId);

    @Override
    Optional<Cinema> findById(Long id);

    List<Cinema> findAll();
}
