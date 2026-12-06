package com.example.bbcinema.security;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.http.HttpMethod;
import org.springframework.context.annotation.*;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.config.annotation.authentication.configuration.AuthenticationConfiguration;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.context.*;
import org.springframework.security.web.authentication.session.*;
import org.springframework.security.web.csrf.*;
import java.util.*;

@Configuration
public class SecurityConfig {
    @Bean
    public SecurityContextRepository securityContextRepository() {
        return new HttpSessionSecurityContextRepository();
    }
    @Bean
    public CsrfTokenRepository csrfTokenRepository() { return new HttpSessionCsrfTokenRepository(); }
    @Bean
    public SessionAuthenticationStrategy sessionAuthenticationStrategy(CsrfTokenRepository csrf) {
        return new CompositeSessionAuthenticationStrategy(List.of(
                new ChangeSessionIdAuthenticationStrategy(), new CsrfAuthenticationStrategy(csrf)));
    }
    @Bean
    public AuthenticationManager authenticationManager(AuthenticationConfiguration config) throws Exception {
        return config.getAuthenticationManager();
    }
    @Bean
    public SecurityFilterChain securityFilterChain(HttpSecurity http, SecurityContextRepository repository,
                                                   CsrfTokenRepository csrf, ObjectMapper mapper) throws Exception {
        String[] managementPaths = {"/api/provinces", "/api/provinces/**", "/api/cinemas", "/api/cinemas/**",
                "/api/auditoriums", "/api/auditoriums/**", "/api/seat-types", "/api/seat-types/**"};
        http.securityContext(c -> c.securityContextRepository(repository))
            .csrf(c -> c.csrfTokenRepository(csrf))
            .requestCache(c -> c.disable())
            .authorizeHttpRequests(auth -> auth
                .requestMatchers("/admin/banners", "/admin-catalog-approvals.html", "/admin-offers.html").hasRole("ADMIN")
                .requestMatchers("/staff").hasRole("STAFF")
                .requestMatchers("/manager/operations", "/manager-catalog-approvals.html", "/manager-seat-layout.html", "/manager-seat-layout.js").hasRole("MANAGER")
                .requestMatchers("/swagger-ui.html", "/swagger-ui/**", "/v3/api-docs/**",
                    "/", "/login", "/register", "/login.html", "/register.html", "/auth.css", "/auth.js", "/auth-art.svg",
                    "/brand.css", "/images/LogoBb.png", "/catalog-approvals.js", "/catalog-approvals.css",
                    "/home", "/customer/**", "/images/**",
                    "/admin.html", "/admin.css", "/admin-shell.js", "/admin-dashboard.js", "/admin-revenue.js", "/admin-revenue.css",
                    "/admin-employees.html", "/admin-employees.js", "/admin-employees.css",
                    "/admin-offers.js", "/admin-offers.css",
                    "/cinema-management.html", "/cinema-management.css", "/cinema-management.js",
                    "/seat-layout-editor.css", "/seat-layout-editor.js",
                    "/movie-management.html", "/movies.css", "/movies.js", "/movie-media.js",
                    "/showtime-management.html", "/showtimes.css", "/showtimes.js",
                    "/api/auth/csrf", "/api/auth/register", "/api/auth/login", "/error").permitAll()
                .requestMatchers(HttpMethod.GET, "/pay/demo/*", "/demo-payment.html", "/demo-payment.js",
                    "/api/pay/demo/*").permitAll()
                .requestMatchers(HttpMethod.POST, "/api/pay/demo/*").permitAll()
                .requestMatchers(HttpMethod.GET, "/api/movies/now-showing", "/api/movies/coming-soon",
                    "/api/movies/list-cinemahomepage", "/api/showtimes", "/api/showtimes/on-sale-movies").permitAll()
                .requestMatchers(HttpMethod.GET, "/api/offers/catalog", "/api/offers/validate").permitAll()
                .requestMatchers(HttpMethod.POST, "/api/auth/password-reset", "/api/auth/password-reset/verify", "/api/auth/password-reset/confirm").permitAll()
                .requestMatchers("/api/showtimes/*/seat-map", "/api/showtimes/*/booking-sessions",
                    "/api/booking-sessions/**").hasRole("CUSTOMER")
                .requestMatchers(HttpMethod.HEAD, "/api/movies/now-showing").permitAll()
                .requestMatchers(HttpMethod.GET, "/api/banners").permitAll()
                .requestMatchers(HttpMethod.HEAD, "/api/banners").permitAll()
                .requestMatchers(HttpMethod.GET, "/demo/posters/**", "/catalog/posters/**", "/uploads/posters/**").permitAll()
                .requestMatchers(HttpMethod.HEAD, "/demo/posters/**", "/catalog/posters/**", "/uploads/posters/**").permitAll()
                .requestMatchers(HttpMethod.GET, "/api/cinemas", "/api/cinemas/**", "/api/auditoriums", "/api/auditoriums/**")
                    .access(new org.springframework.security.web.access.expression.WebExpressionAuthorizationManager("isAuthenticated() and !hasRole('MANAGER')"))
                .requestMatchers(HttpMethod.HEAD, "/api/cinemas", "/api/cinemas/**", "/api/auditoriums", "/api/auditoriums/**")
                    .access(new org.springframework.security.web.access.expression.WebExpressionAuthorizationManager("isAuthenticated() and !hasRole('MANAGER')"))
                .requestMatchers(HttpMethod.GET, managementPaths).authenticated()
                .requestMatchers(HttpMethod.HEAD, managementPaths).authenticated()
                .requestMatchers(managementPaths).hasRole("ADMIN")
                .requestMatchers("/api/admin/**").hasRole("ADMIN")
                .requestMatchers("/api/manager/**").hasRole("MANAGER")
                .requestMatchers("/api/staff/**").hasRole("STAFF")
                .requestMatchers("/api/customer/**").hasRole("CUSTOMER")
                .anyRequest().authenticated())
            .logout(logout -> logout.logoutUrl("/api/auth/logout")
                .invalidateHttpSession(true).deleteCookies("JSESSIONID")
                .logoutSuccessHandler((req, res, auth) -> res.setStatus(204)))
            .exceptionHandling(errors -> errors
                .authenticationEntryPoint((req, res, ex) -> {
                    // Trình duyệt mở thẳng một trang cần đăng nhập (vd. /staff) → đưa về trang đăng nhập thay vì hiện JSON.
                    // API và các lời gọi fetch vẫn nhận 401 JSON như cũ.
                    String accept = req.getHeader("Accept");
                    if ("GET".equals(req.getMethod()) && !req.getRequestURI().startsWith(req.getContextPath() + "/api/")
                            && accept != null && accept.contains("text/html")) {
                        res.sendRedirect(req.getContextPath() + "/login");
                        return;
                    }
                    res.setStatus(401); res.setContentType("application/json;charset=UTF-8");
                    mapper.writeValue(res.getWriter(), Map.of("message", "Vui lòng đăng nhập"));
                })
                .accessDeniedHandler((req, res, ex) -> {
                    res.setStatus(403); res.setContentType("application/json;charset=UTF-8");
                    mapper.writeValue(res.getWriter(), Map.of("message", "Không có quyền truy cập hoặc CSRF token không hợp lệ"));
                }));
        return http.build();
    }
}
