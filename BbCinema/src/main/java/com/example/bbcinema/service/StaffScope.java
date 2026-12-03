package com.example.bbcinema.service;

import com.example.bbcinema.enums.CinemaStatus;
import com.example.bbcinema.enums.UserStatus;
import com.example.bbcinema.model.cinema.Cinema;
import com.example.bbcinema.model.movie.Showtime;
import com.example.bbcinema.model.user.User;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

final class StaffScope {
    private StaffScope() {}

    static boolean hasRole(User user, String role) {
        return user.getRole() != null && role.equalsIgnoreCase(user.getRole().getRoleName());
    }

    static Cinema require(User user, String role) {
        if (!hasRole(user, role) || user.getStatus() != UserStatus.ACTIVE) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Tài khoản không có quyền thực hiện");
        }
        Cinema cinema = user.getAssignedCinema();
        if (cinema == null || cinema.getStatus() != CinemaStatus.ACTIVE) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Tài khoản chưa được gán rạp đang hoạt động");
        }
        return cinema;
    }

    static void checkIfStaff(User user, Showtime showtime) {
        if (hasRole(user, "STAFF") &&
                !require(user, "STAFF").getId().equals(showtime.getAuditorium().getCinema().getId())) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Không tìm thấy suất chiếu tại rạp của bạn");
        }
    }
}
