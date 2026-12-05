package com.example.bbcinema.service;

import com.example.bbcinema.enums.UserStatus;
import com.example.bbcinema.model.user.User;
import com.example.bbcinema.repository.NotificationRepository;
import com.example.bbcinema.repository.UserRepository;
import org.springframework.data.domain.PageRequest;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.time.Clock;
import java.time.LocalDateTime;
import java.util.HexFormat;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

@Service
@Transactional
public class CustomerAccountService {
    private static final SecureRandom OTP_RANDOM = new SecureRandom();
    private static final int OTP_MINUTES = 10;
    private static final int OTP_ATTEMPTS = 5;
    private static final org.slf4j.Logger LOG = org.slf4j.LoggerFactory.getLogger(CustomerAccountService.class);

    @org.springframework.beans.factory.annotation.Value("${bbcinema.password-reset.demo-otp:true}")
    private boolean demoOtpEnabled = true;

    private final UserRepository users;
    private final NotificationRepository notifications;
    private final PasswordEncoder encoder;
    private final CustomerMessages messages;
    private final Clock clock;

    public CustomerAccountService(UserRepository users, NotificationRepository notifications, PasswordEncoder encoder,
                                  CustomerMessages messages, Clock clock) {
        this.users = users;
        this.notifications = notifications;
        this.encoder = encoder;
        this.messages = messages;
        this.clock = clock;
    }

    public record Profile(String fullName, String email, String phone) {}
    public record Message(Long id, String title, String content, boolean read, LocalDateTime createdAt) {}
    public record MessagePage(List<Message> items, int page, int totalPages) {}

    @Transactional(readOnly = true)
    public Profile profile(String email) {
        return profileOf(activeUser(email));
    }

