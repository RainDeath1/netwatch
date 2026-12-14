
package com.netwatch.topology.controller;

import com.netwatch.topology.dto.TopologyLinkRequest;
import com.netwatch.topology.dto.TopologyResponse;
import com.netwatch.topology.model.TopologyLink;
import com.netwatch.topology.service.TopologyService;
import com.netwatch.topology.dto.LinkUtilizationResponse;


import jakarta.validation.Valid;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/api/topology")
public class TopologyController {

    private final TopologyService service;

    public TopologyController(
            TopologyService service) {

        this.service = service;
    }

    @GetMapping
    public TopologyResponse getTopology() {

        return service.getTopology();
    }



    @GetMapping("/links")
    public List<TopologyLink> findLinks(

            @RequestParam(
                    name = "deviceId",
                    required = false
            )
            Long deviceId) {

        return service.findLinks(deviceId);
    }

    @GetMapping("/links/{id}")
    public TopologyLink findById(

            @PathVariable("id")
            Long id) {

        return service.findById(id);
    }

    @PostMapping("/links")
    @ResponseStatus(HttpStatus.CREATED)
    public TopologyLink create(

            @Valid
            @RequestBody
            TopologyLinkRequest request) {

        return service.create(request);
    }

    @PutMapping("/links/{id}")
    public TopologyLink update(

            @PathVariable("id")
            Long id,

            @Valid
            @RequestBody
            TopologyLinkRequest request) {

        return service.update(id, request);
    }

    @DeleteMapping("/links/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void delete(

            @PathVariable("id")
            Long id) {

        service.delete(id);
    }

    @GetMapping("/links/{id}/utilization")
    public LinkUtilizationResponse getUtilization(
            @PathVariable("id") Long id) {

        return service.getUtilization(id);
    }
}
