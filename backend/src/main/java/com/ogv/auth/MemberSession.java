package com.ogv.auth;

import com.ogv.common.Store;
import jakarta.servlet.*;
import jakarta.servlet.http.*;
import lombok.RequiredArgsConstructor;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.io.Serializable;
import java.security.Principal;
import java.util.*;

@RequiredArgsConstructor
public class MemberSession extends OncePerRequestFilter {
    private final Store db;

    public record Account(long id) implements Principal, Serializable {
        @Override public String getName() { return Long.toString(id); }
    }

    public static UsernamePasswordAuthenticationToken authentication(Account account,String role) {
        var roles=new ArrayList<SimpleGrantedAuthority>();
        roles.add(new SimpleGrantedAuthority("ROLE_MEMBER"));
        if (role!=null) roles.add(new SimpleGrantedAuthority("ROLE_"+role));
        return UsernamePasswordAuthenticationToken.authenticated(account,null,roles);
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request,HttpServletResponse response,FilterChain chain)
            throws ServletException,IOException {
        var auth=SecurityContextHolder.getContext().getAuthentication();
        if (auth!=null && auth.getPrincipal() instanceof Account account) {
            var rows=db.rows("""
                    SELECT role_code FROM members m LEFT JOIN role_grants g ON m.id=g.member_id AND g.revoked_at IS NULL
                    WHERE m.id=? AND m.status='ACTIVE'
                    """,account.id());
            var session=SecurityContextHolder.createEmptyContext();
            if (!rows.isEmpty()) {
                session.setAuthentication(authentication(account,(String)rows.getFirst().get("roleCode")));
            } else if (request.getSession(false)!=null) {
                request.getSession(false).invalidate();
            }
            SecurityContextHolder.setContext(session);
        }
        chain.doFilter(request,response);
    }
}
