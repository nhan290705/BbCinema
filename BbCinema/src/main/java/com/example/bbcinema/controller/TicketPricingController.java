package com.example.bbcinema.controller;

import com.example.bbcinema.repository.SeatTypeRepository;
import com.example.bbcinema.service.TicketPricing;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.data.domain.Sort;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.web.bind.annotation.*;

import java.time.LocalDateTime;

/** Báo giá gợi ý khi tạo suất chiếu. Đường dẫn nằm dưới /api/admin và /api/manager nên SecurityConfig đã phân quyền sẵn. */
@RestController
@Tag(name = "Bảng giá vé")
public class TicketPricingController {
    private final TicketPricing pricing;
    private final SeatTypeRepository seatTypes;

    public TicketPricingController(TicketPricing pricing, SeatTypeRepository seatTypes) {
        this.pricing = pricing;
        this.seatTypes = seatTypes;
    }

    @Operation(summary = "Tính giá vé theo bảng giá (ngày thường/cuối tuần/ngày lễ, suất sáng/khuya, 2D/3D, loại ghế)")
    @GetMapping({"/api/admin/pricing/quote", "/api/manager/pricing/quote"})
    public TicketPricing.Quote quote(@RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) LocalDateTime startTime,
                                     @RequestParam(required = false) String format) {
        return pricing.quote(startTime, format, seatTypes.findAll(Sort.by("id")));
    }
}
