package com.netwatch.report;

import org.springframework.web.bind.annotation.*;
import java.math.BigDecimal;
import java.time.Instant;

@RestController
@RequestMapping("/api/reports")
public class ReportController {
    private final ReportService reports;

    public ReportController(ReportService reports) {
        this.reports = reports;
    }

    @GetMapping("/{type}")
    public ReportService.Report generate(
            @PathVariable("type") String type,
            @RequestParam(name="deviceId", required=false) Long deviceId,
            @RequestParam("from") Instant from,
            @RequestParam("to") Instant to,
            @RequestParam(name="target", defaultValue="99.9") BigDecimal target) {
        return reports.generate(type, deviceId, from, to, target);
    }
}
