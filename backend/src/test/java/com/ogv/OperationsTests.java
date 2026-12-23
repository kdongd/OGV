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

@SpringBootTest(properties="ogv.jobs.enabled=false")
@AutoConfigureMockMvc
@Import(PostgresTestConfig.class)
@Transactional
class OperationsTests {
    @Autowired MockMvc mvc;
    @Autowired Store db;
    @Autowired ObjectMapper mapper;
    private static final String ADMIN="/api/v1/admin/";
    private final LocalDate day=LocalDate.now(Checks.SEOUL);

    @BeforeEach
    void seed() {
        db.update("""
                INSERT INTO members(id,status,locale,legal_name,phone,phone_checked_at)
                VALUES(901,'ACTIVE','ko','고객','01012345678',now()),(902,'ACTIVE','ko','관리자',null,null),
                      (903,'ACTIVE','ko','고객',null,null)
                """);
        db.update("""
                INSERT INTO identity_checks(member_id,provider,reference,birth_date,verified_at)
                VALUES(901,'test','ref',current_date-interval '25 years',now())
                """);
        db.update("INSERT INTO role_grants(member_id,role_code,granted_by) VALUES(902,'OWNER',903)");
        var start=day.atStartOfDay(Checks.SEOUL).toOffsetDateTime();
        db.update("INSERT INTO business_days(business_date,opens_at,closes_at,day_kind,closed) VALUES(?,?,?,?,false)",
                day,start,start.plusDays(1),com.ogv.venue.domain.DayKind.of(day).name());
    }

    private MockMultipartFile image() throws Exception {
        var bytes=new java.io.ByteArrayOutputStream();
        javax.imageio.ImageIO.write(new java.awt.image.BufferedImage(5,5,1),"png",bytes);
        return new MockMultipartFile("photo","test.png","image/png",bytes.toByteArray());
    }

    private JsonNode read(ResultActions result) throws Exception {
        return mapper.readTree(result.andReturn().getResponse().getContentAsByteArray());
    }

    @Test
    @DisplayName("미연결 킵술은 검증된 이름과 전화번호가 유일하게 일치할 때만 보이고 사진은 비공개다")
    void linksOnlyUniqueVerifiedBottleOwners() throws Exception {
        db.update("UPDATE members SET phone='01012345678',phone_checked_at=now() WHERE id=903");
        var bottle=read(mvc.perform(multipart(ADMIN+"bottles").file(image()).param("contactName","고객")
                .param("contactPhone","+82 10-1234-5678").param("bottleName","위스키")
                .header("Idempotency-Key","store").with(user("902").roles("OWNER")).with(csrf()))
                .andExpect(status().isCreated()).andExpect(jsonPath("$.expiresOn").value(day.plusMonths(1).toString())));
        String path=ADMIN+"bottles/"+bottle.get("bottleId").asLong();
        mvc.perform(get("/api/v1/bottles/me").with(user("901"))).andExpect(jsonPath("$.items.length()").value(0));
        db.update("UPDATE members SET phone_checked_at=null WHERE id=903");
        mvc.perform(get("/api/v1/bottles/me").with(user("901"))).andExpect(jsonPath("$.items.length()").value(1));
        mvc.perform(get("/api/v1/bottles/me").with(user("903"))).andExpect(jsonPath("$.items.length()").value(0));
        mvc.perform(get(path+"/photo").with(user("901"))).andExpect(status().isForbidden());
        mvc.perform(get(path+"/photo").with(user("902").roles("OWNER"))).andExpect(content().contentType("image/jpeg"));
        mvc.perform(post(path+"/return").with(user("902").roles("OWNER")).with(csrf())).andExpect(status().isOk());
        assertThat(db.number("SELECT count(*) FROM notifications WHERE state='CANCELLED'")).isOne();
        mvc.perform(multipart(path+"/restore").file(image()).with(user("902").roles("OWNER")).with(csrf()))
                .andExpect(status().isOk());
        assertThat(db.number("SELECT count(*) FROM notifications WHERE state='WAITING'")).isOne();
    }

