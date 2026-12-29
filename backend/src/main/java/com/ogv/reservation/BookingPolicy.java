package com.ogv.reservation;

import com.ogv.common.*;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;

import java.time.*;
import java.util.*;

import static com.ogv.common.Checks.*;

@RestController
@RequestMapping("/api/v1/admin/booking-policies")
@RequiredArgsConstructor
public class BookingPolicy {
    private final Store db;

    public record Rules(Set<@NotBlank String> specialZones, @Positive Integer groupMinimum, boolean penaltyDisclosed) {
        boolean special(String zone,int party) {
            return penaltyDisclosed && ((specialZones!=null && specialZones.contains(zone))
                    || (groupMinimum!=null && party>=groupMinimum));
        }
    }

    public record Settings(@NotNull OffsetDateTime effectiveFrom, @Min(19) int tableAgeLimit,
            @Positive @Max(100000) long depositCapKrw, @Positive int holdMinutes,
            @NotBlank String notice, @NotNull @Valid Rules rules) {}
    public record Version(long id,Settings settings) {}

    Version current() {
        var row=db.one("""
                SELECT id,effective_from,age_limit AS table_age_limit,deposit_cap_krw,hold_minutes,notice,rules
                FROM booking_policies WHERE effective_from<=now() ORDER BY effective_from DESC LIMIT 1
                """);
        long id=(long)row.remove("id");
        return new Version(id,db.read(db.json(row),Settings.class));
    }

    @GetMapping
    public Settings settings() { return current().settings(); }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public Object create(@Valid @RequestBody Settings value) {
        return Map.of("policyId",db.number("""
                INSERT INTO booking_policies(effective_from,age_limit,deposit_cap_krw,hold_minutes,notice,rules)
                VALUES(?,?,?,?,?,?::jsonb) RETURNING id
                """,value.effectiveFrom,value.tableAgeLimit,value.depositCapKrw,value.holdMinutes,value.notice,db.json(value.rules)));
    }

    static String terms(long paid,boolean special,boolean disclosed,OffsetDateTime visit) {
        if (!disclosed) return "예약금 20% 한도. 취소·노쇼 시 전액 환급.";
        var at=visit.atZoneSameInstant(SEOUL);
        var format=java.time.format.DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm");
        String one=at.minusHours(1).format(format);
        String early=special
                ? "지정 구역·단체 40% 한도. "+at.minusHours(24).format(format)+"까지 전액, 이후 "+one
                  +"까지 "+refund(paid,true,true,Duration.ofHours(1),false)+"원 환급."
                : "일반 20% 한도. "+one+"까지 전액 환급.";
        return early+" 이후 취소 시 "+refund(paid,special,true,Duration.ZERO,false)
                +"원 환급. 사전 연락 없이 방문하지 않아 매장에서 노쇼로 확인하면 예약금 "+paid
                +"원을 위약금으로 공제합니다. 모든 시각은 한국 기준입니다.";
    }

    static long refund(long deposit,boolean special,boolean disclosed,Duration remaining,boolean noShow) {
        if (!disclosed) return deposit;
        if (noShow) return 0;
        if (remaining.compareTo(Duration.ofHours(1))<0) return (deposit+3)/4;
        if (special && remaining.compareTo(Duration.ofHours(24))<0) return (deposit+1)/2;
        return deposit;
    }
}
