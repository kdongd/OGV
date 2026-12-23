package com.ogv;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.ObjectMapper;

import java.time.LocalDate;

import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest
@AutoConfigureMockMvc
@Import(PostgresTestConfig.class)
@Transactional
class VenueTests {
    private static final LocalDate THURSDAY = LocalDate.of(2099, 1, 1);
    private static final LocalDate FRIDAY = THURSDAY.plusDays(1);
    private static final String DAY = "/api/v1/admin/business-days/{date}";
    private static final String TABLES = "/api/v1/admin/tables";
    private static final String BLOCK = DAY + "/tables/{id}/block";
    private static final String TABLE = """
            {"code":"T1","zone":"A","capacity":4,"active":true}
            """;

    @Autowired MockMvc mvc;
    @Autowired ObjectMapper mapper;

    @Test
    @DisplayName("한국 영업 시작일 기준으로 금·토만 주말이며 일반 예약은 평일에만 열린다")
    void opensVisitsOnlyOnWeekdaysBySeoulOpeningDate() throws Exception {
        for (int i = 0; i < 4; i++) {
            saveDay(THURSDAY.plusDays(i), false, null);
        }
        days().andExpect(status().isOk())
                .andExpect(jsonPath("$[0].visitOpen").value(true))
                .andExpect(jsonPath("$[1].dayKind").value("WEEKEND"))
                .andExpect(jsonPath("$[1].visitOpen").value(false))
                .andExpect(jsonPath("$[2].dayKind").value("WEEKEND"))
                .andExpect(jsonPath("$[2].visitOpen").value(false))
                .andExpect(jsonPath("$[3].dayKind").value("WEEKDAY"))
                .andExpect(jsonPath("$[3].visitOpen").value(true));
        saveDay(THURSDAY, false, 0);
        saveDay(THURSDAY.plusDays(3), true, 5);
        days().andExpect(jsonPath("$[0].visitOpen").value(false))
                .andExpect(jsonPath("$[3].visitOpen").value(false));
        mvc.perform(get(DAY, THURSDAY).with(user("owner").roles("OWNER")))
                .andExpect(status().isOk()).andExpect(jsonPath("$.visitLimit").value(0));
    }

    @Test
    @DisplayName("시작일이 다르거나 마감이 더 이르면 영업시간 등록을 거절한다")
    void rejectsMismatchedDateAndReversedHours() throws Exception {
        for (String opening : new String[]{"2098-12-31T14:00Z", "2099-01-01T23:00+09:00"}) {
            mvc.perform(put(DAY, THURSDAY).with(user("lead").roles("LEAD")).with(csrf())
                    .contentType(MediaType.APPLICATION_JSON).content("""
                            {"opensAt":"%s","closesAt":"2099-01-01T22:00+09:00","closed":false}
                            """.formatted(opening)))
                    .andExpect(status().is(422)).andExpect(jsonPath("$.code").value("INVALID_HOURS"));
        }
        mvc.perform(get(DAY, THURSDAY).with(user("lead").roles("LEAD")))
                .andExpect(status().isNotFound());
    }

    @Test
    @DisplayName("영업일에 유효한 최신 주류 최소 금액과 정원으로 예약 가능 여부를 표시한다")
    void selectsEffectiveMinimumAndChecksCapacity() throws Exception {
        saveDay(THURSDAY, false, null);
        saveDay(FRIDAY, false, null);
        long id = createTable();
        availability(THURSDAY, 4).andExpect(jsonPath("$.length()").value(0));
        rate(id, "WEEKDAY", THURSDAY.minusDays(7), 150000).andExpect(status().isCreated());
        rate(id, "WEEKDAY", THURSDAY, 200000).andExpect(status().isCreated());
        rate(id, "WEEKEND", THURSDAY, 350000).andExpect(status().isCreated());
        rate(id, "WEEKEND", FRIDAY.plusDays(1), 400000).andExpect(status().isCreated());
        availability(THURSDAY, 4).andExpect(jsonPath("$[0].minimumKrw").value(200000))
                .andExpect(jsonPath("$[0].available").value(true));
        availability(FRIDAY, 4).andExpect(jsonPath("$[0].minimumKrw").value(350000))
                .andExpect(jsonPath("$[0].available").value(true));
        availability(FRIDAY, 5).andExpect(jsonPath("$[0].available").value(false));
        mvc.perform(get(TABLES).param("businessDate", FRIDAY.toString()).with(user("owner").roles("OWNER")))
                .andExpect(status().isOk()).andExpect(jsonPath("$[0].weekdayKrw").value(200000))
                .andExpect(jsonPath("$[0].weekendKrw").value(350000));
        saveDay(FRIDAY, true, null);
        availability(FRIDAY, 4).andExpect(jsonPath("$[0].available").value(false));
        mvc.perform(put(TABLES + "/{id}", id).with(user("lead").roles("LEAD")).with(csrf())
                .contentType(MediaType.APPLICATION_JSON).content(TABLE.replace("true", "false")))
                .andExpect(status().isOk());
        availability(THURSDAY, 4).andExpect(jsonPath("$.length()").value(0));
    }

