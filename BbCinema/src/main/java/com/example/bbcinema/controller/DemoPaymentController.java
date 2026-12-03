package com.example.bbcinema.controller;

import com.example.bbcinema.dto.BookingDtos.DemoPaymentView;
import com.example.bbcinema.service.BookingService;
import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.*;

import java.util.UUID;

@Controller
public class DemoPaymentController {
    private final BookingService bookings;

    public DemoPaymentController(BookingService bookings) {
        this.bookings = bookings;
    }

    @GetMapping("/pay/demo/{token}")
    public String page(@PathVariable UUID token) {
        return "forward:/demo-payment.html";
    }

    @GetMapping("/api/pay/demo/{token}")
    public ResponseEntity<DemoPaymentView> preview(@PathVariable UUID token) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(bookings.demoPayment(token));
    }

    @PostMapping("/api/pay/demo/{token}")
    public ResponseEntity<DemoPaymentView> confirm(@PathVariable UUID token) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(bookings.confirmDemoPayment(token));
    }
}
