package com.example.bbcinema.controller;

import com.example.bbcinema.enums.*;
import com.example.bbcinema.dto.ShowtimeDtos.ShowtimeRequest;
import com.example.bbcinema.dto.ShowtimeDtos.ShowtimeResponse;
import com.example.bbcinema.dto.ShowtimeDtos.StatusRequest;
import com.example.bbcinema.dto.SeatLayoutDtos.LayoutResponse;
import com.example.bbcinema.dto.SeatLayoutDtos.SaveLayoutRequest;
import com.example.bbcinema.service.ManagerOperationsService;
import com.example.bbcinema.service.ManagerOperationsService.*;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import org.springframework.http.*;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;

import java.math.BigDecimal;
import java.time.*;
import java.util.List;
import java.util.Objects;

@RestController
public class ManagerOperationsController {
    private static final String MANAGER = "/api/manager/management";
    private final ManagerOperationsService service;

    public ManagerOperationsController(ManagerOperationsService service) { this.service = service; }

    /** staffId để trống = giữ nhân viên hiện tại. */
    public record ShiftMove(@NotNull LocalDateTime start, @NotNull LocalDateTime end,
                           @NotBlank @Size(max = 1000) String reason, @Positive Long staffId) {}
    public record CloseShift(@NotNull @DecimalMin("0") @Digits(integer = 10, fraction = 2) BigDecimal opening,
                             @NotNull @DecimalMin("0") @Digits(integer = 10, fraction = 2) BigDecimal actual,
                             @Size(max = 1000) String note) {}
    public record ShiftAbsence(@NotBlank @Size(max = 1000) String reason) {}
    public record SeatInput(@NotNull SeatStatus status, @NotBlank @Size(max = 1000) String reason) {}
    public record RoomInput(@NotNull AuditoriumStatus status, @NotBlank @Size(max = 1000) String reason) {}
    public record RoomCreate(@NotBlank @Size(max = 100) String name, @NotNull @Min(1) @Max(100) Integer rows,
                             @NotNull @Min(1) @Max(100) Integer cols, @NotNull @Positive Integer defaultSeatTypeId) {}
    public record RoomNameInput(@NotBlank @Size(max = 100) String name) {}
    public record RoomCopyInput(@NotBlank @Size(max = 100) String name) {}
    /** basePrice/format để trống = giữ như cũ; reason bắt buộc khi suất đã có vé (kiểm tra ở service). */
    public record ShowtimeEdit(@NotNull @Positive Long movieId, @NotNull @Positive Long auditoriumId, @NotNull LocalDateTime startTime,
                               @DecimalMin("0") @Digits(integer = 10, fraction = 2) BigDecimal basePrice,
                               @Pattern(regexp = "(?i)\\s*(2D|3D)\\s*", message = "Định dạng phim chỉ nhận 2D hoặc 3D") String format,
                               @Size(max = 1000) String reason) {}
    public record EmployeeCreate(@NotBlank @Size(max = 100) String name, @NotBlank @Email @Size(max = 120) String email,
                                 @NotBlank @Pattern(regexp = "^0[0-9]{9}$") String phone,
                                 @NotBlank @Size(min = 8, max = 72) String password,
                                 @NotBlank @Size(max = 80) String position) {}
    public record EmployeeUpdate(@NotBlank @Size(max = 100) String name,
                                 @NotBlank @Pattern(regexp = "^0[0-9]{9}$") String phone,
                                 @NotBlank @Size(max = 80) String position) {}
    public record EmployeeStatus(@NotNull UserStatus status) {}
    public record StockInput(@Min(-100000) @Max(100000) int delta, @NotBlank String saleStatus,
                             @NotBlank @Size(max = 1000) String reason) {}
    public record MaintenanceCreate(@Positive Long roomId, @NotBlank @Size(max = 1000) String description) {}
    public record MaintenanceUpdate(@NotBlank String status,
                                    @NotNull @DecimalMin("0") @Digits(integer = 10, fraction = 2) BigDecimal cost,
                                    @Size(max = 1000) String note) {}

    @GetMapping(MANAGER + "/overview")
    public Overview overview(Authentication auth, @RequestParam(required = false) LocalDate date) {
        return service.overview(auth.getName(), date);
    }

    @GetMapping(MANAGER + "/employees")
    public List<EmployeeView> employees(Authentication auth) { return service.employees(auth.getName()); }

    @PostMapping(MANAGER + "/employees")
    @ResponseStatus(HttpStatus.CREATED)
    public EmployeeView createEmployee(Authentication auth, @Valid @RequestBody EmployeeCreate input) {
        return service.createEmployee(auth.getName(), input.name(), input.email(), input.phone(), input.password(), input.position());
    }

    @PutMapping(MANAGER + "/employees/{id}")
    public EmployeeView updateEmployee(Authentication auth, @PathVariable Long id, @Valid @RequestBody EmployeeUpdate input) {
        return service.updateEmployee(auth.getName(), id, input.name(), input.phone(), input.position());
    }

