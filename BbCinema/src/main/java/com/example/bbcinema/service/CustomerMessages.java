package com.example.bbcinema.service;

import com.example.bbcinema.model.booking.Order;
import com.example.bbcinema.model.movie.Showtime;
import com.example.bbcinema.model.user.Notification;
import com.example.bbcinema.model.user.User;
import com.example.bbcinema.repository.NotificationRepository;
import jakarta.mail.MessagingException;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.io.ClassPathResource;
import org.springframework.core.io.ByteArrayResource;
import com.example.bbcinema.repository.TicketRepository;
import org.springframework.http.HttpStatus;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.mail.javamail.MimeMessageHelper;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.web.server.ResponseStatusException;

import java.io.IOException;
import java.nio.charset.StandardCharsets;

@Service
public class CustomerMessages {
    private static final org.slf4j.Logger LOG = LoggerFactory.getLogger(CustomerMessages.class);
    private final NotificationRepository notifications;
    private final com.example.bbcinema.repository.BookingSessionRepository bookings;
    private final ObjectProvider<JavaMailSender> sender;
    private final String origin;
    private final String from;
    private final String otpTemplate;
    private final TicketRepository tickets;

    public CustomerMessages(NotificationRepository notifications, com.example.bbcinema.repository.BookingSessionRepository bookings, ObjectProvider<JavaMailSender> sender, TicketRepository tickets,
                            @Value("${BBCINEMA_PUBLIC_ORIGIN:http://localhost:8080}") String origin,
                            @Value("${bbcinema.mail.from:${BBCINEMA_MAIL_FROM:${spring.mail.username:}}}") String from) throws IOException {
        this.notifications = notifications;
        this.bookings = bookings;
        this.sender = sender;
        this.tickets = tickets;
        this.origin = origin.replaceAll("/+$", "");
        this.from = from.strip();
        this.otpTemplate = new ClassPathResource("mail/password-reset-otp.html").getContentAsString(StandardCharsets.UTF_8);
    }

    public boolean mailEnabled() {
        return sender.getIfAvailable() != null && !from.isBlank();
    }

