package com.ogv.common;

import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.support.JdbcUtils;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.ObjectMapper;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.sql.Timestamp;
import java.util.*;
import java.util.function.Supplier;

import static com.ogv.common.Checks.*;

@Component
@RequiredArgsConstructor
public class Store {
    private final JdbcTemplate jdbc;
    private final ObjectMapper mapper;

    public String json(Object value) {
        return mapper.writeValueAsString(value);
    }

    public <T> T read(String json, Class<T> type) {
        return mapper.readValue(json, type);
    }

    public String fingerprint(Object input) {
        try {
            byte[] data = json(input).getBytes(StandardCharsets.UTF_8);
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(data));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    public int update(String sql, Object... args) {
        return jdbc.update(sql, args);
    }

    public long number(String sql, Object... args) {
        return jdbc.query(sql, (rs, n) -> rs.getLong(1), args).stream().findFirst()
                .orElseThrow(ApiException::notFound);
    }

    public List<Map<String,Object>> rows(String sql, Object... args) {
        return jdbc.query(sql, (rs,n) -> {
            Map<String,Object> record = new LinkedHashMap<>();
            var meta = rs.getMetaData();
            for (int i = 1; i <= meta.getColumnCount(); i++) {
                Object v = rs.getObject(i);
                if (v == null) continue;
                if (v instanceof Timestamp time) v = time.toInstant().atZone(SEOUL).toOffsetDateTime();
                if (v instanceof java.sql.Date date) v = date.toLocalDate();
                if ("jsonb".equals(meta.getColumnTypeName(i))) v = mapper.readTree(v.toString());
                record.put(JdbcUtils.convertUnderscoreNameToPropertyName(meta.getColumnLabel(i)), v);
            }
            return record;
        }, args);
    }

    public Map<String,Object> one(String sql, Object... args) {
        return rows(sql,args).stream().findFirst().orElseThrow(ApiException::notFound);
    }

    public Map<String,Object> page(String query, String cursor, int limit, Object... args) {
        require(limit > 0 && limit <= 100, "조회 개수는 1~100개입니다.");
        long before = Long.MAX_VALUE;
        if (cursor != null) {
            try { before = Long.parseLong(cursor); }
            catch (NumberFormatException e) { require(false, "잘못된 페이지입니다."); }
            require(before > 0, "잘못된 페이지입니다.");
        }
        Object[] params = Arrays.copyOf(args,args.length+2);
        params[args.length] = before;
        params[args.length+1] = limit + 1;
        var items = rows("SELECT * FROM ("+query+") page WHERE cursor_id < ? ORDER BY cursor_id DESC LIMIT ?", params);
        String next = items.size() > limit ? items.get(limit-1).get("cursorId").toString() : null;
        if (next != null) items.remove(limit);
        items.forEach(item -> item.remove("cursorId"));
        return fields("items",items,"nextCursor",next);
    }

    // The member lock serializes retries even on the very first request.
    @Transactional
    public Object once(String operation, String key, Object input, Supplier<?> action) {
        require(key != null && key.matches("[!-~]{1,128}"), "중복 방지 키를 확인해 주세요.");
        long member = actor();
        number("SELECT id FROM members WHERE id=? AND status='ACTIVE' FOR UPDATE",member);
        String hash = fingerprint(input);
        var prior = rows("""
                SELECT fingerprint,result FROM request_results
                WHERE member_id=? AND operation=? AND request_key=?
                """,member,operation,key);
        if (!prior.isEmpty()) {
            check(hash.equals(prior.getFirst().get("fingerprint")), "다른 요청에 사용한 키입니다.");
            return prior.getFirst().get("result");
        }
        Object result = action.get();
        update("INSERT INTO request_results VALUES (?,?,?,?,?::jsonb,now())", member,operation,key,hash,json(result));
        return result;
    }

    public void audit(String action, String target, Object key) {
        update("""
                INSERT INTO audit_events(actor_id,action,target_type,target_key,changes)
                VALUES(?,?,?,?,'{}')
                """,actor(),action,target,key.toString());
    }

    public long currentDay() {
        return number("""
                SELECT id FROM business_days WHERE NOT closed AND opens_at<=now() AND closes_at>now()
                ORDER BY opens_at DESC LIMIT 1
                """);
    }
}
