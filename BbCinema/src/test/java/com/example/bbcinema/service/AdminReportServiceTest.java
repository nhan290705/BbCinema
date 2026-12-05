package com.example.bbcinema.service;

import com.example.bbcinema.service.AdminReportService.GroupBy;
import org.junit.jupiter.api.Test;
import org.springframework.web.server.ResponseStatusException;

import java.time.*;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.mock;

/** Cách chia mốc thời gian của báo cáo doanh thu và kiểm tra tham số. */
class AdminReportServiceTest {
    @Test
    void everyDayWeekAndMonthOfTheRangeIsABucketEvenWithoutSales() {
        LocalDate from = LocalDate.of(2026, 11, 28), to = LocalDate.of(2026, 12, 4); // Thứ Bảy → Thứ Sáu
        assertEquals(7, AdminReportService.buckets(from, to, GroupBy.DAY).size());
        assertEquals(List.of(LocalDate.of(2026, 11, 23), LocalDate.of(2026, 11, 30)), AdminReportService.buckets(from, to, GroupBy.WEEK));
        assertEquals(List.of(LocalDate.of(2026, 11, 1), LocalDate.of(2026, 12, 1)), AdminReportService.buckets(from, to, GroupBy.MONTH));
        assertEquals(LocalDate.of(2026, 11, 30), AdminReportService.bucketStart(LocalDate.of(2026, 12, 6), GroupBy.WEEK)); // Chủ nhật
        assertEquals(LocalDate.of(2026, 2, 28), AdminReportService.bucketEnd(LocalDate.of(2026, 2, 1), GroupBy.MONTH));
    }

    @Test
    void occupancyIsUnknownWithoutSeatsAndRoundedOtherwise() {
        assertNull(AdminReportService.ratio(0, 0));
        assertEquals(0.3333, AdminReportService.ratio(1, 3));
    }

    @Test
    void invalidRangesAreRefusedInVietnamese() {
        var service = new AdminReportService(mock(jakarta.persistence.EntityManager.class),
                Clock.fixed(Instant.parse("2026-12-04T03:00:00Z"), ZoneId.of("Asia/Ho_Chi_Minh")));
        var reversed = assertThrows(ResponseStatusException.class,
                () -> service.revenue(LocalDate.of(2026, 12, 5), LocalDate.of(2026, 12, 4), GroupBy.DAY, null));
        assertEquals("Ngày bắt đầu phải trước hoặc bằng ngày kết thúc", reversed.getReason());
        assertThrows(ResponseStatusException.class,
                () -> service.revenue(LocalDate.of(2025, 1, 1), LocalDate.of(2026, 12, 4), GroupBy.MONTH, null));
    }
}
