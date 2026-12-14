
package com.netwatch.topology.controller;

import com.netwatch.topology.service.RcaService;
import com.netwatch.topology.service.RcaService.AnalysisResponse;

import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/topology/rca")
public class RcaController {

    private final RcaService service;

    public RcaController(RcaService service) {

        this.service = service;
    }

    @GetMapping
    public AnalysisResponse analyze(

            @RequestParam(
                    name = "windowSeconds",
                    defaultValue = "60"
            )
            long windowSeconds) {

        return service.analyze(windowSeconds);
    }
}
