package com.example.bbcinema.service;

import com.example.bbcinema.enums.UserStatus;
import com.example.bbcinema.model.user.User;
import com.example.bbcinema.repository.NotificationRepository;
import com.example.bbcinema.repository.UserRepository;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.web.server.ResponseStatusException;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneId;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

/** "Quên mật khẩu" must be demonstrable on a machine without SMTP, and must still email the code when SMTP exists. */
class PasswordResetDemoModeTest {
    private final UserRepository users = mock(UserRepository.class);
    private final CustomerMessages messages = mock(CustomerMessages.class);
    private final BCryptPasswordEncoder encoder = new BCryptPasswordEncoder(4);
    private final Clock clock = Clock.fixed(Instant.parse("2026-12-04T03:00:00Z"), ZoneId.of("Asia/Ho_Chi_Minh"));
    private final CustomerAccountService service =
            new CustomerAccountService(users, mock(NotificationRepository.class), encoder, messages, clock);
    private final User account = new User();

    PasswordResetDemoModeTest() {
        account.setId(1L);
        account.setEmail("khach@example.test");
        account.setStatus(UserStatus.ACTIVE);
        when(users.lockByEmail("khach@example.test")).thenReturn(Optional.of(account));
        when(users.lockByEmail("khong-co@example.test")).thenReturn(Optional.empty());
    }

    @Test
    void withoutSmtpTheOtpIsReturnedForTheScreenAndStillVerifiesOnce() {
        when(messages.mailEnabled()).thenReturn(false);

        var result = service.requestReset("khach@example.test");

        assertTrue(result.demoMode());
        assertTrue(result.demoCode().matches("[0-9]{6}"));
        assertEquals(10, result.validMinutes());
        verify(messages, never()).passwordResetOtp(anyString(), anyString(), anyLong());
        assertTrue(encoder.matches(result.demoCode(), account.getPasswordOtpHash()), "only the hash is stored");
        String token = service.verifyResetOtp("khach@example.test", result.demoCode());
        assertEquals(72, token.length());
        assertThrows(ResponseStatusException.class, () -> service.verifyResetOtp("khach@example.test", result.demoCode()));
    }

    @Test
    void demoModeGivesNoCodeForUnknownEmailOrWithinTheResendCooldown() {
        when(messages.mailEnabled()).thenReturn(false);

        assertNull(service.requestReset("khong-co@example.test").demoCode());
        assertNotNull(service.requestReset("khach@example.test").demoCode());
        var again = service.requestReset("khach@example.test");
        assertTrue(again.demoMode());
        assertNull(again.demoCode());
    }

    @Test
    void withSmtpTheCodeIsEmailedAndNeverReturned() {
        when(messages.mailEnabled()).thenReturn(true);

        var result = service.requestReset("khach@example.test");

        assertFalse(result.demoMode());
        assertNull(result.demoCode());
        verify(messages).passwordResetOtp(eq("khach@example.test"), matches("[0-9]{6}"), eq(10L));
    }

    @Test
    void demoModeCanBeTurnedOffToRefuseResetsWithoutSmtp() {
        when(messages.mailEnabled()).thenReturn(false);
        ReflectionTestUtils.setField(service, "demoOtpEnabled", false);

        var error = assertThrows(ResponseStatusException.class, () -> service.requestReset("khach@example.test"));
        assertEquals(HttpStatus.SERVICE_UNAVAILABLE, error.getStatusCode());
        assertNull(account.getPasswordOtpHash());
    }
}
