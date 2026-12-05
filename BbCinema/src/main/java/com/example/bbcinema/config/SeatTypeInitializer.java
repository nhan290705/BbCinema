package com.example.bbcinema.config;

import com.example.bbcinema.model.cinema.SeatType;
import com.example.bbcinema.repository.SeatTypeRepository;
import com.example.bbcinema.service.TicketPricing;
import org.springframework.boot.ApplicationRunner;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;

@Configuration
public class SeatTypeInitializer {
    /** Chạy trước dữ liệu mẫu. Phụ thu mặc định: giá ghế = giá ghế thường × số ô + phụ thu (xem TicketPricing). */
    @Bean
    @Order(Ordered.HIGHEST_PRECEDENCE)
    public ApplicationRunner initializeSeatTypes(SeatTypeRepository types) {
        return args -> {
            for (String name : new String[]{"STANDARD", "VIP", "COUPLE"}) {
                if (types.findByTypeNameIgnoreCase(name).isEmpty()) {
                    SeatType type = new SeatType();
                    type.setTypeName(name);
                    type.setSeatSpan(name.equals("COUPLE") ? 2 : 1);
                    type.setDefaultSurcharge(TicketPricing.DEFAULT_SURCHARGES.get(name));
                    types.save(type);
                }
            }
            SeatType vip = types.findByTypeNameIgnoreCase("VIP").orElse(null);
            SeatType couple = types.findByTypeNameIgnoreCase("COUPLE").orElse(null);
            if (TicketPricing.repairLegacyZeroSurcharges(vip, couple)) {
                types.save(vip);
                types.save(couple);
            }
        };
    }
}
