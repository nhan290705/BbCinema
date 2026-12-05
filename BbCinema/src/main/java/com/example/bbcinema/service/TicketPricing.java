package com.example.bbcinema.service;

import com.example.bbcinema.model.cinema.SeatType;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ResponseStatusException;

import java.math.BigDecimal;
import java.text.NumberFormat;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.MonthDay;
import java.util.*;

/**
 * Bảng giá vé gợi ý của BB Cinema, dùng chung cho Admin, Quản lý rạp và dữ liệu mẫu.
 * <p>
 * Giá ghế thường = giá theo khung giờ/ngày (suất sáng, ngày thường, cuối tuần &amp; ngày lễ) − giảm suất khuya + phụ thu 3D.
 * Giá một loại ghế = giá ghế thường × số ô ghế chiếm + phụ thu của loại ghế (VIP, ghế đôi…).
 * Giá cuối cùng vẫn được lưu theo từng suất trong {@code showtime_prices}: bảng này chỉ dùng để điền sẵn khi tạo suất,
 * người quản trị vẫn sửa được từng giá, và việc đổi bảng giá không làm thay đổi vé đã bán.
 * Mọi mức giá đọc từ {@code bbcinema.pricing.*} trong application.properties.
 */
@Component
public class TicketPricing {
    public static final String DEFAULT_FORMAT = "2D";
    public static final List<String> FORMATS = List.of("2D", "3D");

    @Value("${bbcinema.pricing.morning-price:65000}") long morningPrice = 65000;
    @Value("${bbcinema.pricing.morning-before-hour:12}") int morningBeforeHour = 12;
    @Value("${bbcinema.pricing.weekday-price:80000}") long weekdayPrice = 80000;
    @Value("${bbcinema.pricing.weekend-price:95000}") long weekendPrice = 95000;
    @Value("${bbcinema.pricing.late-from-hour:22}") int lateFromHour = 22;
    @Value("${bbcinema.pricing.late-discount:10000}") long lateDiscount = 10000;
    @Value("${bbcinema.pricing.surcharge-3d:30000}") long surcharge3d = 30000;
    /** Ngày lễ tính giá cuối tuần: "MM-dd" lặp lại hằng năm hoặc "yyyy-MM-dd" cho một ngày cụ thể (ví dụ Tết âm lịch). */
    @Value("${bbcinema.pricing.holidays:01-01,04-30,05-01,09-02}") List<String> holidays = List.of("01-01", "04-30", "05-01", "09-02");

    /** Phụ thu mặc định của các loại ghế có sẵn. */
    public static final Map<String, BigDecimal> DEFAULT_SURCHARGES = Map.of(
            "STANDARD", BigDecimal.ZERO, "VIP", new BigDecimal("20000"), "COUPLE", new BigDecimal("20000"));

    /**
     * Phiên bản trước tạo VIP và COUPLE với phụ thu 0 nên suất do Quản lý tạo bán ghế VIP/đôi bằng giá ghế thường.
     * Chỉ sửa khi CẢ HAI đều đang là 0 (trạng thái do lỗi cũ); khi Admin đã đặt phụ thu khác 0 cho một trong hai loại
     * thì không đụng tới. Giá của các suất đã tạo nằm trong showtime_prices nên không đổi. Trả về true nếu đã sửa.
     */
    public static boolean repairLegacyZeroSurcharges(SeatType vip, SeatType couple) {
        if (vip == null || couple == null || !isZero(vip.getDefaultSurcharge()) || !isZero(couple.getDefaultSurcharge())) return false;
        vip.setDefaultSurcharge(DEFAULT_SURCHARGES.get("VIP"));
        couple.setDefaultSurcharge(DEFAULT_SURCHARGES.get("COUPLE"));
        return true;
    }
    private static boolean isZero(BigDecimal value) { return value == null || value.signum() == 0; }

    public record SeatPrice(Integer seatTypeId, String seatTypeName, Integer seatSpan, BigDecimal price) {}
    public record Quote(String format, BigDecimal standardPrice, List<String> rules, List<SeatPrice> seatPrices) {}

