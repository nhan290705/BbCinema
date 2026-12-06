package com.example.bbcinema.config;

import com.example.bbcinema.service.CatalogDataService;
import com.example.bbcinema.service.DemoDataService;
import com.example.bbcinema.service.SampleActivityService;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
@ConditionalOnProperty(name = "bbcinema.catalog-data.enabled", havingValue = "true")
public class CatalogDataInitializer {
    @Bean
    public ApplicationRunner initializeCatalogData(CatalogDataService catalog, DemoDataService demo, SampleActivityService activity,
                                                   @Value("${bbcinema.demo-data.enabled:false}") boolean demoEnabled,
                                                   @Value("${bbcinema.demo-accounts.enabled:true}") boolean demoAccounts,
                                                   @Value("${bbcinema.sample-activity.enabled:true}") boolean sampleActivity) {
        return args -> {
            // The demo seed creates the first admin account; keep that account when only the real catalog is seeded.
            if (!demoEnabled) demo.ensureAdminAccount();
            catalog.seed();
            // Customer, staff and manager demo accounts need the cinemas created by the catalog seed.
            if (demoAccounts) demo.ensureDemoAccounts();
            // Staff, shifts, customers and sales history on top of the catalog (only missing rows are added).
            if (sampleActivity) activity.seed();
        };
    }
}
