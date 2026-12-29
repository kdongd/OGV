package com.ogv.venue.domain;

import java.time.LocalDate;

public enum DayKind {
    WEEKDAY, WEEKEND;

    public static DayKind of(LocalDate businessDate) {
        return switch (businessDate.getDayOfWeek()) {
            case FRIDAY, SATURDAY -> WEEKEND;
            default -> WEEKDAY;
        };
    }
}