    void ticketIssued(Order order, Showtime showtime) {
        String title = order.getDemoPaymentToken() == null ? "Đã phát vé BB Cinema" : "Đã phát vé mô phỏng BB Cinema";
        String body = ticketText(order, showtime);
        if (order.getCustomer() != null) notify(order.getCustomer(), title, body, "BOOKING");
        String target = recipient(order);
        if (target == null || !mailEnabled()) return;
        String code = order.getOrderCode();
        byte[] png;
        try {
            png = ticketImage(order, showtime);
        } catch (RuntimeException error) {
            LOG.warn("Could not generate BB Cinema ticket image", error);
            return;
        }
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            @Override public void afterCommit() {
                try { sendTicket(target, title, body, code, png); }
                catch (ResponseStatusException error) { LOG.warn("Could not deliver BB Cinema ticket after commit"); }
            }
        });
    }

    void resend(Order order, Showtime showtime) {
        String target = recipient(order);
        if (target == null) throw new ResponseStatusException(HttpStatus.CONFLICT, "Đơn chưa có email nhận vé");
        sendTicket(target, "Vé của bạn tại BB Cinema", ticketText(order, showtime),
                order.getOrderCode(), ticketImage(order, showtime));
    }

    @org.springframework.context.event.EventListener
    public void handleShowtimeNotice(ShowtimeManagementService.CustomerNotice event) {
        // Refunded, expired and failed orders hold no tickets for the showtime any more.
        bookings.findOrderedSessions(event.showtimeId()).stream()
                .filter(session -> session.getOrder().getPaymentStatus() == com.example.bbcinema.enums.PaymentStatus.PAID
                        || session.getOrder().getPaymentStatus() == com.example.bbcinema.enums.PaymentStatus.PENDING)
                .forEach(session -> showtimeChanged(session.getOrder(), event.description()));
    }

    private void showtimeChanged(Order order, String description) {
        String body = description + "\nĐơn " + order.getOrderCode() + "\n" + ticketUrl(order);
        if (order.getCustomer() != null) notify(order.getCustomer(), "Suất chiếu BB Cinema có thay đổi", body, "BOOKING");
        String target = recipient(order);
        if (target != null) sendAfterCommit(target, "Suất chiếu BB Cinema có thay đổi", body);
    }

    void orderRefunded(Order order, String title, String body) {
        String text = body + "\nĐơn " + order.getOrderCode() + "\n" + ticketUrl(order);
        if (order.getCustomer() != null) notify(order.getCustomer(), title, text, "PAYMENT");
        String target = recipient(order);
        if (target != null) sendAfterCommit(target, title, text);
    }

    void passwordResetOtp(String recipient, String code, long validMinutes) {
        if (!mailEnabled()) throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, "Máy chủ chưa cấu hình gửi email");
        String text = """
                Đặt lại mật khẩu BB Cinema

                Bạn vừa yêu cầu đặt lại mật khẩu tài khoản BB Cinema.
                Mã OTP của bạn: %s

                Nhập mã trên màn hình Quên mật khẩu để xác minh email và tạo mật khẩu mới.
                Mã có hiệu lực trong %d phút và chỉ dùng một lần.
                Hãy giữ mã riêng tư. Nếu bạn không yêu cầu đặt lại mật khẩu, hãy bỏ qua email này.

                Đội ngũ BB Cinema
                """.formatted(code, validMinutes);
        String html = otpTemplate.replace("{{code}}", code).replace("{{minutes}}", Long.toString(validMinutes));
        var mailer = sender.getObject();
        try {
            var message = mailer.createMimeMessage();
            var mail = new MimeMessageHelper(message, MimeMessageHelper.MULTIPART_MODE_MIXED, StandardCharsets.UTF_8.name());
            mail.setFrom(from);
            mail.setTo(recipient);
            mail.setSubject("Mã xác minh đặt lại mật khẩu BB Cinema");
            mail.setText(text, html);
            mailer.send(message);
        } catch (MessagingException | org.springframework.mail.MailException error) {
            throw deliveryFailure(error);
        }
    }

    byte[] ticketImage(Order order, Showtime showtime) {
        return TicketImage.render(order, showtime, tickets.findByOrderIdOrderById(order.getId()));
    }

    private void sendTicket(String target, String title, String body, String code, byte[] png) {
        if (!mailEnabled()) throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, "Máy chủ chưa cấu hình gửi email");
        var mailer = sender.getObject();
        try {
            var message = mailer.createMimeMessage();
            var mail = new MimeMessageHelper(message, true, StandardCharsets.UTF_8.name());
            mail.setFrom(from);
            mail.setTo(target);
            mail.setSubject(title);
            mail.setText("Cảm ơn bạn đã đặt vé tại BB Cinema. Ảnh vé có mã QR cho cả đơn được đính kèm.\n\n" + body);
            mail.addAttachment(code + ".png", new ByteArrayResource(png), "image/png");
            mailer.send(message);
        } catch (MessagingException | org.springframework.mail.MailException error) {
            throw deliveryFailure(error);
        }
    }

    private String ticketText(Order order, Showtime showtime) {
        return showtime.getMovie().getTitle() + "\nRạp: " + order.getCinema().getCinemaName()
                + "\nGiờ chiếu: " + showtime.getStartTime().toString().replace('T', ' ')
                + "\nMã đơn: " + order.getOrderCode()
                + (order.getCustomer() != null ? "\n" + ticketUrl(order) : "")
                + (order.getDemoPaymentToken() != null ? "\nVé mô phỏng · Không có giá trị vào rạp." : "");
    }

    private String ticketUrl(Order order) {
        return origin + "/home#/ticket/" + order.getOrderCode();
    }

    private static String recipient(Order order) {
        return order.getRecipientEmail() == null && order.getCustomer() != null
                ? order.getCustomer().getEmail() : order.getRecipientEmail();
    }

    public void pointsEarned(User user, Order order, int points, int balance, String upgradedTier) {
        String body = "Đơn " + order.getOrderCode() + " được cộng " + points + " điểm thành viên. Số dư hiện tại: "
                + balance + " điểm.";
        if (upgradedTier != null) body += "\nChúc mừng! Bạn đã lên hạng " + upgradedTier + ".";
        notify(user, upgradedTier != null ? "Bạn đã lên hạng " + upgradedTier : "Đã cộng điểm thành viên", body, "PROMOTION");
    }

    private void notify(User user, String title, String body, String type) {
        Notification notification = new Notification();
        notification.setUser(user);
        notification.setTitle(title);
        notification.setContent(body);
        notification.setType(type);
        notifications.save(notification);
    }

    private void sendAfterCommit(String target, String title, String body) {
        if (!mailEnabled()) return;
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            @Override public void afterCommit() {
                try { send(target, title, body); }
                catch (ResponseStatusException error) { LOG.warn("Could not deliver BB Cinema email after commit"); }
            }
        });
    }

    private void send(String target, String title, String body) {
        if (!mailEnabled()) throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, "Máy chủ chưa cấu hình gửi email");
        SimpleMailMessage mail = new SimpleMailMessage();
        mail.setFrom(from);
        mail.setTo(target);
        mail.setSubject(title);
        mail.setText(body);
        try { sender.getObject().send(mail); }
        catch (org.springframework.mail.MailException error) {
            throw deliveryFailure(error);
        }
    }

    private static ResponseStatusException deliveryFailure(Exception error) {
        LOG.warn("BB Cinema SMTP delivery failed ({})", error.getClass().getSimpleName());
        return new ResponseStatusException(HttpStatus.BAD_GATEWAY, "Chưa gửi được email. Vui lòng thử lại");
    }
}
