package com.example.bbcinema.controller;

import com.example.bbcinema.service.CatalogApprovalService;
import com.example.bbcinema.service.CatalogApprovalService.Entry;
import com.example.bbcinema.service.CatalogApprovalService.Kind;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
public class CatalogApprovalController {
    private final CatalogApprovalService service;

    public CatalogApprovalController(CatalogApprovalService service) { this.service = service; }

    public record Proposal(@NotNull Kind kind, @NotBlank @Size(max = 2000) String proposal,
                           @Valid CatalogApprovalService.ProposedSlot slot) {}
    public record Review(@NotNull Boolean approved, @NotBlank @Size(max = 1000) String note) {}

    @GetMapping("/api/admin/catalog-approvals")
    public List<Entry> adminList(Authentication auth) { return service.list(auth.getName(), true); }

    @GetMapping("/api/manager/catalog-approvals")
    public List<Entry> managerList(Authentication auth) { return service.list(auth.getName(), false); }

    @PostMapping("/api/manager/catalog-approvals")
    @ResponseStatus(HttpStatus.CREATED)
    public Entry propose(Authentication auth, @Valid @RequestBody Proposal body) {
        return service.propose(auth.getName(), body.kind(), body.proposal(), body.slot());
    }

    @PostMapping("/api/admin/catalog-approvals/{id}/reject")
    public Entry reject(Authentication auth, @PathVariable Long id, @Valid @RequestBody Review body) {
        return service.review(auth.getName(), id, true, body.approved(), body.note());
    }

    @PostMapping("/api/manager/catalog-approvals/{id}/review")
    public Entry review(Authentication auth, @PathVariable Long id, @Valid @RequestBody Review body) {
        return service.review(auth.getName(), id, false, body.approved(), body.note());
    }
}
