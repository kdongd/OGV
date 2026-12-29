package com.ogv;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;

import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@Import(PostgresTestConfig.class)
@ActiveProfiles("preview")
class PreviewAccessTests {
    @Test
    @DisplayName("공개 조회는 허용하고 시연 중 실제 예약과 결제 처리를 차단한다")
    @WithMockUser(roles = "OPERATOR")
    void restrictsPreviewToPublicReads(@Autowired MockMvc mvc) throws Exception {
        mvc.perform(get("/actuator/health")).andExpect(status().isOk());
        mvc.perform(get("/api/v1/lineup")).andExpect(status().isNoContent());
        mvc.perform(get("/api/v1/session")).andExpect(status().isForbidden());
        for (var path : new String[]{"/api/v1/reservations/tables", "/api/v1/reservations/visits",
                "/api/v1/reservations/1/payments", "/api/v1/payments/webhook"}) {
            mvc.perform(post(path).with(csrf())).andExpect(status().isForbidden());
        }
    }
}
