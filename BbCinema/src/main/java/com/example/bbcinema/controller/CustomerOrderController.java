package com.example.bbcinema.controller;

import com.example.bbcinema.dto.BookingDtos.*;
import com.example.bbcinema.enums.PaymentStatus;
import com.example.bbcinema.service.BookingService;
import jakarta.validation.Valid;
import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/customer")
public class CustomerOrderController {
    private final BookingService bookings;

    public CustomerOrderController(BookingService bookings) {
        this.bookings = bookings;
    }

    @GetMapping("/orders")
    public ResponseEntity<OrderPage> orders(Authentication auth, @RequestParam(required = false) PaymentStatus status,
                                             @RequestParam(defaultValue = "0") int page) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(bookings.customerOrders(auth.getName(), status, page));
    }

    @GetMapping("/orders/{code}")
    public ResponseEntity<CustomerOrder> order(Authentication auth, @PathVariable String code) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(bookings.customerOrder(auth.getName(), code));
    }

    @GetMapping("/orders/{code}/ticket.png")
    public ResponseEntity<byte[]> ticketImage(Authentication auth, @PathVariable String code) {
        byte[] image = bookings.customerTicketImage(auth.getName(), code);
        return ResponseEntity.ok().cacheControl(CacheControl.noStore())
                .contentType(org.springframework.http.MediaType.IMAGE_PNG)
                .header(org.springframework.http.HttpHeaders.CONTENT_DISPOSITION,
                        org.springframework.http.ContentDisposition.attachment().filename("BB-Cinema-" + code + ".png").build().toString())
                .body(image);
    }

    @PostMapping("/orders/{code}/email")
    public ResponseEntity<Void> email(Authentication auth, @PathVariable String code) {
        bookings.resendTicket(auth.getName(), code);
        return ResponseEntity.noContent().build();
    }

    @GetMapping("/cinemas/{cinemaId}/menu")
    public List<MenuItem> menu(@PathVariable Long cinemaId) {
        return bookings.menu(cinemaId);
    }

    @PostMapping("/booking-sessions/{id}/quote")
    public Quote quote(Authentication auth, @PathVariable UUID id, @Valid @RequestBody CartInput input) {
        return bookings.quote(id, auth.getName(), input);
    }
}
