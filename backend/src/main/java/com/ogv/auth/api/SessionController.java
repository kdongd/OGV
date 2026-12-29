package com.ogv.auth.api;

import org.springframework.security.web.csrf.CsrfToken;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

import java.security.Principal;

@RestController
public class SessionController {
    public record SessionInfo(boolean authenticated, String csrfToken) {}

    @GetMapping("/api/v1/session")
    public SessionInfo session(Principal principal, CsrfToken token) {
        return new SessionInfo(principal != null, token.getToken());
    }
}