    @Test
    @DisplayName("회원에게는 분실물 접수 결과만 반환하고 사진과 문의 내용은 관리자에게만 제공한다")
    void keepsFoundPhotosAndInquiriesPrivate() throws Exception {
        var item=read(mvc.perform(multipart(ADMIN+"found-items").file(image()).with(user("902").roles("OWNER")).with(csrf()))
                .andExpect(status().isCreated()).andExpect(jsonPath("$.businessDate").value(day.toString())));
        mvc.perform(post("/api/v1/lost-inquiries").with(csrf()).with(user("901"))
                .contentType(MediaType.APPLICATION_JSON).content(db.json(Map.of("businessDate",day,"category","지갑",
                        "description","검은 지갑","replyTo","reply@example.org"))))
                .andExpect(status().isCreated()).andExpect(content().string("{\"accepted\":true}"));
        mvc.perform(get(ADMIN+"found-items/"+item.get("itemId").asLong()+"/photo").with(user("901")))
                .andExpect(status().isForbidden());
        mvc.perform(get(ADMIN+"lost-inquiries").with(user("902").roles("OWNER")))
                .andExpect(status().isOk()).andExpect(jsonPath("$.items[0].category").value("지갑"));
    }

    @Test
    @DisplayName("지급 버튼을 다시 눌러도 같은 영업일에 프리드링크를 두 번 지급하지 않는다")
    void limitsDrinksPerBusinessDay() throws Exception {
        for (String key:List.of("first","first","second")) {
            mvc.perform(post(ADMIN+"benefit-grants").with(user("902").roles("OWNER")).with(csrf())
                    .header("Idempotency-Key",key).contentType(MediaType.APPLICATION_JSON)
                    .content("{\"memberId\":901,\"benefit\":\"FREE_DRINK\"}"))
                    .andExpect(key.equals("first")?status().isCreated():status().isConflict());
        }
        assertThat(db.number("SELECT count(*) FROM benefit_grants")).isOne();
    }

    @Test
    @DisplayName("유료 테이블 예약자가 예약번호를 생략해도 프리드링크는 차단하고 샴페인만 지급한다")
    void prioritizesTableBenefitWithoutReservationNumber() throws Exception {
        db.update("""
                INSERT INTO reservations(public_id,member_id,check_id,day_id,day_kind,kind,policy_id,expected_at,
                    party_size,contact_name,contact_phone,state)
                SELECT gen_random_uuid(),901,i.id,d.id,d.day_kind,'TABLE',p.id,now(),3,'고객','01012345678','ARRIVED'
                FROM business_days d CROSS JOIN identity_checks i CROSS JOIN booking_policies p WHERE i.member_id=901
                """);
        for (var type:List.of("FREE_DRINK","CHAMPAGNE")) {
            mvc.perform(post(ADMIN+"benefit-grants").with(user("902").roles("OWNER")).with(csrf())
                    .header("Idempotency-Key",type).contentType(MediaType.APPLICATION_JSON)
                    .content(db.json(Map.of("memberId",901,"benefit",type))))
                    .andExpect(type.equals("CHAMPAGNE")?status().isCreated():status().isConflict());
        }
    }

    @Test
    @DisplayName("사장은 팀장 지정과 해제만 할 수 있다")
    void restrictsOwnerRoleChanges() throws Exception {
        for (String role:List.of("OWNER","LEAD")) {
            mvc.perform(put(ADMIN+"roles/901").with(user("902").roles("OWNER")).with(csrf())
                    .contentType(MediaType.APPLICATION_JSON).content(db.json(Map.of("role",role))))
                    .andExpect(role.equals("OWNER")?status().isForbidden():status().isOk());
        }
        mvc.perform(delete(ADMIN+"roles/901").with(user("902").roles("OWNER")).with(csrf()))
                .andExpect(status().isNoContent());
        assertThat(db.number("SELECT count(*) FROM role_grants WHERE member_id=901 AND revoked_at IS NULL")).isZero();
    }

    @Test
    @DisplayName("예약 발행 전에는 게시물이 숨겨지고 공개된 뒤에는 선택한 번역을 제공한다")
    void respectsPublicationTimeAndLocale() throws Exception {
        var draft=Checks.fields("kind","NOTICE","texts",List.of(Map.of("locale","ko","title","공지","body","내용"),
                Map.of("locale","en","title","News","body","Details")));
        var post=read(mvc.perform(post(ADMIN+"posts").with(user("902").roles("OWNER")).with(csrf())
                .contentType(MediaType.APPLICATION_JSON).content(db.json(draft))).andExpect(status().isCreated()));
        mvc.perform(get("/api/v1/posts")).andExpect(jsonPath("$.items.length()").value(0));
        draft.put("publishedAt",OffsetDateTime.now().minusDays(1));
        mvc.perform(put(ADMIN+"posts/"+post.get("postId").asLong()).with(user("902").roles("OWNER")).with(csrf())
                .contentType(MediaType.APPLICATION_JSON).content(db.json(draft))).andExpect(status().isOk());
        mvc.perform(get("/api/v1/posts").param("locale","en")).andExpect(jsonPath("$.items[0].title").value("News"));
    }
}
