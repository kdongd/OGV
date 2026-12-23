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

    static long refund(long deposit,boolean special,boolean disclosed,Duration remaining,boolean noShow) {
        if (!disclosed) return deposit;
        if (noShow) return 0;
        if (remaining.compareTo(Duration.ofHours(1))<0) return (deposit+3)/4;
        if (special && remaining.compareTo(Duration.ofHours(24))<0) return (deposit+1)/2;
        return deposit;
    }
}
