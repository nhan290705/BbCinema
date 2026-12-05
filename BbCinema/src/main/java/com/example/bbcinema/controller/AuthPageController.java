package com.example.bbcinema.controller;

import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.GetMapping;

@Controller
public class AuthPageController {
    @GetMapping("/")
    public String home() { return "redirect:/login"; }

    @GetMapping("/login")
    public String login() { return "forward:/login.html"; }

    @GetMapping("/register")
    public String register() { return "forward:/register.html"; }

    /** Trang khách hàng mở cho cả khách chưa đăng nhập (xem phim, lịch chiếu, rạp); chỉ đặt vé mới cần đăng nhập. */
    @GetMapping("/home")
    public String customerHome() { return "forward:/customer/index.html"; }

    @GetMapping("/manager-catalog-approvals.html")
    public String managerApprovals() { return "redirect:/manager/operations#approvals"; }

    @GetMapping({"/staff", "/admin/banners", "/manager/operations", "/admin/schedule-proposals"})
    public String frontend() { return "forward:/customer/index.html"; }
}
