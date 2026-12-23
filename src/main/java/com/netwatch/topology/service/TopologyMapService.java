package com.netwatch.topology.service;

import com.netwatch.topology.repository.TopologyMapRepository;

import org.springframework.stereotype.Service;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;
import com.netwatch.topology.dto.MapData.*;
import org.springframework.transaction.annotation.Transactional;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

@Service
public class TopologyMapService {
    private final TopologyMapRepository repository;

    public TopologyMapService(TopologyMapRepository repository) {
        this.repository = repository;
    }

    public List<Summary> list() {
        return repository.list();
    }

    @Transactional(readOnly = true, isolation = org.springframework.transaction.annotation.Isolation.REPEATABLE_READ)
    public Layout get(long id) {
        return read(id);
    }

    @Transactional
    public Layout create(CreateRequest request) {
        long id = repository.insert(name(request.name()));
        return read(id);
    }

    @Transactional
    public Layout update(long id, UpdateRequest request) {
        String name = name(request.name());
        if (request.revision() == null || request.revision() < 0 || request.nodes() == null || request.nodes().size() > 1000) {
            throw bad("Invalid revision or node list (maximum 1000)");
        }
        Set<Long> seen = new HashSet<>();
        for (Node node : request.nodes()) {
            if (node == null || node.deviceId() == null || node.deviceId() <= 0 || !seen.add(node.deviceId()) ||
                    !coordinate(node.x()) || !coordinate(node.y())) throw bad("Invalid or duplicate node");
        }
        List<Edge> edges = request.edges() == null ? List.of() : request.edges();
        if (edges.size() > 2000) throw bad("Maximum 2000 diagram edges");
        Set<String> pairs = new HashSet<>();
        for (Edge edge : edges) {
            if (edge == null || edge.sourceDeviceId() == null || edge.targetDeviceId() == null ||
                    !seen.contains(edge.sourceDeviceId()) || !seen.contains(edge.targetDeviceId()) ||
                    edge.sourceDeviceId().equals(edge.targetDeviceId())) throw bad("Invalid diagram edge");
            name(edge.name());
            long a = Math.min(edge.sourceDeviceId(),edge.targetDeviceId()), b = Math.max(edge.sourceDeviceId(),edge.targetDeviceId());
            if (!pairs.add(a+":"+b)) throw bad("Duplicate diagram edge");
        }
        List<Long> revision = repository.lockRevision(id);
        if (revision.isEmpty()) throw missing();
        if (!revision.getFirst().equals(request.revision())) throw new ResponseStatusException(HttpStatus.CONFLICT,"Map changed; reload before saving");
        for (Node node : request.nodes()) {
            if (!repository.lockDevice(node.deviceId())) {
                throw bad("Unknown device: " + node.deviceId());
            }
        }
        repository.replace(id, name, request.nodes(), edges);
        return read(id);
    }

    @Transactional
    public void delete(long id) {
        if (!repository.delete(id)) throw missing();
    }

    private Layout read(long id) {
        return repository.find(id).orElseThrow(this::missing);
    }

    private String name(String value) {
        if (value == null || value.isBlank() || value.strip().length() > 150) throw bad("Map name is required (1-150 characters)");
        return value.strip();
    }
    private boolean coordinate(Integer value) { return value != null && value >= 0 && value <= 100000; }
    private ResponseStatusException bad(String message) { return new ResponseStatusException(HttpStatus.BAD_REQUEST,message); }
    private ResponseStatusException missing() { return new ResponseStatusException(HttpStatus.NOT_FOUND,"Map not found"); }
}
