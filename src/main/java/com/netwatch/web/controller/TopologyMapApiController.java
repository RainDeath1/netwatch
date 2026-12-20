package com.netwatch.web.controller;

import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

import java.util.HashSet;
import java.util.List;
import java.util.Set;

@RestController
@RequestMapping("/api/topology/maps")
public class TopologyMapApiController {
    private final JdbcTemplate jdbc;
    public TopologyMapApiController(JdbcTemplate jdbc) { this.jdbc = jdbc; }

    public record Summary(long id, String name, long revision) {}
    public record Node(Long deviceId, Integer x, Integer y) {}
    public record Edge(Long sourceDeviceId, Long targetDeviceId, String name) {}
    public record Layout(long id, String name, long revision, List<Node> nodes, List<Edge> edges) {}
    public record CreateRequest(String name) {}
    public record UpdateRequest(String name, Long revision, List<Node> nodes, List<Edge> edges) {}

    @GetMapping
    public List<Summary> list() {
        return jdbc.query("SELECT id,name,revision FROM topology_maps ORDER BY id",
                (rs,n) -> new Summary(rs.getLong("id"),rs.getString("name"),rs.getLong("revision")));
    }

    @GetMapping("/{id}")
    @Transactional(readOnly = true, isolation = org.springframework.transaction.annotation.Isolation.REPEATABLE_READ)
    public Layout get(@PathVariable("id") long id) {
        return read(id);
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    @Transactional
    public Layout create(@RequestBody CreateRequest request) {
        long id = jdbc.queryForObject("INSERT INTO topology_maps(name) VALUES (?) RETURNING id", Long.class, name(request.name()));
        return read(id);
    }

    @PutMapping("/{id}")
    @Transactional
    public Layout update(@PathVariable("id") long id, @RequestBody UpdateRequest request) {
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
        List<Long> revision = jdbc.queryForList("SELECT revision FROM topology_maps WHERE id=? FOR UPDATE",Long.class,id);
        if (revision.isEmpty()) throw missing();
        if (!revision.getFirst().equals(request.revision())) throw new ResponseStatusException(HttpStatus.CONFLICT,"Map changed; reload before saving");
        for (Node node : request.nodes()) {
            if (jdbc.queryForList("SELECT id FROM devices WHERE id=? FOR KEY SHARE",Long.class,node.deviceId()).isEmpty()) {
                throw bad("Unknown device: " + node.deviceId());
            }
        }
        jdbc.update("UPDATE topology_maps SET name=?,revision=revision+1,updated_at=CURRENT_TIMESTAMP WHERE id=?", name,id);
        jdbc.update("DELETE FROM topology_map_nodes WHERE map_id=?",id);
        jdbc.batchUpdate("INSERT INTO topology_map_nodes(map_id,device_id,x,y) VALUES (?,?,?,?)",
                request.nodes().stream().map(n -> new Object[]{id,n.deviceId(),n.x(),n.y()}).toList());
        jdbc.batchUpdate("INSERT INTO topology_map_edges(map_id,source_device_id,target_device_id,name) VALUES (?,?,?,?)",
                edges.stream().map(e -> new Object[]{id,Math.min(e.sourceDeviceId(),e.targetDeviceId()),Math.max(e.sourceDeviceId(),e.targetDeviceId()),name(e.name())}).toList());
        return read(id);
    }

    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @Transactional
    public void delete(@PathVariable("id") long id) {
        if (jdbc.update("DELETE FROM topology_maps WHERE id=?",id) == 0) throw missing();
    }

    private Layout read(long id) {
        List<Summary> result = jdbc.query("SELECT id,name,revision FROM topology_maps WHERE id=?",
                (rs,n) -> new Summary(rs.getLong("id"),rs.getString("name"),rs.getLong("revision")),id);
        if (result.isEmpty()) throw missing();
        Summary map = result.getFirst();
        List<Node> nodes = jdbc.query("SELECT device_id,x,y FROM topology_map_nodes WHERE map_id=? ORDER BY device_id",
                (rs,n) -> new Node(rs.getLong("device_id"),rs.getInt("x"),rs.getInt("y")),id);
        List<Edge> edges = jdbc.query("SELECT source_device_id,target_device_id,name FROM topology_map_edges WHERE map_id=? ORDER BY source_device_id,target_device_id",
                (rs,n) -> new Edge(rs.getLong("source_device_id"),rs.getLong("target_device_id"),rs.getString("name")),id);
        return new Layout(id,map.name(),map.revision(),nodes,edges);
    }
    private String name(String value) {
        if (value == null || value.isBlank() || value.strip().length() > 150) throw bad("Map name is required (1-150 characters)");
        return value.strip();
    }
    private boolean coordinate(Integer value) { return value != null && value >= 0 && value <= 100000; }
    private ResponseStatusException bad(String message) { return new ResponseStatusException(HttpStatus.BAD_REQUEST,message); }
    private ResponseStatusException missing() { return new ResponseStatusException(HttpStatus.NOT_FOUND,"Map not found"); }
}