    @PatchMapping(MANAGER + "/employees/{id}/status")
    public EmployeeView employeeStatus(Authentication auth, @PathVariable Long id, @Valid @RequestBody EmployeeStatus input) {
        return service.setEmployeeStatus(auth.getName(), id, input.status());
    }

    @GetMapping(MANAGER + "/employees/{id}/activity")
    public List<EmployeeActivity> employeeActivity(Authentication auth, @PathVariable Long id,
                                                    @RequestParam LocalDate from, @RequestParam LocalDate to) {
        return service.employeeActivity(auth.getName(), id, from, to);
    }

    @GetMapping(MANAGER + "/schedule")
    public List<Screening> schedule(Authentication auth, @RequestParam LocalDate from) {
        return service.schedule(auth.getName(), from);
    }

    @GetMapping(MANAGER + "/schedule/options")
    public ScheduleOptions scheduleOptions(Authentication auth) { return service.scheduleOptions(auth.getName()); }

    @PostMapping(MANAGER + "/showtimes")
    @ResponseStatus(HttpStatus.CREATED)
    public ShowtimeResponse createShowtime(Authentication auth, @Valid @RequestBody ShowtimeRequest input) {
        return service.createShowtime(auth.getName(), input);
    }

    @PutMapping(MANAGER + "/showtimes/{id}")
    public ShowtimeResponse editShowtime(Authentication auth, @PathVariable Long id, @Valid @RequestBody ShowtimeEdit input) {
        return service.editShowtime(auth.getName(), id, input.movieId(), input.auditoriumId(), input.startTime(),
                input.basePrice(), input.format(), input.reason());
    }

    @PatchMapping(MANAGER + "/showtimes/{id}/status")
    public ShowtimeResponse showtimeStatus(Authentication auth, @PathVariable Long id, @Valid @RequestBody StatusRequest input) {
        return service.updateShowtimeStatus(auth.getName(), id, input.status());
    }

    @GetMapping(MANAGER + "/checks")
    public List<Check> checks(Authentication auth, @RequestParam(required = false) Long showtime,
                              @RequestParam(required = false) String code) {
        return service.checks(auth.getName(), showtime, code);
    }

    @GetMapping(MANAGER + "/shifts")
    public List<ShiftDetails> shifts(Authentication auth, @RequestParam LocalDate from) {
        return service.weekShifts(auth.getName(), from);
    }

    @PutMapping(MANAGER + "/shifts/{id}")
    public ShiftDetails move(Authentication auth, @PathVariable Long id, @Valid @RequestBody ShiftMove input) {
        return service.moveShift(auth.getName(), id, input.start(), input.end(), input.reason(), input.staffId());
    }

    @PostMapping(MANAGER + "/shifts/{id}/close")
    public ShiftDetails close(Authentication auth, @PathVariable Long id, @Valid @RequestBody CloseShift input) {
        return service.closeShift(auth.getName(), id, input.opening(), input.actual(), input.note());
    }

    @PostMapping(MANAGER + "/shifts/{id}/absence")
    public ShiftDetails markAbsent(Authentication auth, @PathVariable Long id, @Valid @RequestBody ShiftAbsence input) {
        return service.markShiftAbsent(auth.getName(), id, input.reason());
    }

    @GetMapping(MANAGER + "/inventory")
    public List<Stock> inventory(Authentication auth) { return service.inventory(auth.getName()); }

    @PutMapping(MANAGER + "/inventory/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void stock(Authentication auth, @PathVariable Long id, @Valid @RequestBody StockInput input) {
        service.stock(auth.getName(), id, input.delta(), input.saleStatus(), input.reason());
    }

    @PostMapping(MANAGER + "/rooms")
    @ResponseStatus(HttpStatus.CREATED)
    public Room createRoom(Authentication auth, @Valid @RequestBody RoomCreate input) {
        return service.createRoom(auth.getName(), input.name(), input.rows(), input.cols(), input.defaultSeatTypeId());
    }

    @GetMapping(MANAGER + "/deliveries")
    public List<Delivery> deliveries(Authentication auth, @RequestParam(defaultValue = "false") boolean served) {
        return service.deliveries(auth.getName(), served);
    }

    @GetMapping(MANAGER + "/rooms")
    public List<Room> rooms(Authentication auth) { return service.rooms(auth.getName()); }

    @PutMapping(MANAGER + "/rooms/{id}/details")
    public Room renameRoom(Authentication auth, @PathVariable Long id, @Valid @RequestBody RoomNameInput input) {
        return service.renameRoom(auth.getName(), id, input.name());
    }

    @GetMapping(MANAGER + "/rooms/{id}/layout")
    public LayoutResponse layout(Authentication auth, @PathVariable Long id) { return service.roomLayout(auth.getName(), id); }

    @PutMapping(MANAGER + "/rooms/{id}/layout")
    public LayoutResponse saveLayout(Authentication auth, @PathVariable Long id, @Valid @RequestBody SaveLayoutRequest body) {
        return service.saveRoomLayout(auth.getName(), id, body);
    }

