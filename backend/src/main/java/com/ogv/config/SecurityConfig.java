package com.ogv.config;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.env.Environment;
import org.springframework.http.HttpStatus;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.HttpStatusEntryPoint;

@Configuration(proxyBeanMethods = false)
class SecurityConfig {

    @Bean
    SecurityFilterChain securityFilterChain(HttpSecurity http, Environment environment) {
        http.authorizeHttpRequests(access -> {
            access.requestMatchers("/actuator/health").permitAll();
            if (environment.matchesProfiles("local & !prod")) {
                access.requestMatchers("/swagger-ui.html", "/swagger-ui/**", "/v3/api-docs",
                        "/v3/api-docs/**", "/v3/api-docs.yaml").permitAll();
            }
            // Keep application routes closed until authentication and roles are implemented.
            access.anyRequest().denyAll();
        });
        http.exceptionHandling(errors ->
                errors.authenticationEntryPoint(new HttpStatusEntryPoint(HttpStatus.UNAUTHORIZED)));
        http.requestCache(cache -> cache.disable());
        return http.build();
    }
}
