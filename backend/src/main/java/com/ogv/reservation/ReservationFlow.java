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

import org.springframework.stereotype.Service;
import org.springframework.scheduling.annotation.Scheduled;

@Service
@RequiredArgsConstructor
public class ReservationFlow {
    private final Store db;

    void event(long id,String type,Long actor,String reason) {
        db.update("""
                INSERT INTO reservation_events(reservation_id,event_type,actor_id,reason,details)
                VALUES(?,?,?,?,'{}')
                """,id,type,actor,reason);
        if (Set.of("ARRIVED","ALLOCATED","EXPIRED").contains(type)) return;
        db.update("""
                INSERT INTO notifications(dedup_key,recipient_id,reservation_id,template_code,locale,state,scheduled_at)
                SELECT concat(r.id,':',?::text,':',m.id),m.id,r.id,
                       CASE WHEN m.id=r.member_id THEN ? ELSE 'ADMIN_'||? END,m.locale,'WAITING',now()
                FROM reservations r JOIN members m ON (m.id=r.member_id OR EXISTS
                    (SELECT FROM role_grants g WHERE g.member_id=m.id AND g.revoked_at IS NULL))
                WHERE r.id=? AND m.status='ACTIVE' ON CONFLICT DO NOTHING
                """,type,type,type,id);
    }

    Map<String,Object> lock(UUID uuid,Long owner) {
        return db.one("""
                SELECT r.id,r.member_id,r.day_id,r.kind,r.state,r.party_size,r.expected_at,r.hold_until,
                       b.deposit_krw,b.terms_code,p.id payment_id,p.amount_krw,p.state payment_state,
                       coalesce((v.rules->>'penaltyDisclosed')::boolean,false) disclosed
                FROM reservations r JOIN booking_policies v ON r.policy_id=v.id
                LEFT JOIN table_bookings b ON b.reservation_id=r.id
                LEFT JOIN payments p ON p.reservation_id=r.id
                WHERE r.public_id=? AND (?::bigint IS NULL OR r.member_id=?) FOR UPDATE OF r
                """,uuid,owner,owner);
    }

    void release(long id) {
        db.update("UPDATE table_allocations SET released_at=clock_timestamp() WHERE reservation_id=? AND released_at IS NULL",id);
    }

    @Scheduled(fixedDelay=15000)
    @Transactional
    public void expire() {
        var expired=db.rows("""
                SELECT id FROM reservations WHERE state='PENDING_PAYMENT' AND hold_until<=now()
                ORDER BY id LIMIT 100 FOR UPDATE SKIP LOCKED
                """);
        for (var row:expired) {
            long id=(long)row.get("id");
            db.update("UPDATE reservations SET state='EXPIRED' WHERE id=?",id);
            release(id);
            event(id,"EXPIRED",null,null);
        }
    }

    void refund(long payment,long amount,String reason,Long member) {
        if (amount==0) return;
        check(db.update("""
                INSERT INTO refunds(payment_id,request_key,amount_krw,reason,requested_by,state,attempts)
                SELECT id,?,?,?,?, 'PENDING',0 FROM payments WHERE id=? AND state='APPROVED' AND amount_krw>=?
                """,UUID.randomUUID().toString(),amount,reason,member,payment,amount)==1,"승인액을 확인해 주세요.");
    }

    private long amount(Map<String,Object> r,boolean store,boolean noShow) {
        if (!"APPROVED".equals(r.get("paymentState"))) return 0;
        long paid=(long)r.get("amountKrw");
        if (store) return paid;
        return BookingPolicy.refund(paid,"SPECIAL".equals(r.get("termsCode")),(boolean)r.get("disclosed"),
                Duration.between(OffsetDateTime.now(),(OffsetDateTime)r.get("expectedAt")),noShow);
    }

    private String previewToken(UUID uuid, Map<String,Object> row,long amount) {
        return db.fingerprint(List.of(uuid,row.get("state"),amount,row.getOrDefault("paymentState","")));
    }

    @Transactional
    public Object preview(UUID uuid) {
        var r=lock(uuid,actor());
        check(Set.of("CONFIRMED","PENDING_PAYMENT").contains(r.get("state")),"취소할 수 없는 상태입니다.");
        long refund=amount(r,false,false);
        long paid="APPROVED".equals(r.get("paymentState")) ? (long)r.get("amountKrw") : 0;
        return fields("refundKrw",refund,"feeKrw",paid-refund,"previewToken",previewToken(uuid,r,refund));
    }

    public Object cancel(UUID uuid,String key,String token,String reason,boolean noShow) {
        boolean admin=token==null;
        return db.once("cancel:"+uuid,key,fields("token",token,"reason",reason,"noShow",noShow),()->{
            var r=lock(uuid,admin?null:actor());
            long id=(long)r.get("id");
            check("CONFIRMED".equals(r.get("state")) || (!noShow && "PENDING_PAYMENT".equals(r.get("state"))),
                    "처리할 수 없는 예약 상태입니다.");
            if (noShow) check(!OffsetDateTime.now().isBefore((OffsetDateTime)r.get("expectedAt")),
                    "방문 예정 시각 전입니다.");
            long refund=amount(r,admin && !noShow,noShow);
            if (!admin) check(previewToken(uuid,r,refund).equals(token),"환불 조건을 다시 확인해 주세요.");
            String state=noShow?"NO_SHOW":"CANCELLED";
            db.update("UPDATE reservations SET state=? WHERE id=?",state,id);
            release(id);
            if (refund>0) refund((long)r.get("paymentId"),refund,reason,actor());
            event(id,state,actor(),reason);
            return fields("state",state,"refundKrw",refund,"refundState",refund>0 && !noShow?"PENDING":null);
        });
    }
}
