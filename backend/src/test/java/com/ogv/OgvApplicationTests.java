package com.ogv;

import jakarta.persistence.EntityManagerFactory;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.session.Session;
import org.springframework.session.SessionRepository;
import org.springframework.session.jdbc.JdbcIndexedSessionRepository;
import org.springframework.test.web.servlet.MockMvc;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@Import(PostgresTestConfig.class)
class OgvApplicationTests {

    @Test
    @DisplayName("PostgreSQL에 모든 마이그레이션을 적용하고 JPA가 스키마를 검증한다")
    void migrationsAndJpaUsePostgres(@Autowired Flyway flyway, @Autowired JdbcClient jdbc,
                                     @Autowired EntityManagerFactory jpa) {
        flyway.validate();
        assertThat(flyway.info().pending()).isEmpty();
        assertThat(jdbc.sql("show server_version").query(String.class).single()).startsWith("17.");
        assertThat(jpa.getProperties()).containsEntry("hibernate.hbm2ddl.auto", "validate");
    }

    @Test
    @DisplayName("세션 속성을 PostgreSQL에 저장하고 다시 읽는다")
    void sessionAttributesRoundTrip(@Autowired JdbcIndexedSessionRepository sessions) {
        verifyRoundTrip(sessions);
    }

    private static <S extends Session> void verifyRoundTrip(SessionRepository<S> sessions) {
        S session = sessions.createSession();
        session.setAttribute("example", "stored");
        sessions.save(session);
        Session loaded = sessions.findById(session.getId());
        assertThat(loaded).isNotNull();
        assertThat(loaded.<String>getAttribute("example")).isEqualTo("stored");
    }

    @Test
    @DisplayName("기본 환경에서는 서버 상태를 공개하고 문서와 미등록 경로를 차단한다")
    void protectsDocsAndUnknownRoutes(@Autowired MockMvc mvc) throws Exception {
        mvc.perform(get("/actuator/health")).andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("UP"))
                .andExpect(jsonPath("$.components").doesNotExist());
        mvc.perform(get("/actuator/env")).andExpect(status().isUnauthorized());
        mvc.perform(get("/v3/api-docs")).andExpect(status().isUnauthorized());
        mvc.perform(get("/swagger-ui/index.html")).andExpect(status().isUnauthorized());
        mvc.perform(get("/api/private")).andExpect(status().isUnauthorized());
        mvc.perform(post("/api/private")).andExpect(status().isForbidden());
    }
}