    /** "2d", " 3D " → "2D"/"3D"; để trống → 2D; định dạng khác bị từ chối. */
    public static String normalizeFormat(String format) {
        if (format == null || format.isBlank()) return DEFAULT_FORMAT;
        String value = format.trim().toUpperCase(Locale.ROOT);
        if (!FORMATS.contains(value)) throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Định dạng phim chỉ nhận 2D hoặc 3D");
        return value;
    }

    public BigDecimal standardPrice(LocalDateTime start, String format) {
        long price = start.getHour() < morningBeforeHour ? morningPrice : highDemand(start.toLocalDate()) ? weekendPrice : weekdayPrice;
        if (start.getHour() >= lateFromHour) price -= lateDiscount;
        if ("3D".equals(normalizeFormat(format))) price += surcharge3d;
        return BigDecimal.valueOf(Math.max(0, price));
    }

    /** Giá cho cả chỗ ngồi: ghế đôi chiếm 2 ô nên = 2 × giá ghế thường + phụ thu ghế đôi. */
    public static BigDecimal seatPrice(BigDecimal standardPrice, SeatType type) {
        int span = type.getSeatSpan() == null ? 1 : Math.max(1, type.getSeatSpan());
        BigDecimal surcharge = type.getDefaultSurcharge() == null ? BigDecimal.ZERO : type.getDefaultSurcharge();
        return standardPrice.multiply(BigDecimal.valueOf(span)).add(surcharge);
    }

    public Quote quote(LocalDateTime start, String format, Collection<SeatType> types) {
        String normalized = normalizeFormat(format);
        BigDecimal standard = standardPrice(start, normalized);
        List<SeatPrice> seatPrices = types.stream().sorted(Comparator.comparing(SeatType::getId))
                .map(type -> new SeatPrice(type.getId(), type.getTypeName(), type.getSeatSpan(), seatPrice(standard, type))).toList();
        return new Quote(normalized, standard, rules(start, normalized), seatPrices);
    }

    /** Diễn giải bằng tiếng Việt từng quy tắc đã áp dụng, hiển thị cạnh nút "Tính theo bảng giá". */
    public List<String> rules(LocalDateTime start, String format) {
        List<String> rules = new ArrayList<>();
        LocalDate date = start.toLocalDate();
        if (start.getHour() < morningBeforeHour) rules.add("Suất sáng (trước " + morningBeforeHour + ":00): " + money(morningPrice));
        else if (holiday(date)) rules.add("Ngày lễ " + String.format("%02d/%02d", date.getDayOfMonth(), date.getMonthValue()) + ": " + money(weekendPrice));
        else if (weekend(date)) rules.add("Thứ Sáu – Chủ nhật: " + money(weekendPrice));
        else rules.add("Thứ Hai – Thứ Năm: " + money(weekdayPrice));
        if (start.getHour() >= lateFromHour) rules.add("Suất khuya (từ " + lateFromHour + ":00): −" + money(lateDiscount));
        if ("3D".equals(normalizeFormat(format))) rules.add("Phim 3D: +" + money(surcharge3d));
        rules.add("Ghế VIP/ghế đôi: giá ghế thường × số ô + phụ thu của loại ghế");
        return rules;
    }

    private boolean highDemand(LocalDate date) { return weekend(date) || holiday(date); }
    private static boolean weekend(LocalDate date) {
        DayOfWeek day = date.getDayOfWeek();
        return day == DayOfWeek.FRIDAY || day == DayOfWeek.SATURDAY || day == DayOfWeek.SUNDAY;
    }
    private boolean holiday(LocalDate date) {
        for (String value : holidays) {
            String day = value.trim();
            if (day.isEmpty()) continue;
            if (day.length() == 5 ? MonthDay.parse("--" + day).equals(MonthDay.from(date)) : LocalDate.parse(day).equals(date)) return true;
        }
        return false;
    }
    private static String money(long amount) {
        return NumberFormat.getIntegerInstance(Locale.forLanguageTag("vi-VN")).format(amount) + "đ";
    }
}
