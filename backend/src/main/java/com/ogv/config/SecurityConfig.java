package com.ogv.config;

import com.ogv.common.ApiError;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.env.Environment;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.web.SecurityFilterChain;
import tools.jackson.databind.ObjectMapper;

import java.io.IOException;

@Configuration(proxyBeanMethods = false)
class SecurityConfig {

    @Bean
    SecurityFilterChain securityFilterChain(HttpSecurity http, Environment environment, ObjectMapper mapper) {
        http.authorizeHttpRequests(access -> {
            access.requestMatchers("/actuator/health").permitAll();
            if (environment.matchesProfiles("local & !prod")) {
                access.requestMatchers("/swagger-ui.html", "/swagger-ui/**", "/v3/api-docs",
                        "/v3/api-docs/**", "/v3/api-docs.yaml").permitAll();
            }
            access.requestMatchers(HttpMethod.GET, "/api/v1/session", "/api/v1/business-days",
                    "/api/v1/tables/availability", "/api/v1/menus").permitAll();
            access.requestMatchers("/api/v1/admin/**").hasAnyRole("OPERATOR", "OWNER", "LEAD");
            access.anyRequest().denyAll();
        });
        http.exceptionHandling(errors -> errors
                .authenticationEntryPoint((request, response, ex) ->
                        writeError(response, mapper, HttpServletResponse.SC_UNAUTHORIZED, ApiError.LOGIN_REQUIRED))
                .accessDeniedHandler((request, response, ex) ->
                        writeError(response, mapper, HttpServletResponse.SC_FORBIDDEN, ApiError.FORBIDDEN)));
        http.requestCache(cache -> cache.disable());
        return http.build();
    }

    private void writeError(HttpServletResponse response, ObjectMapper mapper, int status, ApiError error)
            throws IOException {
        response.setStatus(status);
        response.setContentType(MediaType.APPLICATION_JSON_VALUE);
        mapper.writeValue(response.getOutputStream(), error);
    }
}
