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
    SecurityFilterChain securityFilterChain(HttpSecurity http, Environment environment, ObjectMapper mapper,
            com.ogv.auth.SocialLogin social) throws Exception {
        boolean preview = environment.matchesProfiles("preview");
        if (!preview) social.configure(http);
        http.csrf(csrf -> csrf.ignoringRequestMatchers("/api/v1/payments/webhook","/login/oauth2/code/apple"));
        http.logout(logout -> logout.logoutUrl("/api/v1/logout").logoutSuccessHandler((req,res,auth) -> res.setStatus(204)));
        http.authorizeHttpRequests(access -> {
            access.requestMatchers("/actuator/health").permitAll();
            access.requestMatchers(HttpMethod.GET, "/api/v1/business-days", "/api/v1/tables/availability",
                    "/api/v1/menus", "/api/v1/posts", "/api/v1/posts/*/poster",
                    "/api/v1/lineup", "/api/v1/benefits").permitAll();
            if (preview) {
                access.anyRequest().denyAll();
                return;
            }
            access.requestMatchers(HttpMethod.POST,"/api/v1/payments/webhook").permitAll();
            if (environment.matchesProfiles("local & !prod")) {
                access.requestMatchers("/swagger-ui.html", "/swagger-ui/**", "/v3/api-docs",
                        "/v3/api-docs/**", "/v3/api-docs.yaml").permitAll();
            }
            access.requestMatchers(HttpMethod.GET, "/api/v1/session").permitAll();
            access.requestMatchers("/api/v1/members/me", "/api/v1/members/me/**", "/api/v1/identity-checks",
                    "/api/v1/identity-checks/complete", "/api/v1/reservations/**", "/api/v1/lost-inquiries",
                    "/api/v1/bottles/me").authenticated();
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

    @Bean
    @org.springframework.boot.autoconfigure.condition.ConditionalOnProperty(name="ogv.login.apple.client-id")
    org.springframework.session.web.http.CookieSerializer appleSessionCookie() {
        var cookie=new org.springframework.session.web.http.DefaultCookieSerializer();
        cookie.setCookieName("OGVSESSION");
        cookie.setUseHttpOnlyCookie(true);
        cookie.setUseSecureCookie(true);
        cookie.setSameSite("None");
        return cookie;
    }

    private void writeError(HttpServletResponse response, ObjectMapper mapper, int status, ApiError error)
            throws IOException {
        response.setStatus(status);
        response.setContentType(MediaType.APPLICATION_JSON_VALUE);
        mapper.writeValue(response.getOutputStream(), error);
    }
}
