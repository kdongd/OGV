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

import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.transaction.support.TransactionTemplate;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;

@RestController
@RequestMapping("/api/v1")
@RequiredArgsConstructor
public class Payments {
    private final Store db;
    private final ReservationFlow flow;
    private final ProviderClient provider;
    private final TransactionTemplate tx;

    @Value("${ogv.provider.webhook-token:}")
    private String token;

    public record Checkout(String checkoutUrl) {}
    public record Event(@NotBlank String eventKey,@NotBlank String transactionRef,@NotBlank String eventType) {}
    public record Decision(UUID orderId,String transactionRef,String currency,long amountKrw,String state) {}
    public record RefundResult(String requestKey,String reference,long amountKrw,String state) {}

    @PostMapping("/reservations/{uuid}/payments")
    @ResponseStatus(HttpStatus.CREATED)
    public Object checkout(@PathVariable UUID uuid,@RequestHeader("Idempotency-Key") String key) {
        if (!provider.configured()) throw ProviderClient.unavailable();
        require(key.matches("[!-~]{1,128}"),"중복 방지 키를 확인해 주세요.");
        var payment=tx.execute(status->{
            var r=flow.lock(uuid,actor());
            check("PENDING_PAYMENT".equals(r.get("state")) && OffsetDateTime.now().isBefore((OffsetDateTime)r.get("holdUntil")),
                    "결제 가능한 예약이 아닙니다.");
            db.update("""
                    INSERT INTO payments(reservation_id,request_key,provider,provider_ref,amount_krw,state)
                    VALUES(?,?,'PG',?,?,'PENDING') ON CONFLICT (reservation_id) DO NOTHING
                    """,r.get("id"),db.fingerprint(List.of(actor(),uuid,key)),uuid.toString(),r.get("depositKrw"));
            return db.one("SELECT id,checkout_url,amount_krw,request_key,state FROM payments WHERE reservation_id=?",r.get("id"));
        });
        check(Set.of("PENDING","UNKNOWN").contains(payment.get("state")),"결제 상태를 확인해 주세요.");
        String url=(String)payment.get("checkoutUrl");
        if (url==null) {
            var result=provider.post("/payments/checkout",fields("orderId",uuid,"requestKey",payment.get("requestKey"),
                    "amountKrw",payment.get("amountKrw"),"currency","KRW"),Checkout.class);
            url=ProviderClient.redirect(result.checkoutUrl);
            db.update("UPDATE payments SET checkout_url=? WHERE id=? AND state IN ('PENDING','UNKNOWN')",url,payment.get("id"));
        }
        return fields("checkoutUrl",url,"amountKrw",payment.get("amountKrw"),"state","PENDING");
    }

    @PostMapping("/payments/webhook")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void webhook(@RequestHeader(value="Authorization",defaultValue="") String header,
                        @RequestBody @Valid Event event) {
        allowed(!token.isBlank() && MessageDigest.isEqual(("Bearer "+token).getBytes(StandardCharsets.UTF_8),
                header.getBytes(StandardCharsets.UTF_8)),"결제 알림 인증에 실패했습니다.");
        var decision=provider.post("/payments/status",Map.of("transactionRef",event.transactionRef),Decision.class);
        check(event.transactionRef.equals(decision.transactionRef),"결제 번호가 일치하지 않습니다.");
        apply(decision,event.eventKey);
    }

    void apply(Decision d,String eventKey) {
        check(d.orderId!=null && d.transactionRef!=null && "KRW".equals(d.currency),"결제 정보를 확인해 주세요.");
        tx.executeWithoutResult(status->{
            var r=flow.lock(d.orderId,null);
            long id=(long)r.get("id");
            var p=db.one("SELECT id,amount_krw,state FROM payments WHERE reservation_id=? FOR UPDATE",id);
            check(d.amountKrw==(long)p.get("amountKrw"),"결제 금액이 일치하지 않습니다.");
            long payment=(long)p.get("id");
            if ("APPROVED".equals(p.get("state"))) return;
            if (!"APPROVED".equals(d.state) && !"FAILED".equals(d.state)) return;
            if (db.update("""
                    INSERT INTO payment_events(payment_id,provider,event_key,event_type,processed_at)
                    VALUES(?,'PG',?,?,now()) ON CONFLICT DO NOTHING
                    """,payment,eventKey,d.state)==0) return;
            if ("FAILED".equals(d.state)) {
                db.update("UPDATE payments SET state='FAILED' WHERE id=?",payment);
                if ("PENDING_PAYMENT".equals(r.get("state"))) {
                    db.update("UPDATE reservations SET state='EXPIRED' WHERE id=?",id);
                    flow.release(id);
                    flow.event(id,"EXPIRED",null,null);
                }
                return;
            }
            boolean valid="PENDING_PAYMENT".equals(r.get("state")) && db.update("""
                    UPDATE table_allocations SET state='ASSIGNED',expires_at=NULL
                    WHERE reservation_id=? AND state='HELD' AND released_at IS NULL AND expires_at>clock_timestamp()
                    """,id)==1;
            db.update("""
                    UPDATE payments SET state='APPROVED',provider_ref=?,approved_at=now(),
                    applied_at=CASE WHEN ? THEN now() END WHERE id=?
                    """,d.transactionRef,valid,payment);
            if (valid) {
                db.update("UPDATE reservations SET state='CONFIRMED' WHERE id=?",id);
                flow.event(id,"CONFIRMED",null,null);
            } else {
                flow.refund(payment,d.amountKrw,"LATE_APPROVAL",null);
            }
        });
    }

