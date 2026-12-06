package com.example.bbcinema.service;

import com.example.bbcinema.model.cinema.SeatType;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/** Bảng giá: ngày thường/cuối tuần/ngày lễ, suất sáng/khuya, 2D/3D, và phụ thu loại ghế. */
class TicketPricingTest {
    private final TicketPricing pricing = new TicketPricing();

    private static BigDecimal vnd(long amount) { return BigDecimal.valueOf(amount); }
    private static SeatType type(int id, String name, int span, String surcharge) {
        SeatType type = new SeatType();
        type.setId(id); type.setTypeName(name); type.setSeatSpan(span);
        type.setDefaultSurcharge(surcharge == null ? null : new BigDecimal(surcharge));
        return type;
    }

    @Test
    void dayAndTimeOfTheShowDecideTheStandardSeatPrice() {
        assertEquals(vnd(65000), pricing.standardPrice(LocalDateTime.of(2026, 12, 5, 9, 0), "2D"));   // Thứ Bảy, suất sáng
        assertEquals(vnd(80000), pricing.standardPrice(LocalDateTime.of(2026, 12, 8, 19, 0), "2D"));  // Thứ Ba
        assertEquals(vnd(95000), pricing.standardPrice(LocalDateTime.of(2026, 12, 4, 19, 0), "2D"));  // Thứ Sáu
        assertEquals(vnd(70000), pricing.standardPrice(LocalDateTime.of(2026, 12, 8, 22, 30), "2D")); // Thứ Ba, suất khuya
    }

    @Test
    void holidaysArePricedLikeWeekendsAndCanBeConfiguredPerYear() {
        LocalDateTime nationalDay = LocalDateTime.of(2026, 9, 2, 19, 0); // Thứ Tư, Quốc khánh
        assertEquals(vnd(95000), pricing.standardPrice(nationalDay, "2D"));
        assertTrue(pricing.rules(nationalDay, "2D").get(0).startsWith("Ngày lễ 02/09"));

        LocalDateTime lunarNewYear = LocalDateTime.of(2027, 2, 9, 19, 0); // Thứ Ba
        assertEquals(vnd(80000), pricing.standardPrice(lunarNewYear, "2D"));
        pricing.holidays = List.of("2027-02-09");
        assertEquals(vnd(95000), pricing.standardPrice(lunarNewYear, "2D"));
    }

    @Test
    void threeDimensionalShowsAddTheirSurchargeOnTopOfEveryOtherRule() {
        LocalDateTime saturdayLate = LocalDateTime.of(2026, 12, 5, 22, 15);
        assertEquals(vnd(115000), pricing.standardPrice(saturdayLate, "3d")); // 95.000 − 10.000 + 30.000
        assertEquals(List.of("Thứ Sáu – Chủ nhật: 95.000đ", "Suất khuya (từ 22:00): −10.000đ", "Phim 3D: +30.000đ"),
                pricing.rules(saturdayLate, "3D").subList(0, 3));
        var error = assertThrows(ResponseStatusException.class, () -> pricing.standardPrice(saturdayLate, "4DX"));
        assertEquals(HttpStatus.BAD_REQUEST, error.getStatusCode());
        assertEquals("2D", TicketPricing.normalizeFormat(null));
    }

    @Test
    void vipAndCoupleSeatsAreNeverPricedLikeAStandardSeat() {
        var quote = pricing.quote(LocalDateTime.of(2026, 12, 4, 19, 0), null, List.of(
                type(3, "COUPLE", 2, "20000"), type(1, "STANDARD", 1, "0"), type(2, "VIP", 1, "20000"), type(4, "SWEETBOX", 2, null)));
        assertEquals("2D", quote.format());
        assertEquals(vnd(95000), quote.standardPrice());
        assertEquals(List.of(1, 2, 3, 4), quote.seatPrices().stream().map(TicketPricing.SeatPrice::seatTypeId).toList());
        assertEquals(List.of(vnd(95000), vnd(115000), vnd(210000), vnd(190000)),
                quote.seatPrices().stream().map(TicketPricing.SeatPrice::price).toList());
    }

    @Test
    void legacyZeroSurchargesAreRepairedOnlyWhenBothVipAndCoupleAreZero() {
        SeatType vip = type(2, "VIP", 1, "0"), couple = type(3, "COUPLE", 2, "0.00");
        assertTrue(TicketPricing.repairLegacyZeroSurcharges(vip, couple));
        assertEquals(new BigDecimal("20000"), vip.getDefaultSurcharge());
        assertEquals(new BigDecimal("20000"), couple.getDefaultSurcharge());

        SeatType chosenVip = type(2, "VIP", 1, "0"), chosenCouple = type(3, "COUPLE", 2, "50000"); // Admin đã chọn
        assertFalse(TicketPricing.repairLegacyZeroSurcharges(chosenVip, chosenCouple));
        assertEquals(0, chosenVip.getDefaultSurcharge().signum());
    }
}
