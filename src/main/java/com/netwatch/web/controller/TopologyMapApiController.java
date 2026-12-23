package com.netwatch.web.controller;

import org.springframework.http.HttpStatus;
import com.netwatch.topology.dto.MapData.*;
import com.netwatch.topology.service.TopologyMapService;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/api/topology/maps")
public class TopologyMapApiController {
    private final TopologyMapService service;

    public TopologyMapApiController(TopologyMapService service) {
        this.service = service;
    }

    @GetMapping
    public List<Summary> list() {
        return service.list();
    }

    @GetMapping("/{id}")
    public Layout get(@PathVariable("id") long id) {
        return service.get(id);
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public Layout create(@RequestBody CreateRequest request) {
        return service.create(request);
    }

    @PutMapping("/{id}")
    public Layout update(@PathVariable("id") long id, @RequestBody UpdateRequest request) {
        return service.update(id, request);
    }

    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void delete(@PathVariable("id") long id) {
        service.delete(id);
    }
}
