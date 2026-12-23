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

import com.ogv.member.MemberController.Verified;
import org.springframework.stereotype.Service;

@Service
@RequiredArgsConstructor
public class BottleLinker {
    private final Store db;

    @Transactional
    public void verify(long member,Verified result) {
        String number = result.phone()==null ? null : phone(result.phone());
        db.number("SELECT id FROM members WHERE id=? FOR UPDATE",member);
        check(db.update("""
                UPDATE verification_attempts SET completed_at=now() WHERE id=? AND member_id=?
                AND completed_at IS NULL AND expires_at>now()
                """,result.attemptId(),member)==1,"인증 요청이 만료되었습니다.");
        db.update("UPDATE identity_checks SET revoked_at=now() WHERE member_id=? AND revoked_at IS NULL",member);
        db.update("""
                INSERT INTO identity_checks(member_id,provider,reference,birth_date,verified_at,valid_until)
                VALUES(?,?,?,?,now(),?)
                """,member,result.provider(),result.reference(),result.birthDate(),result.validUntil());
        db.update("""
                UPDATE members SET legal_name=?,phone=?,phone_checked_at=CASE WHEN ?::text IS NULL THEN NULL ELSE now() END
                WHERE id=?
                """,result.legalName().strip(),number,number,member);
        link(member);
    }

    @Transactional
    public void link(long member) {
        db.update("""
                WITH candidate AS (
                    SELECT legal_name,phone FROM members m WHERE m.id=? AND status='ACTIVE' AND phone_checked_at IS NOT NULL
                      AND NOT EXISTS(SELECT FROM members n WHERE n.id<>m.id AND n.status='ACTIVE'
                          AND n.legal_name=m.legal_name AND n.phone=m.phone AND n.phone_checked_at IS NOT NULL)
                ), linked AS (
                    UPDATE kept_bottles b SET member_id=? FROM candidate c
                    WHERE b.member_id IS NULL AND b.state='STORED' AND b.contact_name=c.legal_name
                      AND b.contact_phone=c.phone AND b.expires_on>=(now() AT TIME ZONE 'Asia/Seoul')::date
                    RETURNING b.id,b.member_id
                )
                INSERT INTO bottle_events(bottle_id,kind,member_id) SELECT id,'LINK',member_id FROM linked
                """,member,member);
    }
}
