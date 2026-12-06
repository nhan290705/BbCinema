package com.example.bbcinema;

import com.example.bbcinema.config.PasswordConfig;
import com.example.bbcinema.controller.ApiExceptionHandler;
import com.example.bbcinema.controller.ManagerOperationsController;
import com.example.bbcinema.dto.ShowtimeDtos.ShowtimeResponse;
import com.example.bbcinema.enums.ShowtimeStatus;
import com.example.bbcinema.security.SecurityConfig;
import com.example.bbcinema.service.CatalogApprovalService;
import com.example.bbcinema.service.ManagerOperationsService;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.provisioning.InMemoryUserDetailsManager;
import org.springframework.test.context.junit.jupiter.SpringJUnitConfig;
import org.springframework.test.context.web.WebAppConfiguration;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.web.servlet.config.annotation.EnableWebMvc;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

/** Quản lý sửa/dời suất và dời/giao lại ca trực tiếp; luồng "đề xuất giờ mới chờ Admin duyệt" đã bỏ. Quy tắc nghiệp vụ nằm ở BookingDatabaseTest. */
@SpringJUnitConfig(ManagerShowtimeEditApiTest.Config.class)
@WebAppConfiguration
class ManagerShowtimeEditApiTest {
    @Configuration
    @EnableWebMvc
    @EnableWebSecurity
    @Import({SecurityConfig.class, PasswordConfig.class, ManagerOperationsController.class, ApiExceptionHandler.class})
    static class Config {
        @Bean ObjectMapper mapper() { return new ObjectMapper().findAndRegisterModules(); }
        @Bean UserDetailsService users() { return new InMemoryUserDetailsManager(); }
    }

    private static final String SHOWTIME = "/api/manager/management/showtimes/9";
    private static final LocalDateTime START = LocalDateTime.of(2030, 1, 2, 19, 30);
    private static final ShowtimeResponse SAVED = new ShowtimeResponse(9L, 4L, "Phim", null, 120, "P", 3L, "Rạp", 7L, "Phòng 1",
            START, START.plusHours(2), new BigDecimal("90000"), ShowtimeStatus.SCHEDULED, List.of(), "2D");

    @org.springframework.test.context.bean.override.mockito.MockitoBean ManagerOperationsService service;
    @Autowired WebApplicationContext context;
    MockMvc mvc;

    @BeforeEach
    void setup() {
        reset(service);
        mvc = MockMvcBuilders.webAppContextSetup(context).apply(springSecurity()).build();
        when(service.editShowtime(anyString(), eq(9L), anyLong(), anyLong(), any(LocalDateTime.class), any(), any(), any())).thenReturn(SAVED);
    }

    @Test
    void managerSavesTheNewTimeDirectly() throws Exception {
        mvc.perform(put(SHOWTIME).with(user("ql@example.test").roles("MANAGER")).with(csrf()).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"movieId\":4,\"auditoriumId\":7,\"startTime\":\"2030-01-02T19:30:00\"}"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.id").value(9)).andExpect(jsonPath("$.auditoriumName").value("Phòng 1"));
        // Giá và định dạng để trống = giữ như cũ.
        verify(service).editShowtime("ql@example.test", 9L, 4L, 7L, START, null, null, null);
        mvc.perform(put(SHOWTIME).with(user("ql@example.test").roles("MANAGER")).with(csrf()).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"movieId\":4,\"auditoriumId\":7,\"startTime\":\"2030-01-02T19:30:00\",\"basePrice\":85000,\"format\":\"3D\",\"reason\":\"Dời\"}"))
                .andExpect(status().isOk());
        verify(service).editShowtime("ql@example.test", 9L, 4L, 7L, START, new BigDecimal("85000"), "3D", "Dời");
    }

    @Test
    void otherRolesMissingCsrfAndInvalidInputNeverReachTheService() throws Exception {
        String body = "{\"movieId\":4,\"auditoriumId\":7,\"startTime\":\"2030-01-02T19:30:00\"}";
        for (String role : List.of("ADMIN", "STAFF", "CUSTOMER")) {
            mvc.perform(put(SHOWTIME).with(user("x@example.test").roles(role)).with(csrf())
                    .contentType(MediaType.APPLICATION_JSON).content(body)).andExpect(status().isForbidden());
        }
        mvc.perform(put(SHOWTIME).with(user("ql@example.test").roles("MANAGER")).contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isForbidden());
        for (String invalid : List.of("{\"movieId\":4,\"auditoriumId\":7}", body.replace("}", ",\"basePrice\":-1}"),
                body.replace("}", ",\"format\":\"4D\"}"), body.replace("}", ",\"reason\":\"" + "x".repeat(1001) + "\"}"))) {
            mvc.perform(put(SHOWTIME).with(user("ql@example.test").roles("MANAGER")).with(csrf())
                    .contentType(MediaType.APPLICATION_JSON).content(invalid)).andExpect(status().isBadRequest());
        }
        verifyNoInteractions(service);
    }

    @Test
    void movingAShiftMayHandItToAnotherEmployee() throws Exception {
        String body = "{\"start\":\"2030-01-02T08:00:00\",\"end\":\"2030-01-02T12:00:00\",\"reason\":\"Đổi người\"";
        mvc.perform(put("/api/manager/management/shifts/5").with(user("ql@example.test").roles("MANAGER")).with(csrf())
                .contentType(MediaType.APPLICATION_JSON).content(body + ",\"staffId\":12}")).andExpect(status().isOk());
        verify(service).moveShift("ql@example.test", 5L, LocalDateTime.of(2030, 1, 2, 8, 0), LocalDateTime.of(2030, 1, 2, 12, 0), "Đổi người", 12L);
        mvc.perform(put("/api/manager/management/shifts/5").with(user("ql@example.test").roles("MANAGER")).with(csrf())
                .contentType(MediaType.APPLICATION_JSON).content(body + "}")).andExpect(status().isOk());
        verify(service).moveShift("ql@example.test", 5L, LocalDateTime.of(2030, 1, 2, 8, 0), LocalDateTime.of(2030, 1, 2, 12, 0), "Đổi người", null);
        mvc.perform(put("/api/manager/management/shifts/5").with(user("ql@example.test").roles("MANAGER")).with(csrf())
                .contentType(MediaType.APPLICATION_JSON).content(body + ",\"staffId\":0}")).andExpect(status().isBadRequest());
        verifyNoMoreInteractions(service);
    }

    @Test
    void managersNoLongerProposeShowtimesToTheAdmin() {
        // Bị từ chối trước khi chạm tới CSDL: Quản lý tự tạo suất ở mục Lịch chiếu.
        var approvals = new CatalogApprovalService(null, null, null, null, null, null, null, null, null);
        var error = assertThrows(ResponseStatusException.class,
                () -> approvals.propose("ql@example.test", CatalogApprovalService.Kind.SHOWTIME, "Thêm suất"));
        assertEquals(400, error.getStatusCode().value());
    }

    @Test
    void scheduleProposalEndpointsAreGone() throws Exception {
        mvc.perform(get("/api/manager/management/proposals").with(user("ql@example.test").roles("MANAGER")))
                .andExpect(status().isNotFound());
        mvc.perform(get("/api/admin/schedule-proposals").with(user("admin@example.test").roles("ADMIN")))
                .andExpect(status().isNotFound());
        verifyNoInteractions(service);
    }
}
