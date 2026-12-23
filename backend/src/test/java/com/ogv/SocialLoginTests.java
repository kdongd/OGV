package com.ogv;

import com.ogv.common.*;
import org.junit.jupiter.api.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.*;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.*;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.*;

import java.time.*;
import java.util.*;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest(properties={
        "ogv.jobs.enabled=false","ogv.login.base-url=https://app.example.org",
        "ogv.login.apple.client-id=apple-test","ogv.login.apple.client-secret=test",
        "ogv.login.kakao.client-id=kakao-test","ogv.login.kakao.client-secret=test",
        "ogv.login.google.client-id=google-test","ogv.login.google.client-secret=test"})
@AutoConfigureMockMvc
@Import(PostgresTestConfig.class)
@Transactional
class SocialLoginTests {
    @Autowired MockMvc mvc;
    @Autowired Store db;
    @Autowired com.ogv.auth.Accounts accounts;

    @Test
    @DisplayName("카카오·구글·애플 각각 지정한 인증 서버로 상태값과 일회성 값을 포함해 이동한다")
    void startsEachProviderWithStateAndNonce() throws Exception {
        for (var entry:Map.of("apple","appleid.apple.com","kakao","kauth.kakao.com","google","accounts.google.com").entrySet()) {
            var response=mvc.perform(get("/oauth2/authorization/"+entry.getKey()).secure(true))
                    .andExpect(status().is3xxRedirection()).andReturn().getResponse();
            String location=response.getRedirectedUrl();
            assertThat(location).startsWith("https://"+entry.getValue()+"/").contains("state=","nonce=");
            if (entry.getKey().equals("apple")) assertThat(location).contains("response_mode=form_post");
        }
    }

    @Test
    @DisplayName("로그인 시작 기록이 없는 외부 콜백은 세션과 회원을 생성하지 않는다")
    void rejectsCallbackWithoutStateBinding() throws Exception {
        mvc.perform(post("/login/oauth2/code/apple").secure(true)
                .contentType(MediaType.APPLICATION_FORM_URLENCODED).param("code","invalid").param("state","missing"))
                .andExpect(status().isUnauthorized());
        assertThat(db.number("SELECT count(*) FROM members")).isZero();
    }

    @Test
    @DisplayName("동일 제공자의 같은 식별자만 재사용하며 이메일이 같아도 계정을 합치지 않는다")
    void reusesSubjectWithoutEmailBasedLinking() {
        long first=accounts.login("kakao","sub","회원","user@example.org",Locale.KOREAN);
        long again=accounts.login("kakao","sub",null,null,Locale.KOREAN);
        long other=accounts.login("google","sub","Member","user@example.org",Locale.ENGLISH);
        assertThat(again).isEqualTo(first).isNotEqualTo(other);
        assertThat(db.number("SELECT count(*) FROM identity_checks")).isZero();
    }

    @Test
    @DisplayName("기존 세션에서도 팀장 권한을 해제한 직후 관리자 접근이 차단된다")
    void refreshesPrivilegesOnEveryRequest() throws Exception {
        long member=accounts.login("google","lead","팀장",null,Locale.KOREAN);
        long owner=accounts.login("kakao","owner","사장",null,Locale.KOREAN);
        db.update("INSERT INTO role_grants(member_id,role_code,granted_by) VALUES(?,'LEAD',?)",member,owner);
        var session=com.ogv.auth.MemberSession.authentication(new com.ogv.auth.MemberSession.Account(member),"LEAD");
        mvc.perform(get("/api/v1/admin/menus").with(authentication(session))).andExpect(status().isOk());
        db.update("UPDATE role_grants SET revoked_at=now(),revoked_by=? WHERE member_id=?",owner,member);
        mvc.perform(get("/api/v1/admin/menus").with(authentication(session))).andExpect(status().isForbidden());
        mvc.perform(get("/api/v1/members/me").with(authentication(session))).andExpect(status().isOk())
                .andExpect(jsonPath("$.identityVerified").value(false)).andExpect(jsonPath("$.role").doesNotExist());
        mvc.perform(post("/api/v1/logout").with(authentication(session)).with(csrf())).andExpect(status().isNoContent());
    }
}
