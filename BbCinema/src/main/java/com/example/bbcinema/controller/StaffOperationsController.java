package com.example.bbcinema.controller;

import com.example.bbcinema.dto.BookingDtos.*;
import com.example.bbcinema.model.management.StaffIncident;
import com.example.bbcinema.service.BookingService;
import com.example.bbcinema.service.StaffOperations;
import com.example.bbcinema.service.StaffOperations.*;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;

@RestController
public class StaffOperationsController {
    private final StaffOperations staff;
    private final BookingService bookings;

    public StaffOperationsController(StaffOperations staff, BookingService bookings) {
        this.staff = staff;
        this.bookings = bookings;
    }

    public record ScanInput(@NotBlank @Size(max = 50) String code, @Positive Long showtimeId,
                            @NotNull LocalDate scanDate, boolean demo) {}
    public record IncidentInput(@NotNull StaffIncident.Kind kind, @NotBlank @Size(max = 1000) String description,
                                @Positive Long showtimeId, @Size(max = 50) String orderCode) {}
    public record Resolution(@NotBlank @Size(max = 1000) String note) {}
    public record ShiftInput(@NotNull @Positive Long staffId, @NotNull LocalDateTime start, @NotNull LocalDateTime end) {}
    public record CounterInput(@Valid Recipient recipient, @Valid CartInput cart,
                               @NotNull @DecimalMin("0") @Digits(integer = 10, fraction = 2) BigDecimal amount) {}
    public record ProductSaleInput(@Valid CartInput cart,
                                   @NotNull @DecimalMin("0") @Digits(integer = 10, fraction = 2) BigDecimal amount) {}
    public record ShiftConfirmationInput(@NotNull @DecimalMin("0") @Digits(integer = 10, fraction = 2) BigDecimal openingCash) {}
    public record ShiftHandoffInput(@NotNull @DecimalMin("0") @Digits(integer = 10, fraction = 2) BigDecimal actualCash,
                                   @Positive Long nextShiftId, @Size(max = 1000) String note) {}

    @GetMapping("/api/staff/operations")
    public Desk desk(Authentication auth) { return staff.desk(auth.getName(), "STAFF"); }

    @GetMapping("/api/staff/operations/showtimes")
    public List<Screening> showtimes(Authentication auth, @RequestParam(required = false) LocalDate date) {
        return staff.screenings(auth.getName(), date);
    }

    @PostMapping("/api/staff/operations/tickets/preview")
    public Scan preview(Authentication auth, @Valid @RequestBody ScanInput input) {
        return staff.scan(auth.getName(), input.code(), input.showtimeId(), input.scanDate(), input.demo(), false);
    }

    @PostMapping("/api/staff/operations/tickets/check-in")
    public Scan checkIn(Authentication auth, @Valid @RequestBody ScanInput input) {
        return staff.scan(auth.getName(), input.code(), input.showtimeId(), input.scanDate(), input.demo(), true);
    }

    @GetMapping("/api/staff/operations/orders/{code}")
    public OrderDetails order(Authentication auth, @PathVariable String code) {
        return staff.order(auth.getName(), code);
    }

    @PostMapping("/api/staff/operations/orders/{code}/deliver")
    public OrderDetails deliver(Authentication auth, @PathVariable String code) {
        return staff.deliver(auth.getName(), code);
    }

    @PostMapping("/api/staff/operations/orders/{code}/print")
    public OrderDetails print(Authentication auth, @PathVariable String code) {
        return staff.reprint(auth.getName(), code, false);
    }

