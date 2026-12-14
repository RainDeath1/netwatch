
package com.netwatch.sla.controller;

import com.netwatch.sla.dto.SlaReportResponse;
import com.netwatch.sla.service.SlaService;

import org.springframework.web.bind.annotation.*;

import java.math.BigDecimal;
import java.time.Instant;

@RestController
@RequestMapping("/api/sla")
public class SlaController {

    private final SlaService service;

    public SlaController(SlaService service) {

        this.service = service;
    }

    @GetMapping("/checks/{checkId}")
    public SlaReportResponse calculate(

            @PathVariable("checkId")
            Long checkId,

            @RequestParam("from")
            Instant from,

            @RequestParam("to")
            Instant to,

            @RequestParam(
                    name = "target",
                    defaultValue = "99.9"
            )
            BigDecimal target) {

        return service.calculate(
                checkId,
                from,
                to,
                target
        );
    }
}
