package com.ogv.venue.api;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.ogv.venue.domain.DayKind;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.PositiveOrZero;

import java.time.LocalDate;
import java.time.OffsetDateTime;

public final class VenueDto {
    private VenueDto() {}

    public record BusinessDay(LocalDate businessDate, DayKind dayKind, OffsetDateTime opensAt,
                              OffsetDateTime closesAt, boolean closed, boolean visitOpen) {}

    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record DaySettings(@NotNull OffsetDateTime opensAt, @NotNull OffsetDateTime closesAt,
                              @NotNull Boolean closed, @PositiveOrZero Integer visitLimit) {}

    public record TableSettings(@NotBlank String code, @NotBlank String zone,
                                @NotNull @Positive Integer capacity, @NotNull Boolean active) {}

    public record RateInput(@NotNull DayKind dayKind, @NotNull LocalDate effectiveFrom,
                            @NotNull @PositiveOrZero Long minimumKrw) {}

    public record AvailableTable(long tableId, String code, String zone, int capacity,
                                 long minimumKrw, boolean available) {}

    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record DeskTable(long tableId, TableSettings settings, boolean available,
                            Long weekdayKrw, Long weekendKrw) {}

    public record TableId(long tableId) {}
    public record RateId(long rateId) {}
}
