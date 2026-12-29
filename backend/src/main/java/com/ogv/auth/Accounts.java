package com.ogv.auth;

import com.ogv.bottle.BottleLinker;
import com.ogv.common.Store;
import lombok.RequiredArgsConstructor;
import org.springframework.security.authentication.DisabledException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Locale;

@Service
@RequiredArgsConstructor
public class Accounts {
    private final Store db;
    private final BottleLinker bottles;

    @org.springframework.beans.factory.annotation.Value("${ogv.bootstrap.provider:}")
    private String bootstrapProvider;
    @org.springframework.beans.factory.annotation.Value("${ogv.bootstrap.subject:}")
    private String bootstrapSubject;

    @Transactional
    public long login(String registration,String subject,String displayName,String verifiedEmail,Locale locale) {
        String provider=registration.toUpperCase(Locale.ROOT);
        // A provider subject is the only login key. Equal email addresses never merge two accounts.
        db.rows("SELECT pg_advisory_xact_lock(hashtextextended(?,0))",provider+":"+subject);
        var existing=db.rows("""
                SELECT m.id,m.status FROM members m JOIN social_accounts s ON m.id=s.member_id
                WHERE s.provider=? AND s.subject=? FOR UPDATE OF m
                """,provider,subject);
        long member;
        if (existing.isEmpty()) {
            member=db.number("""
                    INSERT INTO members(status,display_name,email,locale) VALUES('ACTIVE',?,?,?) RETURNING id
                    """,displayName,verifiedEmail,locale.getLanguage().equals("ko")?"ko":"en");
            db.update("INSERT INTO social_accounts(member_id,provider,subject) VALUES(?,?,?)",member,provider,subject);
        } else {
            var account=existing.getFirst();
            if (!"ACTIVE".equals(account.get("status"))) throw new DisabledException("Inactive member");
            member=(long)account.get("id");
            db.update("UPDATE members SET display_name=coalesce(?,display_name),email=coalesce(?,email) WHERE id=?",
                    displayName,verifiedEmail,member);
        }
        if (!bootstrapSubject.isBlank() && provider.equalsIgnoreCase(bootstrapProvider)
                && subject.equals(bootstrapSubject)) {
            db.update("""
                    INSERT INTO role_grants(member_id,role_code)
                    SELECT ?,'OPERATOR' WHERE NOT EXISTS
                      (SELECT FROM role_grants WHERE role_code='OPERATOR' AND revoked_at IS NULL)
                    ON CONFLICT DO NOTHING
                    """,member);
        }
        bottles.link(member);
        return member;
    }
}
