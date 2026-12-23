package com.ogv;

import com.ogv.common.*;
import org.junit.jupiter.api.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.*;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.*;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.test.web.servlet.*;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.client.RestClient;
import tools.jackson.databind.*;

import java.time.*;
import java.util.*;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.*;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest(properties={"ogv.jobs.enabled=false","ogv.provider.webhook-token=test-hook"})
@AutoConfigureMockMvc
@Import({PostgresTestConfig.class,BookingTests.Gateway.class})
@Transactional
class BookingTests {
    @TestConfiguration
    static class Gateway {
        final RestClient.Builder builder=RestClient.builder().baseUrl("https://stub.invalid");
        final MockRestServiceServer server=MockRestServiceServer.bindTo(builder).build();

        @Bean @Primary ProviderClient client() { return new ProviderClient(builder.build()); }
    }

    @Autowired Store db;
    @Autowired MockMvc mvc;
    @Autowired ObjectMapper mapper;
    @Autowired Gateway gateway;
    @Autowired com.ogv.reservation.Payments payments;
    @Autowired com.ogv.reservation.ReservationFlow flow;

    private static final String ROOT="/api/v1/reservations";
    private static final String CONTACT="""
            ,"contact":{"name":"손님","phone":"01012345678"}
            """;
    private String base;
    private String quote;

    @BeforeEach
    void setUp() {
        gateway.server.reset();
        db.update("INSERT INTO members(id,status,locale) VALUES(801,'ACTIVE','ko'),(802,'ACTIVE','ko')");
        db.update("""
                INSERT INTO identity_checks(member_id,provider,reference,birth_date,verified_at)
                VALUES(801,'test','one','2070-01-01',now())
                """);
        db.update("UPDATE identity_checks SET birth_date=current_date-interval '25 years' WHERE member_id=801");
        LocalDate day=LocalDate.now(Checks.SEOUL).plusWeeks(2).with(java.time.DayOfWeek.MONDAY);
        var time=day.atTime(21,0).atZone(Checks.SEOUL).toOffsetDateTime();
        db.update("""
                INSERT INTO business_days(business_date,opens_at,closes_at,day_kind,closed,visit_limit)
                VALUES(?,?,?,'WEEKDAY',false,1)
                """,day,time.minusHours(1),time.plusHours(6));
        db.update("INSERT INTO venue_tables(id,code,zone,capacity,active) VALUES(801,'A1','A',4,true)");
        db.update("INSERT INTO table_rates(table_id,day_kind,effective_from,minimum_krw) VALUES(801,'WEEKDAY',?,200000)",day);
        db.update("""
                INSERT INTO menu_items(id,name,category,price_krw,availability)
                VALUES(801,'술','ALCOHOL',200000,'ON_SALE'),(802,'안주','FOOD',200000,'ON_SALE')
                """);
        base="{\"businessDate\":\""+day+"\",\"expectedAt\":\""+time+"\",\"partySize\":3";
        quote=base+",\"tableId\":801,\"items\":[{\"menuId\":801,\"quantity\":1}]}";
    }

    private ResultActions send(String path,String key,String body) throws Exception {
        return mvc.perform(post(ROOT+path).with(user("801")).with(csrf())
                .header("Idempotency-Key",key).contentType(MediaType.APPLICATION_JSON).content(body));
    }

    private JsonNode body(ResultActions result) throws Exception {
        return mapper.readTree(result.andReturn().getResponse().getContentAsByteArray());
    }

    private String holdBody() throws Exception {
        var result=body(send("/tables/quote","quote",quote).andExpect(status().isOk()));
        return quote.substring(0,quote.length()-1)+CONTACT+",\"quoteToken\":\""+result.get("quoteToken").asText()
                +"\",\"termsAccepted\":true}";
    }

    private String hold() throws Exception {
        return body(send("/tables","hold",holdBody()).andExpect(status().isCreated())
                .andExpect(jsonPath("$.depositKrw").value(40000))).get("reservationId").asText();
    }

    @Test
    @DisplayName("일반 방문 재시도는 같은 예약을 반환하고 한도 초과 및 다른 회원의 조회를 막는다")
    void deduplicatesVisitAndRestrictsAccess() throws Exception {
        String input=base+CONTACT+"}";
        var first=body(send("/visits","one",input).andExpect(status().isCreated()));
        var second=body(send("/visits","one",input).andExpect(status().isCreated()));
        String uuid=first.get("reservationId").asText();
        assertThat(second.get("reservationId").asText()).isEqualTo(uuid);
        send("/visits","one",input.replace("손님","다른이")).andExpect(status().isConflict());
        send("/visits","two",input).andExpect(status().isConflict());
        mvc.perform(get(ROOT+"/"+uuid).with(user("802"))).andExpect(status().isNotFound());
        mvc.perform(get(ROOT+"/me").with(user("801"))).andExpect(status().isOk())
                .andExpect(jsonPath("$.items[0].reservationId").value(uuid));
        mvc.perform(get("/api/v1/admin/reservations").with(user("802").roles("OWNER")))
                .andExpect(status().isOk()).andExpect(jsonPath("$.items[0].contact.name").value("손님"));
    }

