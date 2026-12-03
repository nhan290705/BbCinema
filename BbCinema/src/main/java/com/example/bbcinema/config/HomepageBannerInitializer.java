package com.example.bbcinema.config;

import com.example.bbcinema.service.HomepageBannerService;
import org.springframework.boot.ApplicationRunner;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
public class HomepageBannerInitializer {
    @Bean public ApplicationRunner initializeHomepageBanners(HomepageBannerService service) { return args -> service.initializeDefaults(); }
}
