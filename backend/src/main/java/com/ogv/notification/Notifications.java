package com.ogv.notification;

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

import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.transaction.support.TransactionTemplate;

@RestController
@RequiredArgsConstructor
public class Notifications {
    private final Store db;
    private final ProviderClient provider;
    private final TransactionTemplate tx;

    @GetMapping("/api/v1/admin/notifications")
    public Object list(@RequestParam(required=false) String cursor,@RequestParam(defaultValue="20") int limit) {
        return db.page("""
                SELECT n.id cursor_id,n.id notification_id,n.state,template_code,scheduled_at,
                       (SELECT channel FROM delivery_attempts WHERE notification_id=n.id ORDER BY attempt_no DESC LIMIT 1) channel
                FROM notifications n
                """,cursor,limit);
    }

    public record Delivery(String channel,String externalId,boolean sent) {}

    @Scheduled(fixedDelay=15000)
    public void dispatch() {
        if (!provider.configured()) return;
        for (var row:db.rows("""
                SELECT id FROM notifications WHERE scheduled_at<=now() AND
                 (state='WAITING' OR (state='SENDING' AND attempted_at<now()-interval '3 minutes'))
                ORDER BY scheduled_at LIMIT 20
                """)) send((long)row.get("id"));
    }

    private void send(long id) {
        var messages=db.rows("""
                WITH job AS (
                    UPDATE notifications SET state='SENDING',attempted_at=now() WHERE id=?
                      AND (state='WAITING' OR (state='SENDING' AND attempted_at<now()-interval '3 minutes'))
                    RETURNING *
                )
                SELECT n.dedup_key request_key,n.template_code,n.locale,r.public_id reservation_id,
                       r.expected_at,b.expires_on,b.keep_code,t.deposit_krw,t.basis_krw,t.table_code,
                       r.party_size,d.business_date,policy.notice,
                       CASE WHEN t.terms_code='SPECIAL' THEN r.expected_at-interval '24 hours' END full_refund_deadline,
                       CASE WHEN (policy.rules->>'penaltyDisclosed')::boolean THEN r.expected_at-interval '1 hour' END late_deadline,
                       f.amount_krw refund_krw,
                       CASE WHEN n.template_code LIKE 'ADMIN_%' THEN m.phone
                            ELSE coalesce(b.contact_phone,r.contact_phone,m.phone) END phone,
                       CASE WHEN n.template_code LIKE 'ADMIN_%' THEN m.email ELSE coalesce(r.contact_email,m.email) END email,
                       (n.template_code LIKE 'ADMIN_%' AND NOT EXISTS
                            (SELECT FROM role_grants WHERE member_id=n.recipient_id AND revoked_at IS NULL))
                       OR (b.id IS NOT NULL AND (b.state<>'STORED' OR b.expires_on<(now() AT TIME ZONE 'Asia/Seoul')::date))
                       OR (n.template_code='CONFIRMED' AND r.state<>'CONFIRMED') AS obsolete,
                       (SELECT count(*)+1 FROM delivery_attempts WHERE notification_id=n.id) attempt
                FROM job n LEFT JOIN kept_bottles b ON n.bottle_id=b.id
                LEFT JOIN reservations r ON n.reservation_id=r.id LEFT JOIN members m ON n.recipient_id=m.id
                LEFT JOIN business_days d ON d.id=r.day_id LEFT JOIN table_bookings t ON t.reservation_id=r.id
                LEFT JOIN booking_policies policy ON policy.id=r.policy_id LEFT JOIN payments p ON p.reservation_id=r.id
                LEFT JOIN refunds f ON f.payment_id=p.id
                """,id);
        if (messages.isEmpty()) return;
        var message=messages.getFirst();
        long attempt=(long)message.remove("attempt");
        if (Boolean.TRUE.equals(message.remove("obsolete"))) {
            db.update("UPDATE notifications SET state='CANCELLED' WHERE id=?",id);
            return;
        }
        if (!message.containsKey("phone") && !message.containsKey("email")) {
            db.update("UPDATE notifications SET state='FAILED' WHERE id=?",id);
            return;
        }
        String channel=message.containsKey("phone")?"ALIMTALK":"EMAIL";
        message.put("channel",channel);
        try {
            var delivery=provider.post("/notifications",message,Delivery.class);
            finish(id,attempt,channel,delivery.externalId,delivery.sent && channel.equals(delivery.channel)?"SENT":"FAILED");
        } catch (ApiException ignored) {
            finish(id,attempt,channel,null,"UNKNOWN");
        }
    }

    private void finish(long id,long attempt,String channel,String externalId,String result) {
        tx.executeWithoutResult(status->{
            db.update("""
                    INSERT INTO delivery_attempts(notification_id,attempt_no,channel,external_id,result) VALUES(?,?,?,?,?)
                    """,id,attempt,channel,externalId,result);
            String state=result.equals("SENT")?"SENT":attempt<3?"WAITING":"FAILED";
            db.update("""
                    UPDATE notifications SET state=?,scheduled_at=CASE WHEN ?='WAITING' THEN now()+interval '3 minutes'
                    ELSE scheduled_at END WHERE id=?
                    """,state,state,id);
        });
    }
}
