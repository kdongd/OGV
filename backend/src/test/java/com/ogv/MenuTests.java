package com.ogv;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.ObjectMapper;

import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest
@AutoConfigureMockMvc
@Import(PostgresTestConfig.class)
@Transactional
class MenuTests {
    private static final String ADMIN = "/api/v1/admin/menus";
    private static final String PUBLIC = "/api/v1/menus";
    private static final String DRINK = """
            {"name":"하이볼","nameEn":"Highball","category":"ALCOHOL","priceKrw":15000,"availability":"ON_SALE"}
            """;

    @Autowired MockMvc mvc;
    @Autowired ObjectMapper mapper;

    @Test
    @DisplayName("숨김 메뉴는 관리자에게만 보이고 품절 메뉴는 고객에게도 상태가 표시된다")
    void hidesPrivateItemsAndShowsSoldOutStatus() throws Exception {
        long id = createMenu(DRINK);
        createMenu("""
                {"name":"비공개","category":"FOOD","priceKrw":12000,"availability":"HIDDEN"}
                """);
        mvc.perform(put(ADMIN + "/{id}", id).with(user("lead").roles("LEAD")).with(csrf())
                .contentType(MediaType.APPLICATION_JSON)
                .content(DRINK.replace("ON_SALE", "SOLD_OUT").replace("15000", "17000")))
                .andExpect(status().isOk());
        mvc.perform(get(PUBLIC)).andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].name").value("하이볼"))
                .andExpect(jsonPath("$[0].availability").value("SOLD_OUT"))
                .andExpect(jsonPath("$[0].priceKrw").value(17000));
        mvc.perform(get(ADMIN).with(user("owner").roles("OWNER")))
                .andExpect(status().isOk()).andExpect(jsonPath("$.length()").value(2))
                .andExpect(jsonPath("$[1].settings.availability").value("HIDDEN"));
    }

    @Test
    @DisplayName("영어 메뉴에서 번역이 없으면 한국어 메뉴명을 표시한다")
    void fallsBackToKoreanForMissingEnglishNames() throws Exception {
        createMenu(DRINK);
        createMenu("""
                {"name":"탄산수","category":"DRINK","priceKrw":3000,"availability":"ON_SALE"}
                """);
        mvc.perform(get(PUBLIC).param("locale", "en")).andExpect(status().isOk())
                .andExpect(jsonPath("$[0].name").value("Highball"))
                .andExpect(jsonPath("$[1].name").value("탄산수"));
        mvc.perform(get(PUBLIC).param("locale", "invalid")).andExpect(status().isBadRequest());
    }

    @Test
    @DisplayName("음수 가격과 필수 정보가 빠진 메뉴는 등록하지 않는다")
    void rejectsNegativePricesAndMissingFields() throws Exception {
        for (String body : new String[]{DRINK.replace("15000", "-10"), "{}"}) {
            mvc.perform(post(ADMIN).with(user("lead").roles("LEAD")).with(csrf())
                    .contentType(MediaType.APPLICATION_JSON).content(body))
                    .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("INVALID_INPUT"));
        }
        mvc.perform(get(PUBLIC)).andExpect(jsonPath("$.length()").value(0));
    }

    @Test
    @DisplayName("비로그인 고객은 세션 상태를 확인할 수 있고 관리자 메뉴에는 접근할 수 없다")
    void allowsSessionLookupButProtectsAdminMenu() throws Exception {
        mvc.perform(get("/api/v1/session")).andExpect(status().isOk())
                .andExpect(jsonPath("$.authenticated").value(false))
                .andExpect(jsonPath("$.csrfToken").isNotEmpty());
        mvc.perform(get(ADMIN)).andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("LOGIN_REQUIRED"));
        mvc.perform(get(ADMIN).with(user("member").roles("MEMBER"))).andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("FORBIDDEN"));
    }

    @Test
    @DisplayName("일반 회원의 변경 요청과 요청 검증값이 없는 관리자의 변경 요청을 거절한다")
    void requiresBothAdminRoleAndCsrfTokenForChanges() throws Exception {
        mvc.perform(post(ADMIN).with(user("member").roles("MEMBER")).with(csrf())
                .contentType(MediaType.APPLICATION_JSON).content(DRINK))
                .andExpect(status().isForbidden());
        mvc.perform(post(ADMIN).with(user("owner").roles("OWNER"))
                .contentType(MediaType.APPLICATION_JSON).content(DRINK))
                .andExpect(status().isForbidden());
        mvc.perform(get(PUBLIC)).andExpect(jsonPath("$.length()").value(0));
    }

    private long createMenu(String body) throws Exception {
        var response = mvc.perform(post(ADMIN).with(user("lead").roles("LEAD")).with(csrf())
                .contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isCreated()).andReturn().getResponse();
        return mapper.readTree(response.getContentAsByteArray()).get("menuId").asLong();
    }
}
