package com.ogv.content;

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

import org.springframework.http.ResponseEntity;
import org.springframework.web.multipart.MultipartFile;

@RestController
@RequestMapping("/api/v1")
@RequiredArgsConstructor
public class Posts {
    private final Store db;
    private final Photos photos;

    public enum Kind { EVENT, DJ, NOTICE }
    public record Text(@NotNull @Pattern(regexp="ko|en") String locale,@NotBlank String title,@NotBlank String body) {}
    public record Input(@NotNull Kind kind,LocalDate businessDate,OffsetDateTime startsAt,OffsetDateTime publishedAt,
                        @NotEmpty @Size(max=2) List<@NotNull @Valid Text> texts) {}

    @GetMapping("/posts")
    public Object list(@RequestParam(required=false) LocalDate businessDate,@RequestParam(required=false) Kind kind,
                       @RequestParam(defaultValue="ko") @Pattern(regexp="ko|en") String locale,
                       @RequestParam(required=false) String cursor,@RequestParam(defaultValue="20") int limit) {
        return db.page("""
                SELECT p.id cursor_id,p.id post_id,p.kind,s.locale,s.title,s.body,d.business_date,p.starts_at,
                       CASE WHEN p.poster_key IS NOT NULL THEN '/api/v1/posts/'||p.id||'/poster' END poster_url
                FROM posts p LEFT JOIN business_days d ON d.id=p.day_id
                JOIN LATERAL (SELECT locale,title,body FROM post_texts WHERE post_id=p.id
                              ORDER BY (locale=?) DESC,locale LIMIT 1) s ON true
                WHERE p.published_at<=now() AND (?::date IS NULL OR d.business_date=?) AND p.kind=coalesce(?,p.kind)
                """,cursor,limit,locale,businessDate,businessDate,kind==null?null:kind.name());
    }

    @GetMapping("/admin/posts")
    public Object admin(@RequestParam(required=false) String cursor,@RequestParam(defaultValue="20") int limit) {
        return db.page("""
                SELECT p.id cursor_id,p.id post_id,jsonb_strip_nulls(jsonb_build_object('kind',p.kind,
                      'businessDate',d.business_date,'startsAt',p.starts_at,'publishedAt',p.published_at,
                      'texts',(SELECT jsonb_agg(jsonb_build_object('locale',locale,'title',title,'body',body) ORDER BY locale)
                               FROM post_texts WHERE post_id=p.id))) content
                FROM posts p LEFT JOIN business_days d ON p.day_id=d.id
                """,cursor,limit);
    }

    private Long day(Input input) {
        require(input.kind==Kind.NOTICE || input.businessDate!=null,"행사 영업일을 선택해 주세요.");
        require(input.texts.stream().map(Text::locale).distinct().count()==input.texts.size(),"같은 언어가 중복되었습니다.");
        return input.businessDate==null?null:db.number("SELECT id FROM business_days WHERE business_date=?",input.businessDate);
    }

    private void translations(long id,Input input) {
        for (Text t:input.texts) db.update("INSERT INTO post_texts(post_id,locale,title,body) VALUES(?,?,?,?)",
                id,t.locale,t.title,t.body);
    }

    @PostMapping("/admin/posts")
    @ResponseStatus(HttpStatus.CREATED)
    @Transactional
    public Object add(@RequestBody @Valid Input input) {
        long id=db.number("""
                INSERT INTO posts(day_id,kind,starts_at,published_at,author_id) VALUES(?,?,?,?,?) RETURNING id
                """,day(input),input.kind.name(),input.startsAt,input.publishedAt,actor());
        translations(id,input);
        return Map.of("postId",id);
    }

    @PutMapping("/admin/posts/{id}")
    @Transactional
    public Input update(@PathVariable long id,@RequestBody @Valid Input input) {
        if (db.update("UPDATE posts SET day_id=?,kind=?,starts_at=?,published_at=? WHERE id=?",
                day(input),input.kind.name(),input.startsAt,input.publishedAt,id)==0) throw ApiException.notFound();
        db.update("DELETE FROM post_texts WHERE post_id=?",id);
        translations(id,input);
        return input;
    }

    @PutMapping(value="/admin/posts/{id}/poster",consumes="multipart/form-data")
    @Transactional
    public Object upload(@PathVariable long id,@RequestPart MultipartFile photo) {
        String key=photos.save(photos.normalized(photo));
        if (db.update("UPDATE posts SET poster_key=? WHERE id=?",key,id)==0) throw ApiException.notFound();
        return Map.of("posterUrl","/api/v1/posts/"+id+"/poster");
    }

    @GetMapping("/posts/{id}/poster")
    public ResponseEntity<byte[]> poster(@PathVariable long id) {
        return photos.image(db.one("SELECT poster_key FROM posts WHERE id=? AND published_at<=now()",id).get("posterKey"));
    }
}