    @Scheduled(fixedDelay=30000)
    public void reconcile() {
        if (!provider.configured()) return;
        var pending=db.rows("""
                SELECT p.id,r.public_id FROM payments p JOIN reservations r ON r.id=p.reservation_id
                WHERE p.state IN ('PENDING','UNKNOWN') AND p.created_at>now()-interval '1 day'
                AND (checked_at IS NULL OR checked_at<now()-interval '2 minutes') ORDER BY checked_at NULLS FIRST LIMIT 20
                """);
        for (var item:pending) {
            if (db.update("""
                    UPDATE payments SET checked_at=now() WHERE id=? AND
                    (checked_at IS NULL OR checked_at<now()-interval '2 minutes')
                    """,item.get("id"))==0) continue;
            try {
                var d=provider.post("/payments/status",Map.of("orderId",item.get("publicId")),Decision.class);
                if (item.get("publicId").equals(d.orderId))
                    apply(d,"poll:"+d.orderId+":"+d.state);
            } catch (ApiException ex) {
                db.update("UPDATE payments SET state='UNKNOWN' WHERE id=? AND state='PENDING'",item.get("id"));
            }
        }
    }

    @Scheduled(fixedDelay=10000)
    public void refundPending() {
        if (!provider.configured()) return;
        for (var item:db.rows("""
                SELECT f.id,f.amount_krw,f.request_key,p.provider_ref,f.attempts FROM refunds f
                JOIN payments p ON f.payment_id=p.id WHERE f.state IN ('PENDING','UNKNOWN')
                AND (f.attempted_at IS NULL OR f.attempted_at<now()-interval '2 minutes')
                ORDER BY f.attempted_at NULLS FIRST LIMIT 20
                """)) {
            if (db.update("""
                    UPDATE refunds SET attempts=attempts+1,attempted_at=now(),state='UNKNOWN'
                    WHERE id=? AND attempts=? AND state IN ('PENDING','UNKNOWN')
                    """,item.get("id"),item.get("attempts"))==0) continue;
            var request=fields("requestKey",item.get("requestKey"),"transactionRef",item.get("providerRef"),
                    "amountKrw",item.get("amountKrw"));
            try {
                RefundResult result=(int)item.get("attempts")==0?null:
                        provider.post("/refunds/status",request,RefundResult.class);
                if (result==null || "NOT_FOUND".equals(result.state))
                    result=provider.post("/refunds",request,RefundResult.class);
                if (!item.get("requestKey").equals(result.requestKey) || result.amountKrw!=(long)item.get("amountKrw")
                        || !Set.of("SUCCEEDED","FAILED","PENDING").contains(result.state)) continue;
                var reply=result;
                tx.executeWithoutResult(status->{
                    if (db.update("""
                            UPDATE refunds SET state=?,provider_ref=?,completed_at=CASE WHEN ?='SUCCEEDED' THEN now() END
                            WHERE id=? AND state='UNKNOWN' AND attempts=?
                            """,reply.state,reply.reference,reply.state,item.get("id"),(int)item.get("attempts")+1)==1
                            && "SUCCEEDED".equals(reply.state)) {
                        long id=db.number("SELECT p.reservation_id FROM payments p JOIN refunds f ON p.id=f.payment_id WHERE f.id=?",
                                item.get("id"));
                        flow.event(id,"REFUNDED",null,null);
                    }
                });
            } catch (ApiException ignored) {
                // UNKNOWN is reconciled by request key before any retry.
            }
        }
    }
}
