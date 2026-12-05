package com.example.bbcinema.controller;

import com.example.bbcinema.service.AdminReportService;
import com.example.bbcinema.service.AdminReportService.GroupBy;
import com.example.bbcinema.service.AdminReportService.RevenueReport;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.LocalDate;

@RestController
@Tag(name = "Báo cáo doanh thu (Admin)")
public class AdminReportController {
    private final AdminReportService reports;
    public AdminReportController(AdminReportService reports) { this.reports = reports; }

    @Operation(summary = "Doanh thu, vé bán, tỷ lệ lấp đầy theo ngày/tuần/tháng, theo phim và theo rạp (mặc định 30 ngày gần nhất)")
    @GetMapping("/api/admin/reports/revenue")
    public RevenueReport revenue(@RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
                                 @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
                                 @RequestParam(required = false) GroupBy groupBy,
                                 @RequestParam(required = false) Long cinemaId) {
        return reports.revenue(from, to, groupBy, cinemaId);
    }
}
