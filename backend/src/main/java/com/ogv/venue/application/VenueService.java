package com.ogv.venue.application;

import com.ogv.common.ApiException;
import com.ogv.venue.api.VenueDto.*;
import com.ogv.venue.domain.DayKind;
import com.ogv.venue.persistence.VenueRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class VenueService {
    private static final ZoneId SEOUL = ZoneId.of("Asia/Seoul");
    private final VenueRepository repository;

    public List<BusinessDay> days(LocalDate from, LocalDate to) {
        if (from.isAfter(to)) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "INVALID_INPUT", "조회 기간을 확인해 주세요.");
        }
        return repository.days(from, to);
    }

    public DaySettings settings(LocalDate date) {
        return repository.settings(date).orElseThrow(ApiException::notFound);
    }

    @Transactional
    public DaySettings saveDay(LocalDate date, DaySettings day) {
        if (!day.opensAt().atZoneSameInstant(SEOUL).toLocalDate().equals(date)
                || !day.closesAt().isAfter(day.opensAt())) {
            throw new ApiException(HttpStatus.UNPROCESSABLE_CONTENT, "INVALID_HOURS",
                    "한국 시간으로 영업 시작일과 마감 시각을 확인해 주세요.");
        }
        repository.saveDay(date, DayKind.of(date), day);
        return settings(date);
    }

    public List<DeskTable> tables(LocalDate date) {
        return repository.tables(date);
    }

    public List<AvailableTable> availability(LocalDate date, int partySize) {
        DayKind kind = DayKind.of(date);
        return tables(date).stream()
                .filter(table -> table.settings().active() && minimum(table, kind) != null)
                .map(table -> new AvailableTable(table.tableId(), table.settings().code(), table.settings().zone(),
                        table.settings().capacity(), minimum(table, kind),
                        table.available() && partySize <= table.settings().capacity()))
                .toList();
    }

    private Long minimum(DeskTable table, DayKind kind) {
        return kind == DayKind.WEEKEND ? table.weekendKrw() : table.weekdayKrw();
    }

    @Transactional
    public TableId createTable(TableSettings settings) {
        try {
            return new TableId(repository.insertTable(settings));
        } catch (DuplicateKeyException ex) {
            throw duplicateCode();
        }
    }

    @Transactional
    public TableSettings editTable(long id, TableSettings settings) {
        try {
            if (!repository.updateTable(id, settings)) {
                throw ApiException.notFound();
            }
            return settings;
        } catch (DuplicateKeyException ex) {
            throw duplicateCode();
        }
    }

    private ApiException duplicateCode() {
        return new ApiException(HttpStatus.CONFLICT, "CODE_TAKEN", "이미 사용 중인 테이블 번호입니다.");
    }

    @Transactional
    public RateId createRate(long id, RateInput rate) {
        try {
            return new RateId(repository.insertRate(id, rate).orElseThrow(ApiException::notFound));
        } catch (DuplicateKeyException ex) {
            throw new ApiException(HttpStatus.CONFLICT, "RATE_CONFLICT", "같은 적용일과 요일 구분의 요금이 있습니다.");
        }
    }

    @Transactional
    public void setBlocked(LocalDate date, long tableId, boolean blocked) {
        long dayId = repository.lockDayAndTable(date, tableId).orElseThrow(ApiException::notFound);
        if (blocked) {
            repository.block(dayId, tableId);
        } else {
            repository.unblock(dayId, tableId);
        }
    }
}
