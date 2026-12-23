package com.netwatch.topology.repository;

import org.springframework.stereotype.Repository;
import org.springframework.jdbc.core.JdbcTemplate;
import com.netwatch.topology.dto.MapData.*;
import java.util.List;

@Repository
public class TopologyMapRepository {
    private final JdbcTemplate jdbc;

    public TopologyMapRepository(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public List<Summary> list() {
        return jdbc.query("SELECT id,name,revision FROM topology_maps ORDER BY id",
                (rs,n) -> new Summary(rs.getLong("id"),rs.getString("name"),rs.getLong("revision")));
    }

    public long insert(String name) {
        return jdbc.queryForObject("INSERT INTO topology_maps(name) VALUES (?) RETURNING id", Long.class, name);
    }

    public List<Long> lockRevision(long id) {
        return jdbc.queryForList("SELECT revision FROM topology_maps WHERE id=? FOR UPDATE", Long.class, id);
    }

    public boolean lockDevice(long id) {
        return !jdbc.queryForList("SELECT id FROM devices WHERE id=? FOR KEY SHARE", Long.class, id).isEmpty();
    }

    public void replace(long id, String name, List<Node> nodes, List<Edge> edges) {
        jdbc.update("UPDATE topology_maps SET name=?,revision=revision+1,updated_at=CURRENT_TIMESTAMP WHERE id=?", name,id);
        jdbc.update("DELETE FROM topology_map_nodes WHERE map_id=?",id);
        jdbc.batchUpdate("INSERT INTO topology_map_nodes(map_id,device_id,x,y) VALUES (?,?,?,?)",
                nodes.stream().map(n -> new Object[]{id,n.deviceId(),n.x(),n.y()}).toList());
        jdbc.batchUpdate("INSERT INTO topology_map_edges(map_id,source_device_id,target_device_id,name) VALUES (?,?,?,?)",
                edges.stream().map(e -> new Object[]{id,Math.min(e.sourceDeviceId(),e.targetDeviceId()),Math.max(e.sourceDeviceId(),e.targetDeviceId()),e.name().strip()}).toList());
    }

    public boolean delete(long id) {
        return jdbc.update("DELETE FROM topology_maps WHERE id=?", id) > 0;
    }

    public java.util.Optional<Layout> find(long id) {
        List<Summary> result = jdbc.query("SELECT id,name,revision FROM topology_maps WHERE id=?",
                (rs,n) -> new Summary(rs.getLong("id"),rs.getString("name"),rs.getLong("revision")),id);
        if (result.isEmpty()) return java.util.Optional.empty();
        Summary map = result.getFirst();
        List<Node> nodes = jdbc.query("SELECT device_id,x,y FROM topology_map_nodes WHERE map_id=? ORDER BY device_id",
                (rs,n) -> new Node(rs.getLong("device_id"),rs.getInt("x"),rs.getInt("y")),id);
        List<Edge> edges = jdbc.query("SELECT source_device_id,target_device_id,name FROM topology_map_edges WHERE map_id=? ORDER BY source_device_id,target_device_id",
                (rs,n) -> new Edge(rs.getLong("source_device_id"),rs.getLong("target_device_id"),rs.getString("name")),id);
        return java.util.Optional.of(new Layout(id, map.name(), map.revision(), nodes, edges));
    }
}
