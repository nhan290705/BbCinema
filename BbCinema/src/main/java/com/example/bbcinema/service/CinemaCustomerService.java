package com.example.bbcinema.service;


import com.example.bbcinema.dto.CinemaDtos;
import com.example.bbcinema.repository.CinemaRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

@Service
@Transactional(readOnly = true)
public class CinemaCustomerService {
    private final CinemaRepository cinemaRepository;

    public CinemaCustomerService(CinemaRepository cinemaRepository) {
        this.cinemaRepository = cinemaRepository;
    }

    public List<CinemaDtos.ListCinemaHomePage> getCinemaHomePage(){
        return cinemaRepository.findAll()
                .stream()
                .map(cinema -> new CinemaDtos.ListCinemaHomePage(
                        cinema.getId(),
                        cinema.getCinemaName(),
                        cinema.getAddress(),
                        cinema.getHotline(),
                        cinema.getProvince().getId(),
                        cinema.getProvince().getProvinceName()
                ))
                .toList();
    }
}
