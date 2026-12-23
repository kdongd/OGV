package com.ogv.auth;

import com.ogv.common.Store;
import jakarta.servlet.http.*;
import lombok.RequiredArgsConstructor;
import org.springframework.core.env.Environment;
import org.springframework.security.authentication.DisabledException;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.client.OAuth2AuthorizedClient;
import org.springframework.security.oauth2.client.authentication.OAuth2AuthenticationToken;
import org.springframework.security.oauth2.client.registration.*;
import org.springframework.security.oauth2.client.web.*;
import org.springframework.security.oauth2.core.*;
import org.springframework.security.oauth2.core.oidc.user.OidcUser;
import org.springframework.security.web.access.intercept.AuthorizationFilter;
import org.springframework.security.web.context.HttpSessionSecurityContextRepository;
import org.springframework.stereotype.Component;

import java.util.*;

@Component
@RequiredArgsConstructor
public class SocialLogin {
    private final Environment environment;
    private final Accounts accounts;
    private final Store db;

    private void add(List<ClientRegistration> registrations,String id,String issuer,String authorization,
                     String token,String keys,String... scopes) {
        String prefix="ogv.login."+id+".";
        String client=environment.getProperty(prefix+"client-id","");
        String secret=environment.getProperty(prefix+"client-secret","");
        if (client.isBlank() && secret.isBlank()) return;
        if (client.isBlank() || secret.isBlank()) throw new IllegalStateException("Incomplete registration: "+id);
        String callback=environment.getRequiredProperty("ogv.login.base-url");
        if (!callback.matches("https://[A-Za-z0-9.-]+(:[0-9]+)?")
                && !(environment.matchesProfiles("local & !prod") && !id.equals("apple")
                && callback.matches("http://localhost:[0-9]+"))) throw new IllegalStateException("Invalid OAuth origin");
        registrations.add(ClientRegistration.withRegistrationId(id).clientId(client).clientSecret(secret)
                .authorizationGrantType(AuthorizationGrantType.AUTHORIZATION_CODE)
                .clientAuthenticationMethod(ClientAuthenticationMethod.CLIENT_SECRET_POST)
                .issuerUri(issuer).authorizationUri(authorization).tokenUri(token).jwkSetUri(keys)
                .redirectUri(callback+"/login/oauth2/code/{registrationId}")
                .userNameAttributeName("sub").scope(scopes).clientName(id).build());
    }

    public void configure(HttpSecurity http) throws Exception {
        http.addFilterBefore(new MemberSession(db),AuthorizationFilter.class);
        var clients=new ArrayList<ClientRegistration>();
        add(clients,"kakao","https://kauth.kakao.com","https://kauth.kakao.com/oauth/authorize",
                "https://kauth.kakao.com/oauth/token","https://kauth.kakao.com/.well-known/jwks.json","openid");
        add(clients,"google","https://accounts.google.com","https://accounts.google.com/o/oauth2/v2/auth",
                "https://oauth2.googleapis.com/token","https://www.googleapis.com/oauth2/v3/certs","openid","email","profile");
        add(clients,"apple","https://appleid.apple.com","https://appleid.apple.com/auth/authorize",
                "https://appleid.apple.com/auth/token","https://appleid.apple.com/auth/keys","openid","email");
        if (clients.isEmpty()) return;
        var registrations=new InMemoryClientRegistrationRepository(clients);
        var resolver=new DefaultOAuth2AuthorizationRequestResolver(registrations,"/oauth2/authorization");
        resolver.setAuthorizationRequestCustomizer(builder->builder.attributes(attributes->{
            if ("apple".equals(attributes.get("registration_id"))) {
                builder.additionalParameters(params->params.put("response_mode","form_post"));
                builder.parameters(params->params.put("scope","email"));
            }
        }));
        http.oauth2Login(login->login.clientRegistrationRepository(registrations)
                .authorizedClientRepository(new DiscardTokens())
                .authorizationEndpoint(endpoint->endpoint.authorizationRequestResolver(resolver))
                .successHandler(this::signedIn)
                .failureHandler((req,res,error)->res.sendError(401)));
    }

    private void signedIn(HttpServletRequest request,HttpServletResponse response,Authentication authentication) {
        var auth=(OAuth2AuthenticationToken)authentication;
        var user=(OidcUser)auth.getPrincipal();
        String provider=auth.getAuthorizedClientRegistrationId();
        var context=SecurityContextHolder.createEmptyContext();
        var repository=new HttpSessionSecurityContextRepository();
        SecurityContextHolder.setContext(context);
        repository.saveContext(context,request,response);
        if (request.getRequestURI().equals(request.getContextPath()+"/login/oauth2/code/"+provider)) {
            try {
                long id=accounts.login(provider,user.getSubject(),user.getFullName(),
                        Boolean.TRUE.equals(user.getEmailVerified())?user.getEmail():null,request.getLocale());
                context.setAuthentication(MemberSession.authentication(new MemberSession.Account(id),null));
            } catch (DisabledException ignored) {
                // Never keep the temporary OAuth principal in a disabled account's session.
            }
        }
        SecurityContextHolder.setContext(context);
        repository.saveContext(context,request,response);
        if (context.getAuthentication()==null) {
            response.setStatus(403);
        } else {
            response.setStatus(303);
            response.setHeader("Location","/api/v1/session");
        }
    }

    // Only the internal account id belongs in the session. No API calls need social access tokens.
    static final class DiscardTokens implements OAuth2AuthorizedClientRepository {
        @Override public <T extends OAuth2AuthorizedClient> T loadAuthorizedClient(String id,Authentication auth,
                HttpServletRequest req) { return null; }
        @Override public void saveAuthorizedClient(OAuth2AuthorizedClient client,Authentication auth,
                HttpServletRequest req,HttpServletResponse res) {}
        @Override public void removeAuthorizedClient(String id,Authentication auth,HttpServletRequest req,HttpServletResponse res) {}
    }
}
