package com.ogv.benefit;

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
@RequestMapping("/api/v1")
@RequiredArgsConstructor
public class Benefits {
    private final Store db;
    public enum Kind { FREE_DRINK, CHAMPAGNE }
    public enum Cycle { DAY, WEEK, MONTH, BOOKING }
    public record Policy(@NotNull Kind benefit,@NotBlank String itemName,@Positive int quantity,
                         @NotNull Cycle cycle,@NotNull Boolean weekendEnabled,@NotNull LocalDate effectiveFrom,
                         @NotNull Boolean enabled) {}
    public record Grant(@Positive long memberId, UUID reservationId,@NotNull Kind benefit) {}
    private static final String COLUMNS="benefit,item_name,quantity,cycle,weekend_enabled,effective_from,enabled";
    private static final String CURRENT="SELECT DISTINCT ON(benefit) id,"+COLUMNS+
            " FROM benefit_policies WHERE effective_from<=? ORDER BY benefit,effective_from DESC";

    @GetMapping("/benefits")
    public Object visible(@RequestParam LocalDate businessDate) {
        return db.rows("SELECT "+COLUMNS+" FROM ("+CURRENT+") p WHERE enabled AND (weekend_enabled OR ?)",
                businessDate,!weekend(businessDate));
    }

    private boolean weekend(LocalDate date) {
        return com.ogv.venue.domain.DayKind.of(date)==com.ogv.venue.domain.DayKind.WEEKEND;
    }

    @GetMapping("/admin/benefit-policies")
    public Object policies() {
        return db.rows("SELECT "+COLUMNS+" FROM benefit_policies ORDER BY effective_from DESC,id DESC");
    }

    @PostMapping("/admin/benefit-policies")
    @ResponseStatus(HttpStatus.CREATED)
    public Object create(@Valid @RequestBody Policy p) {
        require((p.benefit==Kind.CHAMPAGNE)==(p.cycle==Cycle.BOOKING),"혜택 지급 주기를 확인해 주세요.");
        return Map.of("policyId",db.number("INSERT INTO benefit_policies("+COLUMNS+") VALUES(?,?,?,?,?,?,?) RETURNING id",
                p.benefit.name(),p.itemName,p.quantity,p.cycle.name(),p.weekendEnabled,p.effectiveFrom,p.enabled));
    }

    @GetMapping("/members/me/benefits")
    public Object mine(@RequestParam LocalDate businessDate) {
        return options(actor(),businessDate,null).stream().map(option->option.view).toList();
    }

    record Option(Map<String,Object> view,long policyId,LocalDate start,Long booking) {}

    private List<Option> options(long member,LocalDate date,UUID reservation) {
        var day=db.one("SELECT id,closed FROM business_days WHERE business_date=?",date);
        var bookings=db.rows("""
                SELECT r.id,r.public_id,r.state FROM reservations r WHERE member_id=? AND day_id=?
                AND kind='TABLE' AND state IN ('CONFIRMED','ARRIVED','PENDING_PAYMENT')
                ORDER BY (state='ARRIVED') DESC,id
                """,member,day.get("id"));
        Long selected=bookings.stream().filter(b->(reservation==null || reservation.equals(b.get("publicId")))
                && !"PENDING_PAYMENT".equals(b.get("state"))).map(b->(Long)b.get("id")).findFirst().orElse(null);
        boolean verified=db.number("""
                SELECT count(*) FROM identity_checks WHERE member_id=? AND revoked_at IS NULL
                AND (valid_until IS NULL OR valid_until>now()) AND extract(year FROM birth_date)<=?
                """,member,LocalDate.now(SEOUL).getYear()-19)>0;
        List<Option> result=new ArrayList<>();
        for (var p:db.rows(CURRENT,date)) {
            boolean drink="FREE_DRINK".equals(p.get("benefit"));
            LocalDate start=switch ((String)p.get("cycle")) {
                case "WEEK" -> date.minusDays(date.getDayOfWeek().getValue()-1);
                case "MONTH" -> date.withDayOfMonth(1);
                default -> date;
            };
            boolean given=db.number("""
                    SELECT count(*) FROM benefit_grants g JOIN business_days d ON g.day_id=d.id
                    WHERE g.member_id=? AND g.voided_at IS NULL AND g.benefit=?
                    AND ((? AND d.business_date BETWEEN ? AND ?) OR (NOT ? AND g.reservation_id=?))
                    """,member,p.get("benefit"),drink,start,date,drink,selected)>0;
            boolean other=db.number("""
                    SELECT count(*) FROM benefit_grants WHERE member_id=? AND day_id=? AND voided_at IS NULL AND benefit<>?
                    """,member,day.get("id"),p.get("benefit"))>0;
            boolean eligible=verified && !given && !other && !(boolean)day.get("closed") && (boolean)p.get("enabled")
                    && (!weekend(date) || (boolean)p.get("weekendEnabled")) && (drink?bookings.isEmpty():selected!=null);
            result.add(new Option(fields("benefit",p.get("benefit"),"eligible",eligible,"granted",given,
                    "quantity",p.get("quantity"),"itemName",p.get("itemName")),(long)p.get("id"),start,drink?null:selected));
        }
        return result;
    }

    @PostMapping("/admin/benefit-grants")
    @ResponseStatus(HttpStatus.CREATED)
    public Object grant(@RequestHeader("Idempotency-Key") String key,@Valid @RequestBody Grant body) {
        return db.once("benefit",key,body,()->{
            long day=db.currentDay();
            db.number("SELECT id FROM members WHERE id=? AND status='ACTIVE' FOR UPDATE",body.memberId);
            var date=(LocalDate)db.one("SELECT business_date FROM business_days WHERE id=?",day).get("businessDate");
            if (body.reservationId!=null) {
                db.number("""
                        SELECT id FROM reservations WHERE public_id=? AND day_id=? AND member_id=? AND kind=?
                        AND state IN ('CONFIRMED','ARRIVED')
                        """,body.reservationId,day,body.memberId,body.benefit==Kind.FREE_DRINK?"VISIT":"TABLE");
            }
            var choice=options(body.memberId,date,body.reservationId).stream()
                    .filter(o->body.benefit.name().equals(o.view.get("benefit"))).findFirst().orElseThrow(ApiException::notFound);
            check((boolean)choice.view.get("eligible"),"이미 지급했거나 지급 대상이 아닙니다.");
            long id=db.number("""
                    INSERT INTO benefit_grants(member_id,day_id,reservation_id,reservation_kind,policy_id,benefit,
                        period_start,granted_by) VALUES(?,?,?,?,?,?,?,?) RETURNING id
                    """,body.memberId,day,choice.booking,choice.booking==null?null:"TABLE",choice.policyId,
                    body.benefit.name(),choice.start,actor());
            return fields("grantId",id,"benefit",body.benefit,"quantity",choice.view.get("quantity"));
        });
    }
}
