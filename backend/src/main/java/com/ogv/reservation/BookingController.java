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
@RequestMapping("/api/v1/reservations")
@RequiredArgsConstructor
public class BookingController {
    private final Store db;
    private final BookingPolicy policy;
    private final ReservationFlow flow;

    public record Contact(@NotBlank String name,String phone,@Email String email) {}
    public record Visit(@NotNull LocalDate businessDate,@NotNull OffsetDateTime expectedAt,
                        @Positive int partySize,@NotNull @Valid Contact contact) {}
    public record Selection(@Positive long menuId,@Positive int quantity) {}
    public record Quote(@NotNull LocalDate businessDate,@NotNull OffsetDateTime expectedAt,@Positive int partySize,
                        @Positive long tableId,@NotEmpty List<@NotNull @Valid Selection> items) {}
    public record Hold(@NotNull LocalDate businessDate,@NotNull OffsetDateTime expectedAt,@Positive int partySize,
                       @Positive long tableId,@NotEmpty List<@NotNull @Valid Selection> items,
                       @NotNull @Valid Contact contact,@NotBlank String quoteToken,@AssertTrue boolean termsAccepted) {}
    record Eligibility(long day,long verification,String kind,BookingPolicy.Version policy) {}
    record Line(long menuId,String name,long price,int quantity,boolean alcohol) {}
    record Offer(Eligibility eligibility,Map<String,Object> table,List<Line> lines,String token,long alcohol,
                 long total,long deposit,boolean special) {}

    private Eligibility eligible(LocalDate date,OffsetDateTime expected,boolean table) {
        var day=db.one("""
                SELECT id,day_kind,closed,visit_limit,opens_at,closes_at FROM business_days
                WHERE business_date=? FOR UPDATE
                """,date);
        check(!Boolean.TRUE.equals(day.get("closed")) && !expected.isBefore((OffsetDateTime)day.get("opensAt"))
                && expected.isBefore((OffsetDateTime)day.get("closesAt")) && expected.isAfter(OffsetDateTime.now()),
                "영업시간과 방문 예정 시각을 확인해 주세요.");
        var checks=db.rows("""
                SELECT id,birth_date FROM identity_checks WHERE member_id=? AND revoked_at IS NULL
                AND (valid_until IS NULL OR valid_until>now()) ORDER BY verified_at DESC LIMIT 1
                """,actor());
        allowed(!checks.isEmpty(),"본인인증이 필요합니다.");
        LocalDate birth=(LocalDate)checks.getFirst().get("birthDate");
        var version=policy.current();
        allowed(LocalDate.now(SEOUL).getYear()-birth.getYear()>=19,"성인만 예약할 수 있습니다.");
        allowed(!table || Period.between(birth,date).getYears()<version.settings().tableAgeLimit(),
                "테이블 예약 연령 조건을 확인해 주세요.");
        long id=(long)day.get("id");
        String kind=(String)day.get("dayKind");
        if (!table) {
            check(kind.equals("WEEKDAY"),"일반 방문 예약은 일요일부터 목요일까지 가능합니다.");
            Integer limit=(Integer)day.get("visitLimit");
            check(limit==null || db.number("""
                    SELECT count(*) FROM reservations WHERE day_id=? AND kind='VISIT'
                    AND state IN ('REQUESTED','CONFIRMED','ARRIVED')
                    """,id)<limit,"일반 방문 예약이 마감되었습니다.");
        }
        return new Eligibility(id,(long)checks.getFirst().get("id"),kind,version);
    }

    private long reserve(UUID uuid,Eligibility e,OffsetDateTime expected,int size,Contact info,OffsetDateTime until) {
        String phone=info.phone==null || info.phone.isBlank() ? null : phone(info.phone);
        String mail=info.email==null || info.email.isBlank() ? null : info.email.strip();
        require(phone!=null || mail!=null,"전화번호 또는 이메일을 입력해 주세요.");
        return db.number("""
                INSERT INTO reservations(public_id,member_id,check_id,day_id,day_kind,kind,policy_id,
                   expected_at,party_size,contact_name,contact_phone,contact_email,state,hold_until)
                VALUES(?,?,?,?,?,?,?,?,?,?,?,?,?,?) RETURNING id
                """,uuid,actor(),e.verification,e.day,e.kind,until==null?"VISIT":"TABLE",e.policy.id(),
                expected,size,info.name.strip(),phone,mail,until==null?"CONFIRMED":"PENDING_PAYMENT",until);
    }

    @PostMapping("/visits")
    @ResponseStatus(HttpStatus.CREATED)
    public Object visit(@RequestHeader("Idempotency-Key") String key,@Valid @RequestBody Visit input) {
        return db.once("visit",key,input,()->{
            var e=eligible(input.businessDate,input.expectedAt,false);
            UUID uuid=UUID.randomUUID();
            long id=reserve(uuid,e,input.expectedAt,input.partySize,input.contact,null);
            flow.event(id,"CONFIRMED",actor(),null);
            return Map.of("reservationId",uuid,"state","CONFIRMED");
        });
    }