    @Test
    @DisplayName("같은 테이블을 여러 번 차단하고 해제해도 선택한 영업일에만 반영한다")
    void blocksAndReleasesOnlyTheSelectedDayIdempotently() throws Exception {
        saveDay(THURSDAY, false, null);
        saveDay(FRIDAY, false, null);
        long id = createTable();
        rate(id, "WEEKDAY", THURSDAY, 200000).andExpect(status().isCreated());
        rate(id, "WEEKEND", THURSDAY, 300000).andExpect(status().isCreated());
        for (int i = 0; i < 2; i++) {
            mvc.perform(put(BLOCK, THURSDAY, id).with(user("lead").roles("LEAD")).with(csrf()))
                    .andExpect(status().isNoContent());
        }
        availability(THURSDAY, 2).andExpect(jsonPath("$[0].available").value(false));
        availability(FRIDAY, 2).andExpect(jsonPath("$[0].available").value(true));
        for (int i = 0; i < 2; i++) {
            mvc.perform(delete(BLOCK, THURSDAY, id).with(user("lead").roles("LEAD")).with(csrf()))
                    .andExpect(status().isNoContent());
        }
        availability(THURSDAY, 2).andExpect(jsonPath("$[0].available").value(true));
    }

    @Test
    @DisplayName("동일 테이블에 같은 요일 구분과 적용일로 요금을 중복 등록할 수 없다")
    void rejectsDuplicateRates() throws Exception {
        long id = createTable();
        rate(id, "WEEKDAY", THURSDAY, 200000).andExpect(status().isCreated());
        rate(id, "WEEKDAY", THURSDAY, 300000).andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("RATE_CONFLICT"));
    }

    @Test
    @DisplayName("조회 기간이 거꾸로이거나 예약 인원이 0명이면 입력 오류를 반환한다")
    void rejectsInvalidRangeAndPartySize() throws Exception {
        mvc.perform(get("/api/v1/business-days").param("fromDate", FRIDAY.toString())
                .param("toDate", THURSDAY.toString())).andExpect(status().isBadRequest());
        mvc.perform(get("/api/v1/tables/availability").param("businessDate", FRIDAY.toString())
                .param("partySize", "0")).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_INPUT"));
    }

    private ResultActions days() throws Exception {
        return mvc.perform(get("/api/v1/business-days").param("fromDate", THURSDAY.toString())
                .param("toDate", THURSDAY.plusDays(3).toString()));
    }

    private void saveDay(LocalDate date, boolean closed, Integer limit) throws Exception {
        mvc.perform(put(DAY, date).with(user("lead").roles("LEAD")).with(csrf())
                .contentType(MediaType.APPLICATION_JSON).content("""
                        {"opensAt":"%sT21:00+09:00","closesAt":"%sT05:00+09:00","closed":%s,"visitLimit":%s}
                        """.formatted(date, date.plusDays(1), closed, limit)))
                .andExpect(status().isOk());
    }

    private long createTable() throws Exception {
        var response = mvc.perform(post(TABLES).with(user("lead").roles("LEAD")).with(csrf())
                .contentType(MediaType.APPLICATION_JSON).content(TABLE)).andExpect(status().isCreated())
                .andReturn().getResponse();
        return mapper.readTree(response.getContentAsByteArray()).get("tableId").asLong();
    }

    private ResultActions rate(long id, String kind, LocalDate date, int minimum) throws Exception {
        return mvc.perform(post(TABLES + "/{id}/rates", id).with(user("lead").roles("LEAD")).with(csrf())
                .contentType(MediaType.APPLICATION_JSON).content("""
                        {"dayKind":"%s","effectiveFrom":"%s","minimumKrw":%d}
                        """.formatted(kind, date, minimum)));
    }

    private ResultActions availability(LocalDate date, int size) throws Exception {
        return mvc.perform(get("/api/v1/tables/availability").param("businessDate", date.toString())
                .param("partySize", String.valueOf(size))).andExpect(status().isOk());
    }
}