    @GetMapping("/api/staff/operations/orders/{code}/ticket.png")
    public ResponseEntity<byte[]> ticketImage(Authentication auth, @PathVariable String code) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).contentType(MediaType.IMAGE_PNG)
                .body(staff.ticketImage(auth.getName(), code));
    }

    @PostMapping("/api/staff/operations/orders/{code}/email")
    public OrderDetails email(Authentication auth, @PathVariable String code) {
        return staff.reprint(auth.getName(), code, true);
    }

    @GetMapping("/api/staff/operations/incidents")
    public List<Incident> incidents(Authentication auth) {
        return staff.incidents(auth.getName(), "STAFF", false);
    }

    @PostMapping("/api/staff/operations/incidents")
    @ResponseStatus(HttpStatus.CREATED)
    public Incident report(Authentication auth, @Valid @RequestBody IncidentInput input) {
        return staff.report(auth.getName(), input.kind(), input.description(), input.showtimeId(), input.orderCode());
    }

    @GetMapping("/api/staff/operations/handoff")
    public Handoff handoff(Authentication auth, @RequestParam(required = false) Long shiftId) {
        return staff.handoff(auth.getName(), shiftId);
    }

    @PostMapping("/api/staff/operations/shifts/{id}/confirm")
    public Shift confirmShift(Authentication auth, @PathVariable Long id, @Valid @RequestBody ShiftConfirmationInput input) {
        return staff.confirmShift(auth.getName(), id, input.openingCash());
    }

    @PostMapping("/api/staff/operations/shifts/{id}/handoff")
    public Shift handoffShift(Authentication auth, @PathVariable Long id, @Valid @RequestBody ShiftHandoffInput input) {
        return staff.handoffShift(auth.getName(), id, input.actualCash(), input.nextShiftId(), input.note());
    }

    @GetMapping("/api/staff/operations/menu")
    public List<MenuItem> menu(Authentication auth) {
        return bookings.menu(staff.desk(auth.getName(), "STAFF").cinemaId());
    }

    @PostMapping("/api/staff/operations/pos/showtimes/{showtimeId}")
    public SessionResponse begin(Authentication auth, @PathVariable Long showtimeId) {
        return bookings.startSession(showtimeId, auth.getName());
    }

    @GetMapping("/api/staff/operations/pos/{id}")
    public SessionResponse session(Authentication auth, @PathVariable UUID id) {
        return bookings.getSession(id, auth.getName());
    }

    @PutMapping("/api/staff/operations/pos/{id}/seats")
    public SessionResponse seats(Authentication auth, @PathVariable UUID id, @Valid @RequestBody SelectSeatsRequest body) {
        return bookings.selectSeats(id, body, auth.getName());
    }

    @DeleteMapping("/api/staff/operations/pos/{id}")
    public SessionResponse release(Authentication auth, @PathVariable UUID id) {
        return bookings.cancelSession(id, auth.getName());
    }

    @PostMapping("/api/staff/operations/pos/{id}/quote")
    public Quote quote(Authentication auth, @PathVariable UUID id, @Valid @RequestBody CartInput body) {
        return bookings.quote(id, auth.getName(), body);
    }

    @PostMapping("/api/staff/operations/pos/{id}/cash")
    public SessionResponse cash(Authentication auth, @PathVariable UUID id, @Valid @RequestBody CounterInput body) {
        return bookings.counterCheckout(id, auth.getName(), body.recipient(), body.cart(), body.amount());
    }

    @PostMapping("/api/staff/operations/pos/{id}/qr")
    public SessionResponse counterQr(Authentication auth, @PathVariable UUID id, @Valid @RequestBody CounterInput body) {
        return bookings.counterQrCheckout(id, auth.getName(), body.recipient(), body.cart(), body.amount());
    }

    @PostMapping("/api/staff/operations/pos/products/quote")
    public Quote productQuote(Authentication auth, @Valid @RequestBody CartInput body) {
        return bookings.counterProductsQuote(auth.getName(), body);
    }

    @PostMapping("/api/staff/operations/pos/products/cash")
    public OrderDetails productCash(Authentication auth, @Valid @RequestBody ProductSaleInput body) {
        String code = bookings.counterProductsCheckout(auth.getName(), body.cart(), body.amount());
        return staff.order(auth.getName(), code);
    }

    @PostMapping("/api/staff/operations/pos/products/qr")
    @ResponseStatus(HttpStatus.CREATED)
    public CounterPayment productQr(Authentication auth, @Valid @RequestBody ProductSaleInput body) {
        return bookings.counterProductsQrCheckout(auth.getName(), body.cart(), body.amount());
    }

    @DeleteMapping("/api/staff/operations/pos/products/{code}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void cancelProductQr(Authentication auth, @PathVariable String code) {
        bookings.cancelCounterProductsQr(auth.getName(), code);
    }

    @GetMapping("/api/manager/operations")
    public Desk manager(Authentication auth) { return staff.desk(auth.getName(), "MANAGER"); }

    @GetMapping("/api/manager/operations/incidents")
    public List<Incident> managerIncidents(Authentication auth, @RequestParam(defaultValue = "true") boolean open) {
        return staff.incidents(auth.getName(), "MANAGER", open);
    }

    @PostMapping("/api/manager/operations/incidents/{id}/resolve")
    public Incident resolve(Authentication auth, @PathVariable Long id, @Valid @RequestBody Resolution body) {
        return staff.resolve(auth.getName(), id, body.note());
    }

    @GetMapping("/api/manager/operations/staff")
    public List<Employee> employees(Authentication auth) { return staff.employees(auth.getName()); }

    @GetMapping("/api/manager/operations/shifts")
    public List<Shift> shifts(Authentication auth) { return staff.managerShifts(auth.getName()); }

    @PostMapping("/api/manager/operations/shifts")
    @ResponseStatus(HttpStatus.CREATED)
    public Shift assign(Authentication auth, @Valid @RequestBody ShiftInput input) {
        return staff.assignShift(auth.getName(), input.staffId(), input.start(), input.end());
    }
}
