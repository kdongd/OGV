package com.ogv.bottle;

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

import org.springframework.web.multipart.MultipartFile;
import org.springframework.http.ResponseEntity;
import org.springframework.scheduling.annotation.Scheduled;

@RestController
@RequestMapping("/api/v1")
@RequiredArgsConstructor
public class Bottles {
    private final Store db;
    private final Photos photos;
    private final BottleLinker linker;

    @org.springframework.beans.factory.annotation.Value("${ogv.bottle.reminder-days:3}")
    private int reminderDays;
    private static final String BASE="""
            SELECT id cursor_id,id bottle_id,keep_code code,bottle_name,stored_at,expires_on,state
            """;

    @GetMapping("/bottles/me")
    public Object mine(@RequestParam(required=false) String cursor,@RequestParam(defaultValue="20") int limit) {
        linker.link(actor());
        return db.page(BASE+" FROM kept_bottles WHERE member_id=?",cursor,limit,actor());
    }

    @GetMapping("/admin/bottles")
    public Object list(@RequestParam(required=false) String code,@RequestParam(required=false) Long memberId,
                       @RequestParam(required=false) LocalDate expiresOn,@RequestParam(required=false) String state,
                       @RequestParam(required=false) String cursor,@RequestParam(defaultValue="20") int limit) {
        return db.page(BASE+"""
                ,member_id,contact_name,'***-'||right(contact_phone,4) masked_phone FROM kept_bottles
                WHERE keep_code=coalesce(?,keep_code) AND (?::bigint IS NULL OR member_id=?)
                  AND expires_on=coalesce(?,expires_on) AND state=coalesce(?,state)
                """,cursor,limit,code,memberId,memberId,expiresOn,state);
    }

    @PostMapping(value="/admin/bottles",consumes="multipart/form-data")
    @ResponseStatus(HttpStatus.CREATED)
    public Object store(@RequestHeader("Idempotency-Key") String key,@RequestParam(required=false) Long memberId,
                        @RequestParam(required=false) String contactName,@RequestParam(required=false) String contactPhone,
                        @RequestParam @NotBlank String bottleName,@RequestPart MultipartFile photo) {
        byte[] data=photos.normalized(photo);
        var input=fields("member",memberId,"name",contactName,"phone",contactPhone,"bottle",bottleName,"image",db.fingerprint(data));
        return db.once("store",key,input,()->{
            String name=contactName,number=contactPhone;
            if (memberId!=null) {
                var member=db.one("""
                        SELECT coalesce(legal_name,display_name) name,phone FROM members WHERE id=? AND status='ACTIVE'
                        """,memberId);
                name=(String)member.getOrDefault("name",name);
                number=(String)member.getOrDefault("phone",number);
            }
            require(name!=null && !name.isBlank(),"보관자 이름을 입력해 주세요.");
            String code=UUID.randomUUID().toString().substring(0,8).toUpperCase(Locale.ROOT);
            LocalDate expires=LocalDate.now(SEOUL).plusMonths(1);
            long id=db.number("""
                    INSERT INTO kept_bottles(keep_code,member_id,contact_name,contact_phone,bottle_name,
                        stored_at,expires_on,state,registered_by) VALUES(?,?,?,?,?,now(),?,'STORED',?) RETURNING id
                    """,code,memberId,name.strip(),phone(number),bottleName,expires,actor());
            record(id,"STORE",data,expires);
            var result=db.one(BASE+" FROM kept_bottles WHERE id=?",id);
            result.remove("cursorId");
            return result;
        });
    }

    private void record(long id,String kind,byte[] data,LocalDate expires) {
        db.update("""
                INSERT INTO bottle_events(bottle_id,kind,photo_key,expires_on,actor_id) VALUES(?,?,?,?,?)
                """,id,kind,photos.save(data),expires,actor());
        db.update("""
                INSERT INTO notifications(dedup_key,bottle_id,recipient_id,template_code,locale,state,scheduled_at)
                SELECT ?,b.id,b.member_id,'BOTTLE_EXPIRY',coalesce(m.locale,'ko'),'WAITING',?
                FROM kept_bottles b LEFT JOIN members m ON b.member_id=m.id WHERE b.id=?
                ""","bottle:"+id+":"+UUID.randomUUID(),expires.minusDays(reminderDays).atTime(15,0).atZone(SEOUL).toOffsetDateTime(),id);
    }

    @GetMapping("/admin/bottles/{id}/photo")
    public ResponseEntity<byte[]> photo(@PathVariable long id) {
        return photos.image(db.one("""
                SELECT photo_key FROM bottle_events WHERE bottle_id=? AND photo_key IS NOT NULL ORDER BY id DESC LIMIT 1
                """,id).get("photoKey"));
    }

    @PostMapping("/admin/bottles/{id}/return")
    @Transactional
    public Object giveBack(@PathVariable long id) {
        check(db.update("UPDATE kept_bottles SET state='RETURNED' WHERE id=? AND state IN ('STORED','EXPIRED')",id)==1,
                "반환 가능한 병이 아닙니다.");
        db.update("INSERT INTO bottle_events(bottle_id,kind,actor_id) VALUES(?,'RETURN',?)",id,actor());
        cancelNotice(id);
        return Map.of("state","RETURNED");
    }

    private void cancelNotice(long id) {
        db.update("UPDATE notifications SET state='CANCELLED' WHERE bottle_id=? AND state='WAITING'",id);
    }

    @PostMapping(value="/admin/bottles/{id}/restore",consumes="multipart/form-data")
    @Transactional
    public Object restore(@PathVariable long id,@RequestPart MultipartFile photo) {
        var expires=LocalDate.now(SEOUL).plusMonths(1);
        check(db.update("""
                UPDATE kept_bottles SET state='STORED',stored_at=now(),expires_on=? WHERE id=? AND state IN ('RETURNED','STORED')
                """,expires,id)==1,"재보관할 수 없는 상태입니다.");
        cancelNotice(id);
        record(id,"RESTORE",photos.normalized(photo),expires);
        return Map.of("expiresOn",expires);
    }

    @Scheduled(fixedDelay=60000)
    @Transactional
    public void expire() {
        db.update("""
                WITH expired AS (UPDATE kept_bottles SET state='EXPIRED' WHERE state='STORED'
                    AND expires_on<(now() AT TIME ZONE 'Asia/Seoul')::date RETURNING id)
                INSERT INTO bottle_events(bottle_id,kind) SELECT id,'EXPIRE' FROM expired
                """);
    }
}
