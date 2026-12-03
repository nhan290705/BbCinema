package com.example.bbcinema.controller;

import com.example.bbcinema.dto.SeatLayoutDtos.*;
import com.example.bbcinema.service.SeatLayoutService;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import com.example.bbcinema.service.CatalogApprovalService;
import com.example.bbcinema.service.CatalogApprovalService.Entry;
import com.example.bbcinema.service.CatalogApprovalService.Kind;
import org.springframework.security.core.Authentication;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/admin/auditoriums")
@Tag(name = "Thiết kế sơ đồ ghế (Admin)")
public class SeatLayoutController {
    private final SeatLayoutService service;
    private final CatalogApprovalService approvals;
    public SeatLayoutController(SeatLayoutService service, CatalogApprovalService approvals) {
        this.service = service;
        this.approvals = approvals;
    }

    @GetMapping("/{id}/layout")
    public LayoutResponse get(@PathVariable Long id) { return service.getLayout(id); }

    @PutMapping("/{id}/layout")
    public LayoutResponse save(@PathVariable Long id, @Valid @RequestBody SaveLayoutRequest body) { return service.saveLayout(id, body); }

    @PostMapping("/{id}/copy-layout")
    @ResponseStatus(HttpStatus.ACCEPTED)
    public Entry copy(Authentication auth, @PathVariable Long id, @Valid @RequestBody CopyLayoutRequest body) {
        return approvals.submit(auth.getName(), Kind.ROOM_COPY, body.cinemaId(), null, body, null, id);
    }
}
