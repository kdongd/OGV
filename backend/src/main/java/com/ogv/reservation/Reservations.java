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
@RequestMapping("/api/v1")
@RequiredArgsConstructor
public class Reservations {
    private final Store db;
    private final ReservationFlow flow;

    private static final String SELECT="""
            SELECT r.id cursor_id,r.public_id reservation_id,r.kind,d.business_date,r.expected_at,r.party_size,r.state,
                coalesce(b.table_code,t.code) table_code,b.deposit_krw,p.state payment_state,
                f.state refund_state,f.amount_krw refund_krw,
                (SELECT jsonb_agg(jsonb_build_object('menuId',l.menu_id,'name',l.item_name,'quantity',l.quantity,
                     'unitKrw',l.unit_krw,'isAlcohol',l.is_alcohol) ORDER BY l.id)
                     FROM order_lines l WHERE l.reservation_id=r.id) items,
            """;
    private static final String MINE=SELECT+"""
            CASE WHEN r.state='PENDING_PAYMENT' THEN r.hold_until END AS hold_expires_at,
            (SELECT reason FROM reservation_events WHERE reservation_id=r.id AND event_type='CANCELLED'
             ORDER BY id DESC LIMIT 1) cancellation_reason
            """;
    private static final String DESK=SELECT+"""
            r.member_id,jsonb_strip_nulls(jsonb_build_object('name',r.contact_name,'phone',r.contact_phone,
                'email',r.contact_email)) contact
            """;
    private static final String FROM="""
            FROM reservations r JOIN business_days d ON r.day_id=d.id
            LEFT JOIN table_bookings b ON b.reservation_id=r.id
            LEFT JOIN table_allocations a ON a.reservation_id=r.id AND a.released_at IS NULL
            LEFT JOIN venue_tables t ON t.id=a.table_id
            LEFT JOIN payments p ON p.reservation_id=r.id LEFT JOIN refunds f ON f.payment_id=p.id
            """;

    @GetMapping("/reservations/me")
    public Object mine(@RequestParam(required=false) String cursor,@RequestParam(defaultValue="20") int limit) {
        return db.page(MINE+FROM+" WHERE r.member_id=?",cursor,limit,actor());
    }

    @GetMapping("/admin/reservations")
    public Object list(@RequestParam(required=false) LocalDate businessDate,@RequestParam(required=false) String state,
                       @RequestParam(required=false) String kind,@RequestParam(required=false) String cursor,
                       @RequestParam(defaultValue="20") int limit) {
        return db.page(DESK+FROM+" WHERE (?::date IS NULL OR d.business_date=?) AND r.state=coalesce(?,r.state) AND r.kind=coalesce(?,r.kind)",
                cursor,limit,businessDate,businessDate,state,kind);
    }

    @GetMapping("/reservations/{uuid}")
    public Object detail(@PathVariable UUID uuid) {
        var result=db.one(MINE+FROM+" WHERE r.public_id=? AND r.member_id=?",uuid,actor());
        result.remove("cursorId");
        return result;
    }

    @GetMapping("/admin/reservations/{uuid}")
    public Object adminDetail(@PathVariable UUID uuid) {
        var result=db.one(DESK+FROM+" WHERE r.public_id=?",uuid);
        result.remove("cursorId");
        return result;
    }

    public record Allocation(@Positive long tableId) {}
    public record Cancel(@NotBlank String previewToken) {}
    public record Reason(@NotBlank String reason) {}

    @PostMapping("/admin/reservations/{uuid}/arrival")
    @Transactional
    public Object arrival(@PathVariable UUID uuid) {
        var row=flow.lock(uuid,null);
        check("CONFIRMED".equals(row.get("state")) && (long)row.get("dayId")==db.currentDay(),"현재 영업일의 확정 예약이 아닙니다.");
        long id=(long)row.get("id");
        db.update("UPDATE reservations SET state='ARRIVED' WHERE id=?",id);
        flow.event(id,"ARRIVED",actor(),null);
        return Map.of("state","ARRIVED");
    }

    @PutMapping("/admin/reservations/{uuid}/allocation")
    @Transactional
    public Object allocate(@PathVariable UUID uuid,@RequestBody @Valid Allocation body) {
        var row=flow.lock(uuid,null);
        check("VISIT".equals(row.get("kind")) && "ARRIVED".equals(row.get("state"))
                && (long)row.get("dayId")==db.currentDay(),"오늘 도착한 일반 방문 예약만 배정할 수 있습니다.");
        long id=(long)row.get("id");
        db.number("SELECT id FROM venue_tables WHERE id=? AND active AND capacity>=? FOR UPDATE",body.tableId,row.get("partySize"));
        flow.release(id);
        db.update("""
                INSERT INTO table_allocations(day_id,table_id,reservation_id,kind,state) VALUES(?,?,?,'VISIT','ASSIGNED')
                """,row.get("dayId"),body.tableId,id);
        flow.event(id,"ALLOCATED",actor(),null);
        return body;
    }

    @GetMapping("/reservations/{uuid}/cancellation")
    public Object preview(@PathVariable UUID uuid) { return flow.preview(uuid); }

    @PostMapping("/reservations/{uuid}/cancellation")
    public Object cancel(@PathVariable UUID uuid,@RequestHeader("Idempotency-Key") String key,
                         @Valid @RequestBody Cancel body) {
        return flow.cancel(uuid,key,body.previewToken,"CUSTOMER",false);
    }

    @PostMapping("/admin/reservations/{uuid}/cancellation")
    public Object reject(@PathVariable UUID uuid,@RequestHeader("Idempotency-Key") String key,
                         @Valid @RequestBody Reason body) {
        return flow.cancel(uuid,key,null,body.reason,false);
    }

    @PostMapping("/admin/reservations/{uuid}/no-show")
    public Object noShow(@PathVariable UUID uuid,@RequestHeader("Idempotency-Key") String key) {
        return flow.cancel(uuid,key,null,"NO_SHOW",true);
    }

    @GetMapping("/admin/refunds")
    public Object refunds(@RequestParam(required=false) String state,@RequestParam(required=false) String cursor,
                          @RequestParam(defaultValue="20") int limit) {
        return db.page("""
                SELECT f.id cursor_id,f.id refund_id,r.public_id reservation_id,f.amount_krw,f.state
                FROM refunds f JOIN payments p ON f.payment_id=p.id JOIN reservations r ON r.id=p.reservation_id
                WHERE f.state=coalesce(?,f.state)
                """,cursor,limit,state);
    }
}