    private Offer price(Quote input) {
        var e=eligible(input.businessDate,input.expectedAt,true);
        var settings=e.policy.settings();
        var table=db.one("""
                SELECT t.code,t.capacity,t.zone,r.id rate_id,r.minimum_krw
                FROM venue_tables t JOIN table_rates r ON t.id=r.table_id
                WHERE t.id=? AND t.active AND r.day_kind=? AND r.effective_from<=?
                ORDER BY r.effective_from DESC LIMIT 1 FOR UPDATE OF t
                """,input.tableId,e.kind,input.businessDate);
        check(input.partySize<=(int)table.get("capacity"),"테이블 정원을 초과했습니다.");
        check(db.number("SELECT count(*) FROM table_allocations WHERE day_id=? AND table_id=? AND released_at IS NULL",
                e.day,input.tableId)==0,"이미 선택된 테이블입니다.");
        List<Line> lines=new ArrayList<>();
        long total=0,alcohol=0;
        var counts=new TreeMap<Long,Integer>();
        for (var item:input.items) require(counts.put(item.menuId,item.quantity)==null,"같은 메뉴는 수량으로 입력해 주세요.");
        var items=db.rows("""
                SELECT id,name,price_krw,category FROM menu_items WHERE availability='ON_SALE'
                AND id=ANY(string_to_array(?,',')::bigint[]) ORDER BY id FOR SHARE
                """,String.join(",",counts.keySet().stream().map(Object::toString).toList()));
        check(items.size()==counts.size(),"판매할 수 없는 메뉴가 있습니다.");
        for (var item:items) {
            long id=(long)item.get("id");
            long price=(long)item.get("priceKrw");
            int qty=counts.get(id);
            boolean drink="ALCOHOL".equals(item.get("category"));
            require(price<=(Long.MAX_VALUE-total)/qty,"주문 금액을 확인해 주세요.");
            total+=price*qty;
            if (drink) alcohol+=price*qty;
            lines.add(new Line(id,(String)item.get("name"),price,qty,drink));
        }
        long minimum=(long)table.get("minimumKrw");
        if (alcohol<minimum) throw new ApiException(HttpStatus.UNPROCESSABLE_CONTENT,"MINIMUM_NOT_MET",
                "주류 최소 주문금액이 부족합니다.",minimum-alcohol);
        boolean special=settings.rules().special((String)table.get("zone"),input.partySize);
        // Apply the ratio without overflowing when a client submits a large quantity.
        int percentage=special?40:20;
        long deposit=Math.min(settings.depositCapKrw(),total/100*percentage+total%100*percentage/100);
        check(deposit>0,"예약금을 산정할 수 없습니다.");
        String token=db.fingerprint(List.of(actor(),input,e,table,lines,deposit));
        return new Offer(e,table,lines,token,alcohol,total,deposit,special);
    }

    @PostMapping("/tables/quote")
    @Transactional
    public Object quote(@RequestBody @Valid Quote input) {
        var offer=price(input);
        var settings=offer.eligibility.policy.settings();
        String terms=BookingPolicy.terms(offer.deposit,offer.special,settings.rules().penaltyDisclosed(),input.expectedAt);
        return fields("quoteToken",offer.token,"alcoholKrw",offer.alcohol,"minimumKrw",offer.table.get("minimumKrw"),
                "totalKrw",offer.total,"depositKrw",offer.deposit,"notice",settings.notice()+" "+terms);
    }

    @PostMapping("/tables")
    @ResponseStatus(HttpStatus.CREATED)
    public Object hold(@RequestHeader("Idempotency-Key") String key,@Valid @RequestBody Hold input) {
        return db.once("hold",key,input,()->{
            var offer=price(new Quote(input.businessDate,input.expectedAt,input.partySize,input.tableId,input.items));
            check(offer.token.equals(input.quoteToken),"가격이나 조건이 변경되었습니다. 견적을 다시 확인해 주세요.");
            UUID uuid=UUID.randomUUID();
            var e=offer.eligibility;
            var until=OffsetDateTime.now(SEOUL).plusMinutes(e.policy.settings().holdMinutes());
            if (until.isAfter(input.expectedAt)) until=input.expectedAt;
            long id=reserve(uuid,e,input.expectedAt,input.partySize,input.contact,until);
            var table=offer.table;
            db.update("""
                    INSERT INTO table_bookings(reservation_id,kind,day_kind,table_id,rate_id,capacity,minimum_krw,
                        basis_krw,deposit_krw,terms_code,accepted_at,table_code)
                    VALUES(?,'TABLE',?,?,?,?,?,?,?,?,now(),?)
                    """,id,e.kind,input.tableId,table.get("rateId"),table.get("capacity"),table.get("minimumKrw"),
                    offer.total,offer.deposit,offer.special?"SPECIAL":"STANDARD",table.get("code"));
            db.update("""
                    INSERT INTO table_allocations(day_id,table_id,reservation_id,kind,booking_id,state,expires_at)
                    VALUES(?,?,?,'TABLE',?,'HELD',?)
                    """,e.day,input.tableId,id,id,until);
            for (Line line:offer.lines) {
                db.update("""
                        INSERT INTO order_lines(reservation_id,menu_id,item_name,unit_krw,quantity,is_alcohol)
                        VALUES(?,?,?,?,?,?)
                        """,id,line.menuId,line.name,line.price,line.quantity,line.alcohol);
            }
            return fields("reservationId",uuid,"state","PENDING_PAYMENT","depositKrw",offer.deposit,"holdExpiresAt",until);
        });
    }
}
