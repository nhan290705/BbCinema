package com.example.bbcinema.config;

import com.example.bbcinema.model.user.MembershipTier;
import com.example.bbcinema.repository.MembershipTierRepository;
import org.springframework.boot.ApplicationRunner;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.math.BigDecimal;

/** Seeds the default tiers once; admins may later edit rates or thresholds directly in the table. */
@Configuration
public class MembershipTierInitializer {
    @Bean
    public ApplicationRunner initializeMembershipTiers(MembershipTierRepository tiers) {
        return args -> {
            seed(tiers, "Member", 0, "1.00");
            seed(tiers, "Silver", 2_000, "1.20");
            seed(tiers, "Gold", 5_000, "1.50");
        };
    }

    private static void seed(MembershipTierRepository tiers, String name, int minPoints, String rate) {
        if (tiers.findByTierNameIgnoreCase(name).isPresent()) return;
        MembershipTier tier = new MembershipTier();
        tier.setTierName(name);
        tier.setMinPointsRequired(minPoints);
        tier.setPointsEarnRate(new BigDecimal(rate));
        tier.setDiscountPercent(BigDecimal.ZERO);
        tier.setIsActive(true);
        tiers.save(tier);
    }
}
