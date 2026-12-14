package com.contentplanner.report;

import com.contentplanner.auth.AuthUtils;
import com.contentplanner.common.BadRequestException;
import com.contentplanner.report.ReportDtos.Overview;
import com.contentplanner.report.ReportDtos.Period;
import com.contentplanner.report.ReportDtos.Report;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.time.DateTimeException;
import java.time.LocalDate;
import java.time.ZoneId;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/reports")
@Tag(name = "Reports")
public class ReportController {

    private final ReportService reports;

    public ReportController(ReportService reports) {
        this.reports = reports;
    }

    @GetMapping
    @Operation(summary = "Weekly or monthly performance report with comparison to the previous period")
    public Report report(@AuthenticationPrincipal Jwt jwt, @RequestParam(defaultValue = "WEEK") Period period,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date,
            @RequestParam(defaultValue = "UTC") String zone) {
        ZoneId zoneId = zone(zone);
        return reports.report(AuthUtils.userId(jwt), period, date == null ? LocalDate.now(zoneId) : date, zoneId);
    }

    @GetMapping("/overview")
    @Operation(summary = "Dashboard numbers: pipeline counts and the last 30 days")
    public Overview overview(@AuthenticationPrincipal Jwt jwt, @RequestParam(defaultValue = "UTC") String zone) {
        return reports.overview(AuthUtils.userId(jwt), zone(zone));
    }

    private static ZoneId zone(String zone) {
        try {
            return ZoneId.of(zone);
        } catch (DateTimeException e) {
            throw new BadRequestException("Unknown time zone: " + zone);
        }
    }
}
