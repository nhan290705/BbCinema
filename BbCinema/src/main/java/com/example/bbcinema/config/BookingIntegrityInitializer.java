package com.example.bbcinema.config;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationRunner;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.jdbc.core.JdbcTemplate;

/**
 * Lớp bảo vệ thứ hai chống đặt trùng ghế, ở mức cơ sở dữ liệu.
 * <p>
 * Lớp thứ nhất nằm trong BookingService: mọi thao tác giữ ghế/thanh toán khóa phòng rồi khóa suất chiếu
 * (SELECT … FOR UPDATE) nên các yêu cầu cùng suất được xử lý tuần tự. Vé đã có ràng buộc UNIQUE(showtime_id, seat_id).
 * Ở đây thêm chỉ mục UNIQUE một phần: trong một suất, mỗi ghế chỉ có tối đa MỘT lượt giữ đang hiệu lực (HOLDING).
 * JPA không khai báo được chỉ mục có điều kiện WHERE nên tạo bằng SQL; IF NOT EXISTS giúp chạy lại an toàn.
 */
@Configuration
public class BookingIntegrityInitializer {
    private static final Logger LOG = LoggerFactory.getLogger(BookingIntegrityInitializer.class);
    static final String ACTIVE_HOLD_INDEX = """
            CREATE UNIQUE INDEX IF NOT EXISTS ux_seat_holds_active_seat
            ON seat_holds (showtime_id, seat_id) WHERE status = 'HOLDING'""";

    @Bean
    public ApplicationRunner ensureSingleActiveHoldPerSeat(JdbcTemplate jdbc) {
        return args -> {
            try {
                jdbc.execute(ACTIVE_HOLD_INDEX);
            } catch (RuntimeException error) {
                // Không chặn khởi động: khóa suất chiếu trong BookingService vẫn ngăn đặt trùng.
                LOG.warn("Chưa tạo được chỉ mục ux_seat_holds_active_seat (có thể còn lượt giữ ghế trùng cũ): {}", error.getMessage());
            }
        };
    }
}