    @Test
    @DisplayName("안주는 주류 최소 금액에서 제외하고 견적 후 가격 변경도 감지한다")
    void rejectsFoodOnlyAndStaleQuotes() throws Exception {
        send("/tables/quote","a",quote.replace("menuId\":801","menuId\":802"))
                .andExpect(status().is(422)).andExpect(jsonPath("$.shortfallKrw").value(200000));
        String stale=holdBody();
        db.update("UPDATE menu_items SET price_krw=250000 WHERE id=801");
        send("/tables","a",stale).andExpect(status().isConflict());
    }

    @Test
    @DisplayName("41세 이상은 테이블만 제한하고 미성년자는 일반 예약도 차단한다")
    void distinguishesTableAgeFromGeneralEligibility() throws Exception {
        db.update("UPDATE identity_checks SET birth_date=current_date-interval '41 years' WHERE member_id=801");
        send("/tables/quote","a",quote).andExpect(status().isForbidden());
        send("/visits","b",base+CONTACT+"}").andExpect(status().isCreated());
        db.update("UPDATE identity_checks SET birth_date=current_date-interval '15 years' WHERE member_id=801");
        send("/visits","c",base+CONTACT+"}").andExpect(status().isForbidden());
    }

    @Test
    @DisplayName("중복 선점을 막고 결제 기한이 지나면 좌석을 다시 공개한다")
    void releasesExpiredHold() throws Exception {
        hold();
        send("/tables/quote","x",quote).andExpect(status().isConflict());
        db.update("UPDATE reservations SET hold_until=now()-interval '1 minute' WHERE member_id=801");
        flow.expire();
        send("/tables/quote","x",quote).andExpect(status().isOk());
    }

    private void expect(String path,String json) {
        gateway.server.expect(requestTo("https://stub.invalid"+path)).andRespond(withSuccess(json,MediaType.APPLICATION_JSON));
    }

    private void callback(String uuid) throws Exception {
        mvc.perform(post("/api/v1/payments/webhook").header("Authorization","Bearer test-hook")
                .contentType(MediaType.APPLICATION_JSON).content("""
                    {"eventKey":"event","transactionRef":"tx","eventType":"APPROVED"}
                    """)).andExpect(status().isNoContent());
    }

    @Test
    @DisplayName("승인 통지를 중복 수신해도 한 번만 확정하고 취소 후 검증된 금액만 환불한다")
    void confirmsOnceAndRefundsOnlyApprovedAmount() throws Exception {
        String uuid=hold();
        expect("/payments/checkout","{\"checkoutUrl\":\"https://stub.invalid/pay\"}");
        String approval=db.json(Map.of("orderId",uuid,"transactionRef","tx","currency","KRW","amountKrw",40000,"state","APPROVED"));
        expect("/payments/status",approval);
        expect("/payments/status",approval);
        gateway.server.expect(requestTo("https://stub.invalid/refunds")).andRespond(req->{
            String key=(String)db.one("SELECT request_key FROM refunds").get("requestKey");
            return withSuccess(db.json(Map.of("requestKey",key,"reference","ref","amountKrw",40000,"state","SUCCEEDED")),
                    MediaType.APPLICATION_JSON).createResponse(req);
        });
        send("/"+uuid+"/payments","pay","").andExpect(status().isCreated());
        callback(uuid);
        callback(uuid);
        mvc.perform(get(ROOT+"/"+uuid).with(user("801"))).andExpect(status().isOk())
                .andExpect(jsonPath("$.state").value("CONFIRMED")).andExpect(jsonPath("$.items[0].unitKrw").value(200000));
        var preview=body(mvc.perform(get(ROOT+"/"+uuid+"/cancellation").with(user("801"))).andExpect(status().isOk()));
        send("/"+uuid+"/cancellation","cancel",db.json(Map.of("previewToken",preview.get("previewToken"))))
                .andExpect(status().isOk()).andExpect(jsonPath("$.refundKrw").value(40000));
        payments.refundPending();
        gateway.server.verify();
        assertThat(db.number("SELECT count(*) FROM refunds WHERE state='SUCCEEDED'")).isEqualTo(1);
        assertThat(db.number("SELECT count(*) FROM payment_events")).isEqualTo(1);
    }
}
