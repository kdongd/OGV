package com.ogv.venue.persistence;

import com.ogv.venue.api.VenueDto.*;
import com.ogv.venue.domain.DayKind;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Types;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.util.List;
import java.util.Optional;

@Repository
@RequiredArgsConstructor
public class VenueRepository {
    private final JdbcClient jdbc;

    public List<BusinessDay> days(LocalDate from, LocalDate to) {
        return jdbc.sql("""
                SELECT business_date, day_kind, opens_at, closes_at, closed,
                       NOT closed AND closes_at > current_timestamp AND day_kind = 'WEEKDAY'
                           AND (visit_limit IS NULL OR visit_limit > (SELECT count(*) FROM reservations r
                                  WHERE r.day_id=business_days.id AND r.kind='VISIT'
                                    AND r.state IN ('CONFIRMED','ARRIVED','REQUESTED'))) AS visit_open
                FROM business_days WHERE business_date BETWEEN ? AND ? ORDER BY business_date
                """).params(from, to).query((rs, row) -> new BusinessDay(
                rs.getObject("business_date", LocalDate.class), DayKind.valueOf(rs.getString("day_kind")),
                seoulTime(rs, "opens_at"), seoulTime(rs, "closes_at"),
                rs.getBoolean("closed"), rs.getBoolean("visit_open"))).list();
    }

    public Optional<DaySettings> settings(LocalDate date) {
        return jdbc.sql("""
                SELECT opens_at, closes_at, closed, visit_limit FROM business_days WHERE business_date = ?
                """).param(date).query((rs, row) -> new DaySettings(
                seoulTime(rs, "opens_at"), seoulTime(rs, "closes_at"),
                rs.getBoolean("closed"), rs.getObject("visit_limit", Integer.class))).optional();
    }

    private static OffsetDateTime seoulTime(ResultSet rs, String column) throws SQLException {
        return rs.getObject(column, OffsetDateTime.class)
                .atZoneSameInstant(ZoneId.of("Asia/Seoul")).toOffsetDateTime();
    }

    public void saveDay(LocalDate date, DayKind kind, DaySettings day) {
        jdbc.sql("""
                INSERT INTO business_days (business_date, day_kind, opens_at, closes_at, closed, visit_limit)
                VALUES (:date, :kind, :opens, :closes, :closed, :visitLimit)
                ON CONFLICT (business_date) DO UPDATE
                SET opens_at = excluded.opens_at, closes_at = excluded.closes_at,
                    closed = excluded.closed, visit_limit = excluded.visit_limit
                """).param("date", date).param("kind", kind.name())
                .param("opens", day.opensAt()).param("closes", day.closesAt())
                .param("closed", day.closed()).param("visitLimit", day.visitLimit(), Types.INTEGER).update();
    }

    public List<DeskTable> tables(LocalDate date) {
        return jdbc.sql("""
                WITH rates AS (
                    SELECT DISTINCT ON (table_id, day_kind) table_id, day_kind, minimum_krw
                    FROM table_rates WHERE effective_from <= :date
                    ORDER BY table_id, day_kind, effective_from DESC
                )
                SELECT t.id, t.code, t.zone, t.capacity, t.active,
                       w.minimum_krw AS weekday, e.minimum_krw AS weekend,
                       t.active AND d.id IS NOT NULL AND NOT d.closed AND d.closes_at > current_timestamp
                           AND a.id IS NULL AND
                           CASE d.day_kind WHEN 'WEEKEND' THEN e.minimum_krw ELSE w.minimum_krw END
                               IS NOT NULL AS available
                FROM venue_tables t
                LEFT JOIN business_days d ON d.business_date = :date
                LEFT JOIN table_allocations a ON a.day_id = d.id AND a.table_id = t.id AND a.released_at IS NULL
                LEFT JOIN rates w ON w.table_id = t.id AND w.day_kind = 'WEEKDAY'
                LEFT JOIN rates e ON e.table_id = t.id AND e.day_kind = 'WEEKEND'
                ORDER BY t.id
                """).param("date", date).query((rs, row) -> new DeskTable(rs.getLong("id"),
                new TableSettings(rs.getString("code"), rs.getString("zone"),
                        rs.getInt("capacity"), rs.getBoolean("active")), rs.getBoolean("available"),
                rs.getObject("weekday", Long.class), rs.getObject("weekend", Long.class))).list();
    }

    public long insertTable(TableSettings settings) {
        return jdbc.sql("INSERT INTO venue_tables (code, zone, capacity, active) VALUES (?, ?, ?, ?) RETURNING id")
                .params(settings.code(), settings.zone(), settings.capacity(), settings.active())
                .query(Long.class).single();
    }

    public boolean updateTable(long id, TableSettings settings) {
        return jdbc.sql("UPDATE venue_tables SET code = ?, zone = ?, capacity = ?, active = ? WHERE id = ?")
                .params(settings.code(), settings.zone(), settings.capacity(), settings.active(), id).update() == 1;
    }

    public Optional<Long> insertRate(long tableId, RateInput rate) {
        return jdbc.sql("""
                INSERT INTO table_rates (table_id, day_kind, effective_from, minimum_krw)
                SELECT id, ?, ?, ? FROM venue_tables WHERE id = ? RETURNING id
                """).params(rate.dayKind().name(), rate.effectiveFrom(), rate.minimumKrw(), tableId)
                .query(Long.class).optional();
    }

    public Optional<Long> lockDayAndTable(LocalDate date, long tableId) {
        return jdbc.sql("""
                SELECT d.id FROM business_days d CROSS JOIN venue_tables t
                WHERE d.business_date = ? AND t.id = ? FOR UPDATE OF d, t
                """).params(date, tableId).query(Long.class).optional();
    }

    public void block(long dayId, long tableId) {
        if (jdbc.sql("SELECT count(*) FROM table_allocations WHERE day_id=? AND table_id=? AND released_at IS NULL AND kind<>'BLOCK'")
                .params(dayId,tableId).query(Long.class).single() > 0) {
            throw new com.ogv.common.ApiException(org.springframework.http.HttpStatus.CONFLICT,
                    "TABLE_TAKEN","이미 배정되었거나 결제 중인 테이블입니다.");
        }
        jdbc.sql("""
                INSERT INTO table_allocations (day_id, table_id, kind, state)
                VALUES (?, ?, 'BLOCK', 'BLOCKED')
                ON CONFLICT (day_id, table_id) WHERE released_at IS NULL DO NOTHING
                """).params(dayId, tableId).update();
    }

    public void unblock(long dayId, long tableId) {
        jdbc.sql("""
                UPDATE table_allocations SET released_at = clock_timestamp()
                WHERE day_id = ? AND table_id = ? AND kind = 'BLOCK' AND released_at IS NULL
                """).params(dayId, tableId).update();
    }
}
