package com.example.bbcinema.controller;

import com.example.bbcinema.dto.RegisterRequest;
import com.example.bbcinema.dto.UserResponse;
import com.example.bbcinema.enums.CinemaStatus;
import com.example.bbcinema.repository.CinemaRepository;
import com.example.bbcinema.service.AuthService;
import com.example.bbcinema.service.AuthService.EmployeeRole;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

@RestController
@RequestMapping("/api/admin/employees")
public class AdminEmployeeController {
    private final AuthService accounts;
    private final CinemaRepository cinemas;

    public AdminEmployeeController(AuthService accounts, CinemaRepository cinemas) {
        this.accounts = accounts;
        this.cinemas = cinemas;
    }

    public record EmployeeInput(@NotNull EmployeeRole role, @NotNull @Valid RegisterRequest account,
                                @Positive Long cinemaId) {}

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public UserResponse create(@Valid @RequestBody EmployeeInput input) {
        if (input.role() == EmployeeRole.ADMIN && input.cinemaId() != null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Admin quản trị toàn hệ thống, không gán rạp");
        }
        var cinema = input.cinemaId() == null ? null : cinemas.findById(input.cinemaId())
                .filter(item -> item.getStatus() == CinemaStatus.ACTIVE)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.BAD_REQUEST, "Rạp được chọn không hoạt động hoặc không tồn tại"));
        return accounts.createEmployee(input.account(), input.role(), cinema);
    }
}
