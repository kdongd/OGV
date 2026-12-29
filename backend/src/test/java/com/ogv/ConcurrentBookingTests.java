package com.ogv;

import com.ogv.common.*;
import org.junit.jupiter.api.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.*;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.*;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import tools.jackson.databind.*;

import java.time.*;
import java.util.*;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest(properties={"ogv.jobs.enabled=false","spring.application.name=ogv-race-test"})
@AutoConfigureMockMvc
@Import(PostgresTestConfig.class)
class ConcurrentBookingTests {
    @Autowired Store db;
    @Autowired MockMvc mvc;
    @Autowired ObjectMapper mapper;

    @Test
    @DisplayName("두 회원이 동시에 같은 테이블을 선택해도 결제 선점은 한 건만 성공한다")
    void serializesIndependentTransactionsOnTheSameTable() throws Exception {
        LocalDate date=LocalDate.now(Checks.SEOUL).plusWeeks(1).with(java.time.DayOfWeek.FRIDAY);
        var time=date.atTime(22,0).atZone(Checks.SEOUL).toOffsetDateTime();
        db.update("INSERT INTO members(id,status,locale) VALUES(10,'ACTIVE','ko'),(11,'ACTIVE','ko')");
        db.update("""
                INSERT INTO identity_checks(member_id,provider,reference,birth_date,verified_at)
                SELECT id,'test',id::text,current_date-interval '24 years',now() FROM members
                """);
        db.update("""
                INSERT INTO business_days(business_date,opens_at,closes_at,day_kind,closed)
                VALUES(?,?,?,'WEEKEND',false)
                """,date,time.minusHours(1),time.plusHours(6));
        db.update("INSERT INTO venue_tables(id,code,zone,capacity,active) VALUES(10,'B','A',6,true)");
        db.update("INSERT INTO table_rates(table_id,day_kind,effective_from,minimum_krw) VALUES(10,'WEEKEND',?,250000)",date);
        db.update("INSERT INTO menu_items(id,name,category,price_krw,availability) VALUES(10,'술','ALCOHOL',250000,'ON_SALE')");
        String path="/api/v1/reservations/tables";
        var payloads=new HashMap<String,String>();
        for (String member:List.of("10","11")) {
            var input=Checks.fields("businessDate",date,"expectedAt",time,"tableId",10,"partySize",2,
                    "items",List.of(Map.of("menuId",10,"quantity",1)));
            var quote=mvc.perform(post(path+"/quote").with(csrf()).with(user(member))
                    .contentType(MediaType.APPLICATION_JSON).content(db.json(input)))
                    .andExpect(status().isOk()).andReturn().getResponse();
            input.put("quoteToken",mapper.readTree(quote.getContentAsByteArray()).get("quoteToken"));
            input.put("termsAccepted",true);
            input.put("contact",Map.of("name","고객","phone","01012345678"));
            payloads.put(member,db.json(input));
        }
        var ready=new java.util.concurrent.CyclicBarrier(2);
        try (var workers=java.util.concurrent.Executors.newFixedThreadPool(2)) {
            var tasks=payloads.entrySet().stream().map(entry->workers.submit(()->{
                ready.await(10,java.util.concurrent.TimeUnit.SECONDS);
                return mvc.perform(post(path).with(csrf()).with(user(entry.getKey()))
                        .header("Idempotency-Key","first").contentType(MediaType.APPLICATION_JSON).content(entry.getValue()))
                        .andReturn().getResponse().getStatus();
            })).toList();
            assertThat(List.of(tasks.getFirst().get(),tasks.getLast().get())).containsExactlyInAnyOrder(201,409);
        }
        assertThat(db.number("SELECT count(*) FROM table_allocations WHERE released_at IS NULL")).isOne();
        assertThat(db.number("SELECT count(*) FROM order_lines")).isOne();
        assertThat(db.number("SELECT count(*) FROM reservations")).isOne();
    }
}