    public Profile update(String email, String fullName, String phone) {
        User user = users.lockByEmail(email).orElseThrow(CustomerAccountService::notFound);
        if (users.existsByPhoneAndIdNot(phone, user.getId())) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Số điện thoại đã được sử dụng");
        }
        user.setFullName(fullName.trim());
        user.setPhone(phone);
        return profileOf(user);
    }

    public void changePassword(String email, String current, String next) {
        User user = users.lockByEmail(email).orElseThrow(CustomerAccountService::notFound);
        if (!encoder.matches(current, user.getPasswordHash())) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Mật khẩu hiện tại không đúng");
        }
        savePassword(user, next);
    }

    /** Result of an OTP request. {@code demoMode} is true only when no SMTP server is configured. */
    public record ResetRequestResult(boolean demoMode, String demoCode, int validMinutes) {}

    /**
     * Sends a password-reset OTP by email. Without SMTP and with {@code bbcinema.password-reset.demo-otp=true}
     * (the default, for local demos) the same OTP is written to the server console and returned so the login page can
     * show it; configuring SMTP turns this off automatically.
     */
    public ResetRequestResult requestReset(String email) {
        boolean demo = !messages.mailEnabled();
        if (demo && !demoOtpEnabled) {
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, "Gửi mã OTP hiện chưa khả dụng. Vui lòng liên hệ bộ phận hỗ trợ BB Cinema.");
        }
        var account = users.lockByEmail(email.trim()).filter(CustomerAccountService::active).orElse(null);
        if (account == null) return new ResetRequestResult(demo, null, OTP_MINUTES);
        LocalDateTime now = LocalDateTime.now(clock);
        var expires = account.getPasswordOtpExpires();
        if (expires != null && expires.minusMinutes(OTP_MINUTES).plusSeconds(60).isAfter(now)) {
            return new ResetRequestResult(demo, null, OTP_MINUTES);
        }

        String code = String.format(Locale.ROOT, "%06d", OTP_RANDOM.nextInt(1_000_000));
        account.setPasswordOtpHash(encoder.encode(code));
        account.setPasswordOtpExpires(now.plusMinutes(OTP_MINUTES));
        account.setPasswordOtpAttempts(0);
        account.setPasswordResetHash(null);
        account.setPasswordResetExpires(null);
        if (demo) {
            LOG.warn("[DEMO - chưa cấu hình SMTP] Mã OTP đặt lại mật khẩu cho {}: {} (hiệu lực {} phút)",
                    account.getEmail(), code, OTP_MINUTES);
            return new ResetRequestResult(true, code, OTP_MINUTES);
        }
        messages.passwordResetOtp(account.getEmail(), code, OTP_MINUTES);
        return new ResetRequestResult(false, null, OTP_MINUTES);
    }

    @Transactional(noRollbackFor = ResponseStatusException.class)
    public String verifyResetOtp(String email, String code) {
        var account = users.lockByEmail(email.trim()).filter(CustomerAccountService::active)
                .orElseThrow(CustomerAccountService::invalidOtp);
        LocalDateTime now = LocalDateTime.now(clock);
        if (account.getPasswordOtpHash() == null || account.getPasswordOtpExpires() == null
                || !account.getPasswordOtpExpires().isAfter(now)) throw invalidOtp();

        if (!encoder.matches(code, account.getPasswordOtpHash())) {
            int attempts = account.getPasswordOtpAttempts() + 1;
            account.setPasswordOtpAttempts(attempts);
            if (attempts >= OTP_ATTEMPTS) account.setPasswordOtpHash(null);
            throw invalidOtp();
        }

        String token = UUID.randomUUID().toString() + UUID.randomUUID().toString();
        account.setPasswordOtpHash(null);
        account.setPasswordResetHash(hash(token));
        account.setPasswordResetExpires(now.plusMinutes(5));
        return token;
    }

    private static ResponseStatusException invalidOtp() {
        return new ResponseStatusException(HttpStatus.BAD_REQUEST, "Mã OTP không hợp lệ hoặc đã hết hạn. Bạn có thể yêu cầu mã mới.");
    }

    public void resetPassword(String token, String next) {
        User user = users.lockByResetHash(hash(token)).filter(CustomerAccountService::active)
                .filter(u -> u.getPasswordResetExpires() != null && u.getPasswordResetExpires().isAfter(LocalDateTime.now(clock)))
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.BAD_REQUEST, "Phiên đặt lại mật khẩu đã hết hạn hoặc đã được sử dụng"));
        savePassword(user, next);
    }

    private void savePassword(User user, String next) {
        int size = next.getBytes(StandardCharsets.UTF_8).length;
        if (next.length() < 8 || size > 72 || next.isBlank()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Mật khẩu cần ít nhất 8 ký tự và tối đa 72 byte UTF-8");
        }
        user.setPasswordHash(encoder.encode(next));
        user.setPasswordResetHash(null);
        user.setPasswordResetExpires(null);
        user.setPasswordOtpHash(null);
    }

    @Transactional(readOnly = true)
    public MessagePage messages(String email, int page) {
        var found = notifications.findByUserIdOrderByIdDesc(activeUser(email).getId(), PageRequest.of(Math.max(0, page), 15));
        return new MessagePage(found.map(n -> new Message(n.getId(), n.getTitle(), n.getContent(), n.getIsRead(), n.getCreatedAt())).toList(),
                found.getNumber(), found.getTotalPages());
    }

    public void readMessage(String email, Long id) {
        notifications.findByIdAndUserId(id, activeUser(email).getId()).orElseThrow(CustomerAccountService::notFound).setIsRead(true);
    }

    private User activeUser(String email) {
        return users.findByEmailIgnoreCase(email).filter(CustomerAccountService::customer).orElseThrow(CustomerAccountService::notFound);
    }

    private static boolean active(User user) {
        return user.getStatus() == UserStatus.ACTIVE;
    }

    private static boolean customer(User user) {
        return user.getStatus() == UserStatus.ACTIVE && "CUSTOMER".equalsIgnoreCase(user.getRole().getRoleName());
    }

    private static Profile profileOf(User user) { return new Profile(user.getFullName(), user.getEmail(), user.getPhone()); }
    private static ResponseStatusException notFound() {
        return new ResponseStatusException(HttpStatus.NOT_FOUND, "Không tìm thấy thông tin tài khoản");
    }

    private static String hash(String value) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(value.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException error) {
            throw new IllegalStateException(error);
        }
    }
}
