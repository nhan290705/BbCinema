package com.example.bbcinema.service;

import com.example.bbcinema.model.booking.Order;
import com.example.bbcinema.model.booking.Ticket;
import com.example.bbcinema.model.movie.Showtime;
import com.google.zxing.BarcodeFormat;
import com.google.zxing.qrcode.QRCodeWriter;
import org.springframework.core.io.ClassPathResource;

import javax.imageio.ImageIO;
import java.awt.*;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.stream.Collectors;

final class TicketImage {
    private TicketImage() {}

    static byte[] render(Order order, Showtime showtime, List<Ticket> tickets) {
        var image = new BufferedImage(1000, 570, BufferedImage.TYPE_INT_RGB);
        var graphics = image.createGraphics();
        try {
            graphics.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
            graphics.setColor(new Color(0xf2faf7));
            graphics.fillRect(0, 0, 1000, 570);
            graphics.setColor(new Color(0x9debe4));
            graphics.fillRect(0, 0, 1000, 116);
            var logo = new ClassPathResource("static/images/bb-cinema-logo.png");
            if (logo.exists()) {
                try (var stream = logo.getInputStream()) {
                    var artwork = ImageIO.read(stream);
                    if (artwork != null) graphics.drawImage(artwork, 36, 22, 72, 72, null);
                }
            }
            graphics.setColor(new Color(0x123e38));
            line(graphics, "VÉ ĐIỆN TỬ · BB CINEMA", 130, 71, 30, 830, Font.BOLD);
            line(graphics, showtime.getMovie().getTitle(), 40, 176, 35, 600, Font.BOLD);
            line(graphics, order.getCinema().getCinemaName(), 40, 231, 26, 600, Font.BOLD);
            line(graphics, showtime.getAuditorium().getName(), 40, 274, 23, 600, Font.PLAIN);
            line(graphics, showtime.getStartTime().format(DateTimeFormatter.ofPattern("HH:mm · dd/MM/yyyy")),
                    40, 325, 28, 600, Font.BOLD);
            String seats = tickets.stream().map(t -> t.getSeat().getRowLabel() + t.getSeat().getColNumber())
                    .collect(Collectors.joining(", "));
            line(graphics, "Ghế: " + seats, 40, 379, 26, 600, Font.BOLD);
            if (order.getRecipientName() != null) {
                line(graphics, "Người nhận: " + order.getRecipientName(), 40, 428, 22, 600, Font.PLAIN);
            }
            if (order.getFinalAmount() != null) {
                line(graphics, "Tổng tiền: " + java.text.NumberFormat.getIntegerInstance(java.util.Locale.forLanguageTag("vi-VN"))
                        .format(order.getFinalAmount()) + " đ", 40, 471, 22, 600, Font.PLAIN);
            }
            boolean demo = order.getDemoPaymentToken() != null || tickets.stream().anyMatch(t -> t.getTicketCode().startsWith("BB-DEMO-"));
            line(graphics, demo ? "VÉ MÔ PHỎNG · KHÔNG CÓ GIÁ TRỊ VÀO RẠP"
                    : "Xuất trình mã QR khi vào rạp", 40, 530, 20, 920, Font.BOLD);
            var qr = new QRCodeWriter().encode(order.getOrderCode(), BarcodeFormat.QR_CODE, 265, 265);
            graphics.setColor(Color.WHITE);
            graphics.fillRect(685, 143, 265, 265);
            graphics.setColor(Color.BLACK);
            for (int y = 0; y < qr.getHeight(); y++) {
                for (int x = 0; x < qr.getWidth(); x++) {
                    if (qr.get(x, y)) graphics.fillRect(685 + x, 143 + y, 1, 1);
                }
            }
            graphics.setColor(new Color(0x123e38));
            line(graphics, order.getOrderCode(), 685, 443, 16, 265, Font.BOLD);
            var output = new ByteArrayOutputStream();
            ImageIO.write(image, "png", output);
            return output.toByteArray();
        } catch (IOException | com.google.zxing.WriterException ex) {
            throw new IllegalStateException("Không tạo được ảnh vé", ex);
        } finally {
            graphics.dispose();
        }
    }

    private static void line(Graphics2D g, String value, int x, int y, int size, int width, int weight) {
        g.setFont(new Font(Font.SANS_SERIF, weight, size));
        var metrics = g.getFontMetrics();
        if (metrics.stringWidth(value) > width) {
            int end = value.length();
            while (end > 0 && metrics.stringWidth(value.substring(0, end) + "…") > width) {
                end = value.offsetByCodePoints(end, -1);
            }
            value = value.substring(0, end) + "…";
        }
        g.drawString(value, x, y);
    }
}
