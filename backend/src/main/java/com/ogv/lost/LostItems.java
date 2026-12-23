package com.ogv.lost;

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

@RestController
@RequestMapping("/api/v1")
@RequiredArgsConstructor
public class LostItems {
    private final Store db;
    private final Photos photos;

    public record Inquiry(@NotNull LocalDate businessDate,@NotBlank String category,
                          @NotBlank String description,@NotBlank @Email String replyTo) {}

    @PostMapping("/lost-inquiries")
    @ResponseStatus(HttpStatus.CREATED)
    @Transactional
    public Object ask(@RequestBody @Valid Inquiry input) {
        long day=db.number("SELECT id FROM business_days WHERE business_date=? AND opens_at<=now()",input.businessDate);
        long id=db.number("""
                INSERT INTO lost_inquiries(day_id,member_id,category,description,reply_to,state)
                VALUES(?,?,?,?,?,'OPEN') RETURNING id
                """,day,actor(),input.category,input.description,input.replyTo);
        db.update("""
                INSERT INTO notifications(dedup_key,recipient_id,inquiry_id,template_code,locale,state,scheduled_at)
                SELECT concat('lost:',?::bigint,':',member_id),member_id,?,'ADMIN_LOST','ko','WAITING',now()
                FROM role_grants WHERE revoked_at IS NULL
                """,id,id);
        return Map.of("accepted",true);
    }

    @GetMapping("/admin/lost-inquiries")
    public Object inquiries(@RequestParam(required=false) LocalDate businessDate,@RequestParam(required=false) String cursor,
                            @RequestParam(defaultValue="20") int limit) {
        return db.page("""
                SELECT i.id cursor_id,i.id inquiry_id,d.business_date,category,description,reply_to,state
                FROM lost_inquiries i JOIN business_days d ON i.day_id=d.id WHERE (?::date IS NULL OR d.business_date=?)
                """,cursor,limit,businessDate,businessDate);
    }

    @PostMapping(value="/admin/found-items",consumes="multipart/form-data")
    @ResponseStatus(HttpStatus.CREATED)
    @Transactional
    public Object found(@RequestPart MultipartFile photo) {
        long day=db.currentDay();
        var date=(LocalDate)db.one("SELECT business_date FROM business_days WHERE id=?",day).get("businessDate");
        long id=db.number("""
                INSERT INTO found_items(day_id,photo_key,uploaded_by,state,review_on)
                VALUES(?,?,?,'STORED',?) RETURNING id
                """,day,photos.save(photos.normalized(photo)),actor(),date.plusMonths(1));
        return Map.of("itemId",id,"businessDate",date);
    }

    @GetMapping("/admin/found-items")
    public Object foundItems(@RequestParam LocalDate businessDate,@RequestParam(required=false) String cursor,
                             @RequestParam(defaultValue="20") int limit) {
        return db.page("""
                SELECT f.id cursor_id,f.id item_id,d.business_date,'/api/v1/admin/found-items/'||f.id||'/photo' photo_path
                FROM found_items f JOIN business_days d ON d.id=f.day_id WHERE d.business_date=?
                """,cursor,limit,businessDate);
    }

    @GetMapping("/admin/found-items/{id}/photo")
    public ResponseEntity<byte[]> photo(@PathVariable long id) {
        return photos.image(db.one("SELECT photo_key FROM found_items WHERE id=?",id).get("photoKey"));
    }
}
