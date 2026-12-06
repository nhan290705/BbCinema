package com.example.bbcinema.controller;

import com.example.bbcinema.service.CustomerAccountService;
import com.example.bbcinema.service.CustomerAccountService.*;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api")
public class CustomerAccountController {
    private final CustomerAccountService accounts;

    public CustomerAccountController(CustomerAccountService accounts) { this.accounts = accounts; }

    public record ProfileInput(@NotBlank @Size(max = 100) String fullName,
                               @NotBlank @Pattern(regexp = "0[0-9]{9}") String phone) {}
    public record PasswordInput(@NotBlank @Size(max = 72) String current, @NotBlank @Size(max = 72) String next) {}
    public record ResetRequest(@NotBlank @Email @Size(max = 120) String email) {}
    public record VerifyOtp(@NotBlank @Email @Size(max = 120) String email,
                            @NotBlank @Pattern(regexp = "[0-9]{6}") String code) {}
    public record ResetGrant(String token) {}
    public record ResetInput(@NotBlank @Size(min = 72, max = 72) String token, @NotBlank @Size(max = 72) String next) {}

    @GetMapping("/customer/profile")
    public Profile profile(Authentication auth) { return accounts.profile(auth.getName()); }

    @PutMapping("/customer/profile")
    public Profile update(Authentication auth, @Valid @RequestBody ProfileInput input) {
        return accounts.update(auth.getName(), input.fullName(), input.phone());
    }

    @PutMapping("/customer/password")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void change(Authentication auth, @Valid @RequestBody PasswordInput input, HttpServletRequest request) {
        accounts.changePassword(auth.getName(), input.current(), input.next());
        var session = request.getSession(false);
        if (session != null) session.invalidate();
        SecurityContextHolder.clearContext();
    }

    /** 204 when the OTP was emailed; 200 with {@code demoCode} in demo mode (no SMTP configured). */
    @PostMapping("/auth/password-reset")
    public org.springframework.http.ResponseEntity<?> requestOtp(@Valid @RequestBody ResetRequest input) {
        var result = accounts.requestReset(input.email());
        return result.demoMode() ? org.springframework.http.ResponseEntity.ok(result)
                : org.springframework.http.ResponseEntity.noContent().build();
    }

    @PostMapping("/auth/password-reset/verify")
    public ResetGrant verifyOtp(@Valid @RequestBody VerifyOtp input) {
        return new ResetGrant(accounts.verifyResetOtp(input.email(), input.code()));
    }

    @PostMapping("/auth/password-reset/confirm")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void reset(@Valid @RequestBody ResetInput input) { accounts.resetPassword(input.token(), input.next()); }

    @GetMapping("/customer/notifications")
    public MessagePage notifications(Authentication auth, @RequestParam(defaultValue = "0") int page) {
        return accounts.messages(auth.getName(), page);
    }

    @PatchMapping("/customer/notifications/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void read(Authentication auth, @PathVariable Long id) { accounts.readMessage(auth.getName(), id); }
}
