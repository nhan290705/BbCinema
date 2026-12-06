package com.example.bbcinema.controller;

import com.example.bbcinema.service.LoyaltyService;
import com.example.bbcinema.service.LoyaltyService.EntryPage;
import com.example.bbcinema.service.LoyaltyService.Summary;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/customer/loyalty")
public class LoyaltyController {
    private final LoyaltyService loyalty;

    public LoyaltyController(LoyaltyService loyalty) { this.loyalty = loyalty; }

    @GetMapping
    public Summary summary(Authentication auth) { return loyalty.summary(auth.getName()); }

    @GetMapping("/history")
    public EntryPage history(Authentication auth, @RequestParam(defaultValue = "0") int page) {
        return loyalty.history(auth.getName(), page);
    }
}
