package com.ogv.content;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;

import java.time.*;
import java.util.List;

import static com.ogv.content.WeeklyLineup.*;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.client.response.MockRestResponseCreators.*;

class WeeklyLineupTests {
    private static final String NEW_YEAR = "𝗝𝗔𝗡𝗨𝗔𝗥𝗬 1st WEEKLY LINEUP\n[DJ LINE UP]\n12/27 SUN\n12/28 MON\n12/29 TUE\n12/30 WED\n12/31 THU\n1/1 FRI\n1/2  SAT\n#OGVLINEUP";
    private static final String CAPTION = """
            𝗗𝗘𝗖𝗘𝗠𝗕𝗘𝗥 4th 𝗪𝗘𝗘𝗞𝗟𝗬 𝗟𝗜𝗡𝗘𝗨𝗣
            [DJ LINE UP]
            12/20 SUN
            12/21 MON
            12/22 TUE
            12/23 WED
            12/24 THU
            12/25 FRI
            12/26 SAT
            #OGVLINEUP
            """;
    private static final String LINK = "https://www.instagram.com/p/test/";
    private Post post(String caption) {
        return new Post(caption, LINK, OffsetDateTime.parse("2026-12-20T10:00:00+09:00"),
                "CAROUSEL_ALBUM", null, new Album(List.of(new Slide("IMAGE","https://example.org/cover",null),
                new Slide("IMAGE","https://example.org/lineup",null))));
    }

    @Test
    @DisplayName("조회 시점과 관계없이 게시물의 일요일부터 토요일까지 날짜를 읽는다")
    void readsPublishedWeekWithoutExpiry() {
        var week = extract(post(CAPTION));
        assertThat(week.start()).isEqualTo(LocalDate.of(2026,12,20));
        assertThat(week.end()).isEqualTo(LocalDate.of(2026,12,26));
    }

    @Test
    @DisplayName("주차가 연도를 걸쳐도 실제 날짜로 라인업을 선택한다")
    void selectsNewYearWeek() {
        var item = post(NEW_YEAR);
        var week = extract(new Post(NEW_YEAR,LINK,OffsetDateTime.parse("2027-01-01T04:00:00Z"),item.type(),null,item.children()));
        assertThat(week.start()).isEqualTo(LocalDate.of(2026,12,27));
        assertThat(week.end()).isEqualTo(LocalDate.of(2027,1,2));
    }

    @Test
    @DisplayName("제목이나 일정이 없어도 본문에 전용 태그가 있으면 대소문자 구분 없이 선택한다")
    void acceptsTagWithoutSchedule() {
        var item = extract(post("이번 주 #ogvlineup! #OGV"));
        assertThat(item.poster()).isEqualTo("https://example.org/lineup");
        assertThat(item.start()).isNull();
        assertThat(item.end()).isNull();
        assertThat(extract(post("#OGVLINEUP"))).isNotNull();
        assertThat(extract(post("12/32 SUN #OGVLINEUP")).start()).isNull();
    }

    @Test
    @DisplayName("이전 형식의 주간 본문도 태그가 없거나 다른 태그이면 제외한다")
    void rejectsMissingOrPartialTags() {
        for (var other : List.of("", "OGVLINEUP", "#OGVLINEUP2", "#OGVLINEUP_EVENT", "#OGVLINEUP행사", "#OGV")) {
            assertThat(extract(post(NEW_YEAR.replace("#OGVLINEUP", other)))).as(other).isNull();
        }
    }

    @Test
    @DisplayName("포스터 한 장은 그대로 사용하고 이미지가 없는 글은 제외한다")
    void supportsSinglePoster() {
        var item = post("#OGVLINEUP");
        var single = extract(new Post(item.caption(), LINK, item.timestamp(), "IMAGE","https://example.org/photo",null));
        assertThat(single.cover()).isEqualTo(single.poster()).isEqualTo("https://example.org/photo");
        assertThat(extract(new Post(item.caption(), LINK, item.timestamp(),item.type(),null,new Album(List.of())))).isNull();
    }

    @Test
    @DisplayName("통신 장애와 빈 피드에는 기존 포스터를 유지하고 새 주간 라인업으로만 교체한다")
    void keepsLastLineupUntilNextPosterArrives() {
        var builder=RestClient.builder().baseUrl("https://graph.instagram.com/v27.0");
        var server=MockRestServiceServer.bindTo(builder).build();
        String body="""
                {"data":[{"id":"42","caption":"%s","timestamp":"2026-12-20T12:00:00+0000",
                "permalink":"%s","media_type":"CAROUSEL_ALBUM","children":{"data":[
                {"media_type":"VIDEO","media_url":"https://example.org/movie","thumbnail_url":"https://example.org/still"},
                {"media_type":"IMAGE","media_url":"https://example.org/poster"}]}}]}
                """.formatted(CAPTION.replace("\n","\\n"),LINK);
        server.expect(req -> assertThat(req.getURI().getPath()).isEqualTo("/v27.0/123/media"))
                .andRespond(withSuccess(body,MediaType.APPLICATION_JSON));
        server.expect(req -> {}).andRespond(withServerError());
        server.expect(req -> {}).andRespond(withSuccess("{\"data\":[]}",MediaType.APPLICATION_JSON));
        String promo = body.replace("#OGVLINEUP", "#OGVLINEUP_PARTY").replace("2026-12-20","2026-12-29");
        server.expect(req -> {}).andRespond(withSuccess(promo,MediaType.APPLICATION_JSON));
        String next = body.replace(CAPTION.replace("\n","\\n"), NEW_YEAR.replace("\n","\\n"))
                .replace("2026-12-20","2026-12-27").replace("/poster","/new-poster");
        server.expect(req -> {}).andRespond(withSuccess(next,MediaType.APPLICATION_JSON));
        server.expect(req -> {}).andRespond(withSuccess(body,MediaType.APPLICATION_JSON));
        var service=new WeeklyLineup("123",builder.build());
        service.refresh();
        var result=service.lineup().getBody();
        assertThat(result).isNotNull();
        assertThat(result.cover()).isEqualTo("https://example.org/still");
        assertThat(result.poster()).isEqualTo("https://example.org/poster");
        service.refresh();
        assertThat(service.lineup().getBody()).isEqualTo(result);
        service.refresh();
        assertThat(service.lineup().getBody()).isEqualTo(result);
        service.refresh();
        assertThat(service.lineup().getBody()).isEqualTo(result);
        service.refresh();
        var updated=service.lineup().getBody();
        assertThat(updated.start()).isEqualTo(LocalDate.of(2026,12,27));
        assertThat(updated.poster()).isEqualTo("https://example.org/new-poster");
        service.refresh();
        assertThat(service.lineup().getBody()).isEqualTo(updated);
        server.verify();
    }
}
