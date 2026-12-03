package com.example.bbcinema.controller;


import com.example.bbcinema.dto.CinemaDtos;
import com.example.bbcinema.service.CinemaCustomerService;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/api/movies")
public class CinemaCustomerController {
    private final CinemaCustomerService cinemaCustomerService;

     public CinemaCustomerController(CinemaCustomerService cinemaCustomerService) {
         this.cinemaCustomerService = cinemaCustomerService;
     }

     @GetMapping("/list-cinemahomepage")
    public List<CinemaDtos.ListCinemaHomePage> cinemaHomePages(){
         return cinemaCustomerService.getCinemaHomePage();
     }

}
