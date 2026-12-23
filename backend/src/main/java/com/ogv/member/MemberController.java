package com.ogv.member;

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
public class MemberController {
    private final Store db;
    private final ProviderClient provider;
    private final com.ogv.bottle.BottleLinker linker;

    @GetMapping("/members/me")
    public Object me() {
        return db.one("""
                SELECT m.id member_id, coalesce(legal_name,display_name) name,phone,email,locale,g.role_code AS role,
                   coalesce((SELECT jsonb_agg(provider ORDER BY provider) FROM social_accounts WHERE member_id=m.id),'[]') providers,
                   EXISTS(SELECT FROM identity_checks WHERE member_id=m.id AND revoked_at IS NULL
                          AND (valid_until IS NULL OR valid_until>now())) identity_verified
                FROM members m LEFT JOIN role_grants g ON g.member_id=m.id AND g.revoked_at IS NULL
                WHERE m.id=? AND status='ACTIVE'
                """,actor());
    }

    public record Consent(@NotBlank String purpose,@NotBlank String version,@NotNull Boolean accepted) {}
    public record Consents(@NotEmpty List<@NotNull @Valid Consent> items) {}

    @PostMapping("/members/me/consents")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @Transactional
    public void consent(@Valid @RequestBody Consents body) {
        for (var c : body.items()) {
            db.update("INSERT INTO consent_events(member_id,purpose,version_code,accepted) VALUES(?,?,?,?)",
                    actor(),c.purpose,c.version,c.accepted);
        }
    }

    public record Attempt(@NotNull UUID attemptId,@NotBlank String reference) {}
    public record Redirect(String redirectUrl) {}
    public record Verified(UUID attemptId,String reference,String provider,boolean verified,
                           String legalName,String phone,LocalDate birthDate,OffsetDateTime validUntil) {}

    @PostMapping("/identity-checks")
    @ResponseStatus(HttpStatus.CREATED)
    public Object start() {
        UUID id = UUID.randomUUID();
        long member = actor();
        var reply = provider.post("/identity/start",Map.of("attemptId",id),Redirect.class);
        String url = ProviderClient.redirect(reply.redirectUrl);
        db.update("INSERT INTO verification_attempts(id,member_id,expires_at) VALUES(?,?,now()+interval '15 minutes')",
                id,member);
        return Map.of("attemptId",id,"redirectUrl",url);
    }

    @PostMapping("/identity-checks/complete")
    public Object complete(@Valid @RequestBody Attempt attempt) {
        db.one("""
                SELECT id FROM verification_attempts WHERE id=? AND member_id=?
                  AND completed_at IS NULL AND expires_at>now()
                """,attempt.attemptId,actor());
        Verified result = provider.post("/identity/verify",attempt,Verified.class);
        allowed(result.verified && attempt.attemptId.equals(result.attemptId)
                && attempt.reference.equals(result.reference) && result.birthDate != null
                && result.legalName != null && !result.legalName.isBlank() && result.provider != null
                && (result.validUntil == null || result.validUntil.isAfter(OffsetDateTime.now())), "본인인증을 확인할 수 없습니다.");
        linker.verify(actor(),result);
        return fields("identityVerified",true,"validUntil",result.validUntil);
    }

    public record Search(@NotBlank String keyword) {}

    @PostMapping("/admin/members/search")
    public Object search(@Valid @RequestBody Search body) {
        String term = body.keyword.strip();
        return db.rows("""
                SELECT id member_id, coalesce(legal_name,display_name,'회원') name,
                       coalesce('***-'||right(phone,4),'') masked_phone
                FROM members WHERE status='ACTIVE' AND
                    (legal_name=? OR display_name=? OR phone=? OR right(phone,4)=?)
                ORDER BY id LIMIT 30
                """,term,term,term.replaceAll("[ ()-]",""),term);
    }

    @GetMapping("/admin/roles")
    public Object roles() {
        requireManager();
        return db.rows("""
                SELECT m.id member_id,coalesce(m.legal_name,m.display_name,'회원') name,g.role_code AS role
                FROM members m JOIN role_grants g ON g.member_id=m.id WHERE g.revoked_at IS NULL ORDER BY m.id
                """);
    }

    private String requireManager() {
        String role = (String)db.one("SELECT role_code FROM role_grants WHERE member_id=? AND revoked_at IS NULL",
                actor()).get("roleCode");
        allowed(!role.equals("LEAD"),"관리자 권한을 변경할 수 없습니다.");
        return role;
    }

    public record Role(@NotNull @Pattern(regexp="OWNER|LEAD") String role) {}

    @PutMapping("/admin/roles/{memberId}")
    @Transactional
    public Role grant(@PathVariable long memberId,@RequestBody @Valid Role request) {
        changeRole(memberId,request.role);
        return request;
    }

    @DeleteMapping("/admin/roles/{memberId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @Transactional
    public void revoke(@PathVariable long memberId) {
        changeRole(memberId,null);
    }

    private void changeRole(long member,String next) {
        allowed(actor()!=member,"본인의 권한은 변경할 수 없습니다.");
        db.rows("SELECT id FROM members WHERE id IN (?,?) ORDER BY id FOR UPDATE",actor(),member);
        String mine = requireManager();
        var target = db.one("""
                SELECT role_code FROM members m LEFT JOIN role_grants g ON m.id=g.member_id AND g.revoked_at IS NULL
                WHERE m.id=? AND m.status='ACTIVE'
                """,member);
        Object old = target.get("roleCode");
        allowed(!"OPERATOR".equals(old) && ("OPERATOR".equals(mine) ||
                (!"OWNER".equals(old) && !"OWNER".equals(next))), "권한을 변경할 수 없습니다.");
        if (Objects.equals(old,next)) return;
        db.update("UPDATE role_grants SET revoked_at=clock_timestamp(),revoked_by=? WHERE member_id=? AND revoked_at IS NULL",
                actor(),member);
        if (next!=null) db.update("INSERT INTO role_grants(member_id,role_code,granted_by) VALUES(?,?,?)",member,next,actor());
        db.audit(next==null ? "REVOKE" : "GRANT_"+next,"MEMBER",member);
    }
}