    @PostMapping(MANAGER + "/rooms/{id}/copy-layout")
    @ResponseStatus(HttpStatus.CREATED)
    public LayoutResponse copyLayout(Authentication auth, @PathVariable Long id, @Valid @RequestBody RoomCopyInput input) {
        return service.copyRoomLayout(auth.getName(), id, input.name());
    }

    @GetMapping(MANAGER + "/maintenance")
    public List<Maintenance> maintenance(Authentication auth) { return service.maintenance(auth.getName()); }

    @PostMapping(MANAGER + "/maintenance")
    @ResponseStatus(HttpStatus.CREATED)
    public Maintenance createMaintenance(Authentication auth, @Valid @RequestBody MaintenanceCreate input) {
        return service.createMaintenance(auth.getName(), input.roomId(), input.description());
    }

    @PutMapping(MANAGER + "/maintenance/{id}")
    public Maintenance updateMaintenance(Authentication auth, @PathVariable Long id, @Valid @RequestBody MaintenanceUpdate input) {
        return service.updateMaintenance(auth.getName(), id, input.status(), input.cost(), input.note());
    }

    @PutMapping(MANAGER + "/rooms/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void room(Authentication auth, @PathVariable Long id, @Valid @RequestBody RoomInput input) {
        service.setRoom(auth.getName(), id, input.status(), input.reason());
    }

    @GetMapping(MANAGER + "/rooms/{id}/seats")
    public List<SeatItem> seats(Authentication auth, @PathVariable Long id) { return service.seats(auth.getName(), id); }

    @GetMapping(MANAGER + "/seats/{id}/impact")
    public List<SeatImpact> impact(Authentication auth, @PathVariable Long id) { return service.seatImpact(auth.getName(), id); }

    @PutMapping(MANAGER + "/seats/{id}")
    public List<SeatImpact> seat(Authentication auth, @PathVariable Long id, @Valid @RequestBody SeatInput input) {
        return service.setSeat(auth.getName(), id, input.status(), input.reason());
    }

    @GetMapping(MANAGER + "/report/options")
    public ReportOptions reportOptions(Authentication auth, @RequestParam LocalDate from, @RequestParam LocalDate to) {
        return service.reportOptions(auth.getName(), from, to);
    }

    @GetMapping(MANAGER + "/report")
    public Report report(Authentication auth, @RequestParam LocalDate from, @RequestParam LocalDate to,
                         @RequestParam(required = false) Long shift, @RequestParam(required = false) Long film,
                         @RequestParam(required = false) Long room, @RequestParam(required = false) OrderChannel channel) {
        return service.report(auth.getName(), from, to, shift, film, room, channel);
    }

    @GetMapping(MANAGER + "/report/counter-revenue")
    public CounterRevenue counterRevenue(Authentication auth, @RequestParam LocalDate from, @RequestParam LocalDate to) {
        return service.counterRevenue(auth.getName(), from, to);
    }

    @GetMapping(MANAGER + "/report.csv")
    public ResponseEntity<String> csv(Authentication auth, @RequestParam LocalDate from, @RequestParam LocalDate to,
                  @RequestParam(required = false) Long shift, @RequestParam(required = false) Long film,
                  @RequestParam(required = false) Long room, @RequestParam(required = false) OrderChannel channel) {
        var report = service.report(auth.getName(), from, to, shift, film, room, channel);
        StringBuilder csv = new StringBuilder("\ufeffMã đơn,Phim,Phòng,Suất chiếu,Kênh,Nhân viên,Ca,Thanh toán lúc,Vé,Phương thức,Tổng tiền,Bắp nước,Giảm giá,Mô phỏng\r\n");
        for (ReportRow row : report.rows()) {
            append(csv, row.code(), row.film(), row.room(), row.start(), row.channel(), row.staff(), row.shiftId(),
                    row.paidAt(), row.tickets(), row.method(), row.amount(), row.products(), row.discount(), row.simulated() ? "Có" : "Không");
        }
        return ResponseEntity.ok().cacheControl(CacheControl.noStore())
                .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=bbcinema-report-" + from + ".csv")
                .contentType(MediaType.parseMediaType("text/csv;charset=UTF-8")).body(csv.toString());
    }

    private static void append(StringBuilder line, Object... values) {
        for (int i = 0; i < values.length; i++) {
            if (i > 0) line.append(',');
            String value = Objects.toString(values[i], "");
            String candidate = value.stripLeading();
            if (values[i] instanceof String && !candidate.isEmpty() && "=+-@".indexOf(candidate.charAt(0)) >= 0) value = "'" + value;
            line.append('"').append(value.replace("\"", "\"\"")).append('"');
        }
        line.append("\r\n");
    }

    @GetMapping(MANAGER + "/audit")
    public List<Entry> audit(Authentication auth, @RequestParam LocalDate from, @RequestParam LocalDate to,
                              @RequestParam(required = false) String action) {
        return service.audit(auth.getName(), from, to, action);
    }
}
