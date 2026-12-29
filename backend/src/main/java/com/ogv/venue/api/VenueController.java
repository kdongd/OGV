package com.ogv.venue.api;

import com.ogv.venue.api.VenueDto.*;
import com.ogv.venue.application.VenueService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Positive;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;

import java.time.LocalDate;
import java.util.List;

@RestController
@RequestMapping("/api/v1")
@RequiredArgsConstructor
public class VenueController {
    private static final String BLOCK = "/admin/business-days/{businessDate}/tables/{tableId}/block";
    private final VenueService venue;

    @GetMapping("/business-days")
    public List<BusinessDay> days(@RequestParam LocalDate fromDate, @RequestParam LocalDate toDate) {
        return venue.days(fromDate, toDate);
    }

    @GetMapping("/tables/availability")
    public List<AvailableTable> availability(@RequestParam LocalDate businessDate,
                                             @RequestParam @Positive int partySize) {
        return venue.availability(businessDate, partySize);
    }

    @GetMapping("/admin/business-days/{businessDate}")
    public DaySettings settings(@PathVariable LocalDate businessDate) {
        return venue.settings(businessDate);
    }

    @PutMapping("/admin/business-days/{businessDate}")
    public DaySettings saveDay(@PathVariable LocalDate businessDate, @RequestBody @Valid DaySettings settings) {
        return venue.saveDay(businessDate, settings);
    }

    @GetMapping("/admin/tables")
    public List<DeskTable> tables(@RequestParam LocalDate businessDate) {
        return venue.tables(businessDate);
    }

    @PostMapping("/admin/tables")
    @ResponseStatus(HttpStatus.CREATED)
    public TableId createTable(@RequestBody @Valid TableSettings settings) {
        return venue.createTable(settings);
    }

    @PutMapping("/admin/tables/{tableId}")
    public TableSettings editTable(@PathVariable @Positive long tableId, @RequestBody @Valid TableSettings settings) {
        return venue.editTable(tableId, settings);
    }

    @PostMapping("/admin/tables/{tableId}/rates")
    @ResponseStatus(HttpStatus.CREATED)
    public RateId createRate(@PathVariable @Positive long tableId, @RequestBody @Valid RateInput rate) {
        return venue.createRate(tableId, rate);
    }

    @PutMapping(BLOCK)
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void block(@PathVariable LocalDate businessDate, @PathVariable @Positive long tableId) {
        venue.setBlocked(businessDate, tableId, true);
    }

    @DeleteMapping(BLOCK)
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void unblock(@PathVariable LocalDate businessDate, @PathVariable @Positive long tableId) {
        venue.setBlocked(businessDate, tableId, false);
    }
}
