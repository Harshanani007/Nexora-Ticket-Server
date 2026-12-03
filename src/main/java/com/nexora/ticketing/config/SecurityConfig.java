package com.nexora.ticketing.config;

import java.util.Arrays;
import java.util.List;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.security.config.Customizer;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.core.userdetails.User;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.provisioning.InMemoryUserDetailsManager;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.web.cors.CorsConfiguration;
import org.springframework.web.cors.CorsConfigurationSource;
import org.springframework.web.cors.UrlBasedCorsConfigurationSource;

@Configuration
public class SecurityConfig {
    private static final Logger log = LoggerFactory.getLogger(SecurityConfig.class);

    @Bean
    PasswordEncoder passwordEncoder() {
        return new BCryptPasswordEncoder();
    }

    @Bean
    UserDetailsService userDetailsService(
            PasswordEncoder encoder,
            @Value("${nexora.security.admin.username}") String adminUsername,
            @Value("${nexora.security.admin.password}") String adminPassword,
            @Value("${nexora.security.staff.users}") String staffUsers,
            @Value("${NEXORA_SUPER_ADMIN_USERNAME:superadmin}") String superAdminUsername,
            @Value("${NEXORA_SUPER_ADMIN_PASSWORD:}") String superAdminPassword) {
        InMemoryUserDetailsManager manager = new InMemoryUserDetailsManager();
        manager.createUser(User.withUsername(adminUsername).password(encoder.encode(adminPassword)).roles("ADMIN").build());
        boolean superAdminEnabled = !superAdminPassword.isBlank();
        if (superAdminEnabled) {
            if (superAdminUsername.isBlank() || superAdminUsername.contains(":") || manager.userExists(superAdminUsername)) {
                throw new IllegalStateException("Configure a distinct, non-empty super-admin username.");
            }
            if (superAdminPassword.length() < 16 || superAdminPassword.getBytes(java.nio.charset.StandardCharsets.UTF_8).length > 72) {
                throw new IllegalStateException("Super-admin password must have at least 16 characters and at most 72 UTF-8 bytes.");
            }
            manager.createUser(User.withUsername(superAdminUsername).password(encoder.encode(superAdminPassword))
                    .roles("ADMIN", "SUPER_ADMIN").build());
        }
        int staffCount = 0;
        for (String entry : staffUsers.split(";")) {
            String credential = entry.trim();
            if (credential.isBlank()) continue;
            int separator = credential.indexOf(':');
            if (separator <= 0 || separator == credential.length() - 1) {
                throw new IllegalStateException("Each NEXORA_STAFF_USERS entry must use username:password format, separated by semicolons.");
            }
            String username = credential.substring(0, separator).trim();
            String password = credential.substring(separator + 1);
            if (username.isBlank() || password.isBlank() || manager.userExists(username)) {
                throw new IllegalStateException("Gate usernames and passwords must be non-empty and must not reuse the admin username.");
            }
            manager.createUser(User.withUsername(username).password(encoder.encode(password)).roles("STAFF").build());
            staffCount++;
        }
        if (staffCount == 0) throw new IllegalStateException("Configure at least one gate user in NEXORA_STAFF_USERS.");
        log.info("Configured authentication users: 1 administrator, {} gate staff account(s); super-admin enabled: {}", staffCount, superAdminEnabled);
        return manager;
    }

    @Bean
    SecurityFilterChain securityFilterChain(HttpSecurity http) throws Exception {
        return http
                .cors(Customizer.withDefaults())
                .csrf(csrf -> csrf.disable())
                .authorizeHttpRequests(auth -> auth
                        .requestMatchers(HttpMethod.OPTIONS, "/**").permitAll()
                        .requestMatchers("/api/health").permitAll()
                        .requestMatchers("/api/auth/me").authenticated()
                        .requestMatchers(HttpMethod.DELETE, "/api/admin/**").hasRole("SUPER_ADMIN")
                        .requestMatchers("/api/admin/**").hasRole("ADMIN")
                        .requestMatchers("/api/scanner/**").hasAnyRole("ADMIN", "STAFF")
                        .anyRequest().denyAll())
                .sessionManagement(session -> session.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .httpBasic(Customizer.withDefaults())
                .build();
    }

    @Bean
    CorsConfigurationSource corsConfigurationSource(
            @Value("${nexora.cors.allowed-origins}") String allowedOrigins) {
        CorsConfiguration config = new CorsConfiguration();
        List<String> origins = Arrays.stream(allowedOrigins.split(","))
                .map(String::trim)
                .filter(value -> !value.isBlank())
                .toList();
        config.setAllowedOrigins(origins);
        config.setAllowedMethods(List.of("GET", "POST", "PUT", "DELETE", "OPTIONS"));
        config.setAllowedHeaders(List.of("Authorization", "Content-Type", "Accept"));
        config.setExposedHeaders(List.of("Content-Disposition"));
        config.setAllowCredentials(false);
        log.info("CORS configured for frontend origin(s): {}", origins);
        UrlBasedCorsConfigurationSource source = new UrlBasedCorsConfigurationSource();
        source.registerCorsConfiguration("/api/**", config);
        return source;
    }
}
