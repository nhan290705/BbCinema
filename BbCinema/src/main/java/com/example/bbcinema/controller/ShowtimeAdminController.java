package com.example.bbcinema.controller;

import com.example.bbcinema.dto.ShowtimeDtos.*;
import com.example.bbcinema.enums.ShowtimeStatus;
import com.example.bbcinema.service.ShowtimeManagementService;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import com.example.bbcinema.service.CatalogApprovalService;
import com.example.bbcinema.service.CatalogApprovalService.Entry;
import com.example.bbcinema.service.CatalogApprovalService.Kind;
import org.springframework.security.core.Authentication;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;

import java.time.LocalDate;

@RestController
@RequestMapping("/api/admin/showtimes")
@Tag(name = "Quản lý lịch chiếu và giá vé (Admin)")
public class ShowtimeAdminController {
    private final ShowtimeManagementService service;
    private final CatalogApprovalService approvals;
    public ShowtimeAdminController(ShowtimeManagementService service, CatalogApprovalService approvals) {
        this.service = service;
        this.approvals = approvals;
    }

    @GetMapping
    public ShowtimePage list(@RequestParam(required = false) Long movieId,
                              @RequestParam(required = false) Long cinemaId,
                              @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date,
                              @RequestParam(required = false) ShowtimeStatus status,
                              @RequestParam(defaultValue = "0") int page,
                              @RequestParam(defaultValue = "12") int size) {
        return service.listShowtimes(movieId, cinemaId, date, status, page, size);
    }

    @GetMapping("/{id}")
    public ShowtimeResponse detail(@PathVariable Long id) { return service.getShowtime(id); }

    @PostMapping
    @ResponseStatus(HttpStatus.ACCEPTED)
    public Entry create(Authentication auth, @RequestParam(required = false) Long proposalId, @Valid @RequestBody ShowtimeRequest body) {
        return approvals.submit(auth.getName(), Kind.SHOWTIME, body.cinemaId(), proposalId, body, null, null);
    }

    @PutMapping("/{id}")
    public ShowtimeResponse update(@PathVariable Long id, @Valid @RequestBody ShowtimeRequest body) { return service.updateShowtime(id, body); }

    @PatchMapping("/{id}/status")
    public ShowtimeResponse status(@PathVariable Long id, @Valid @RequestBody StatusRequest body) { return service.updateStatus(id, body); }
}
