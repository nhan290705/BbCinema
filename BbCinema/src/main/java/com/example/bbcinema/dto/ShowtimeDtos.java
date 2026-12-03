package com.example.bbcinema.dto;

import com.example.bbcinema.enums.ShowtimeStatus;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

public final class ShowtimeDtos {
    private ShowtimeDtos() {}

    public record PriceInput(@NotNull @Positive Integer seatTypeId,
                             @NotNull @DecimalMin("0") @Digits(integer = 10, fraction = 2) BigDecimal price) {}

    public record ShowtimeRequest(
            @NotNull @Positive Long movieId,
            @NotNull @Positive Long cinemaId,
            @NotNull @Positive Long auditoriumId,
            @NotNull LocalDateTime startTime,
            @NotNull @DecimalMin("0") @Digits(integer = 10, fraction = 2) BigDecimal basePrice,
            @NotEmpty @Size(max = 100) List<@NotNull @Valid PriceInput> prices) {}

    public record StatusRequest(@NotNull ShowtimeStatus status) {}
    public record PriceResponse(Integer seatTypeId, String seatTypeName, Integer seatSpan, BigDecimal price) {}

    public record ShowtimeResponse(Long id, Long movieId, String movieTitle, String posterUrl,
                                    Integer durationMinutes, String ageRating, Long cinemaId, String cinemaName,
                                    Long auditoriumId, String auditoriumName, LocalDateTime startTime,
                                    LocalDateTime endTime, BigDecimal basePrice, ShowtimeStatus status,
                                    List<PriceResponse> prices) {}


    public record ShowtimePage(List<ShowtimeResponse> items, long totalElements, int totalPages, int page, int size) {}


    // Toàn bộ dữ liệu của popup lịch chiếu.
    public record MovieScheduleResponse(
            Long movieId,
            String movieTitle,
            Long cinemaId,
            String cinemaName,
            List<ScheduleDateResponse> dates
    ) {
    }

    // Một ngày tương ứng với một tab trên giao diện.
    public record ScheduleDateResponse(
            LocalDate date,
            List<ShowtimeGroupResponse> groups
    ) {
    }

    // Nhóm suất chiếu có cùng định dạng và hình thức ngôn ngữ.
    public record ShowtimeGroupResponse(
            String format,
            String languageType,
            List<ShowtimeItemResponse> showtimes
    ) {
    }

    // Một nút giờ chiếu.
    public record ShowtimeItemResponse(
            Long showtimeId,
            Long auditoriumId,
            String auditoriumName,
            LocalDateTime startTime,
            int availableSeats,
            boolean lateNight
    ) {
    }
}
