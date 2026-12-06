package com.example.bbcinema;

import com.example.bbcinema.config.PasswordConfig;
import com.example.bbcinema.controller.ApiExceptionHandler;
import com.example.bbcinema.controller.ManagerOperationsController;
import com.example.bbcinema.dto.SeatLayoutDtos.LayoutResponse;
import com.example.bbcinema.dto.SeatLayoutDtos.SaveLayoutRequest;
import com.example.bbcinema.enums.AuditoriumStatus;
import com.example.bbcinema.security.SecurityConfig;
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
import org.springframework.web.servlet.config.annotation.EnableWebMvc;

import java.util.List;
import java.util.Map;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

/** Manager seat-map endpoints: only a manager, with CSRF on writes; the cinema check itself is in BookingDatabaseTest. */
@SpringJUnitConfig(ManagerSeatLayoutApiTest.Config.class)
@WebAppConfiguration
class ManagerSeatLayoutApiTest {
    @Configuration
    @EnableWebMvc
    @EnableWebSecurity
    @Import({SecurityConfig.class, PasswordConfig.class, ManagerOperationsController.class, ApiExceptionHandler.class})
    static class Config {
        @Bean ObjectMapper mapper() { return new ObjectMapper().findAndRegisterModules(); }
        @Bean UserDetailsService users() { return new InMemoryUserDetailsManager(); }
    }

    private static final String ROOM = "/api/manager/management/rooms/7";
    private static final LayoutResponse LAYOUT = new LayoutResponse(7L, 3L, "Rạp", "Phòng 1", 4, 6, AuditoriumStatus.ACTIVE,
            "a".repeat(64), true, null, null, List.of());

    @org.springframework.test.context.bean.override.mockito.MockitoBean ManagerOperationsService service;
    @Autowired WebApplicationContext context;
    @Autowired ObjectMapper mapper;
    MockMvc mvc;

    @BeforeEach
    void setup() {
        reset(service);
        mvc = MockMvcBuilders.webAppContextSetup(context).apply(springSecurity()).build();
        when(service.roomLayout(anyString(), eq(7L))).thenReturn(LAYOUT);
        when(service.saveRoomLayout(anyString(), eq(7L), any(SaveLayoutRequest.class))).thenReturn(LAYOUT);
        when(service.copyRoomLayout(anyString(), eq(7L), anyString())).thenReturn(LAYOUT);
    }

    @Test
    void managerOpensSavesAndCopiesARoomLayout() throws Exception {
        mvc.perform(get(ROOM + "/layout").with(user("ql@example.test").roles("MANAGER")))
                .andExpect(status().isOk()).andExpect(jsonPath("$.auditoriumName").value("Phòng 1"));
        mvc.perform(put(ROOM + "/layout").with(user("ql@example.test").roles("MANAGER")).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON).content(mapper.writeValueAsString(body())))
                .andExpect(status().isOk());
        mvc.perform(post(ROOM + "/copy-layout").with(user("ql@example.test").roles("MANAGER")).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON).content("{\"name\":\"Phòng 1 (bản sao)\"}"))
                .andExpect(status().isCreated());
        verify(service).saveRoomLayout(eq("ql@example.test"), eq(7L), any(SaveLayoutRequest.class));
        verify(service).copyRoomLayout("ql@example.test", 7L, "Phòng 1 (bản sao)");
    }

    @Test
    void otherRolesMissingCsrfAndInvalidLayoutsAreRejectedBeforeTheService() throws Exception {
        for (String role : List.of("ADMIN", "STAFF", "CUSTOMER")) {
            mvc.perform(get(ROOM + "/layout").with(user("x@example.test").roles(role))).andExpect(status().isForbidden());
        }
        mvc.perform(put(ROOM + "/layout").with(user("ql@example.test").roles("MANAGER"))
                        .contentType(MediaType.APPLICATION_JSON).content(mapper.writeValueAsString(body())))
                .andExpect(status().isForbidden());
        mvc.perform(put(ROOM + "/layout").with(user("ql@example.test").roles("MANAGER")).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON).content("{\"revision\":\"cu\",\"totalRows\":0,\"totalCols\":6,\"seats\":[]}"))
                .andExpect(status().isBadRequest());
        mvc.perform(post(ROOM + "/copy-layout").with(user("ql@example.test").roles("MANAGER")).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON).content("{\"name\":\" \"}"))
                .andExpect(status().isBadRequest());
        verifyNoInteractions(service);
    }

    private Map<String, Object> body() {
        return Map.of("revision", "a".repeat(64), "totalRows", 4, "totalCols", 6,
                "settings", Map.of("seatWidth", 38, "seatHeight", 36, "columnGap", 7, "rowGap", 7, "screenPosition", "TOP"),
                "seats", List.of(Map.of("rowLabel", "A", "colNumber", 1, "gridX", 0, "gridY", 0, "seatTypeId", 1, "widthUnits", 1, "status", "AVAILABLE")));
    }
}
