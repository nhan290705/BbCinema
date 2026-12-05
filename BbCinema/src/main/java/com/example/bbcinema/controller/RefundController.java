package com.example.bbcinema.controller;

import com.example.bbcinema.dto.BookingDtos.CustomerOrder;
import com.example.bbcinema.service.BookingService;
import com.example.bbcinema.service.RefundService;
import com.example.bbcinema.service.RefundService.RefundCase;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;

@RestController
public class RefundController {
    private final RefundService refunds;
    private final BookingService bookings;

    public RefundController(RefundService refunds, BookingService bookings) {
        this.refunds = refunds;
        this.bookings = bookings;
    }

    public record ManagerRefund(@NotBlank @Size(min = 5, max = 500) String reason) {}

    /** The customer cancels a paid online booking on the refund policy's terms; returns the updated order. */
    @PostMapping("/api/customer/orders/{code}/cancel")
    public ResponseEntity<CustomerOrder> cancel(Authentication auth, @PathVariable String code) {
        refunds.cancelByCustomer(auth.getName(), code);
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(bookings.customerOrder(auth.getName(), code));
    }

    @GetMapping("/api/manager/management/orders/{code}")
    public ResponseEntity<RefundCase> order(Authentication auth, @PathVariable String code) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(refunds.managerOrder(auth.getName(), code));
    }

    @PostMapping("/api/manager/management/orders/{code}/refund")
    public RefundCase refund(Authentication auth, @PathVariable String code, @Valid @RequestBody ManagerRefund body) {
        return refunds.refundByManager(auth.getName(), code, body.reason());
    }
}
