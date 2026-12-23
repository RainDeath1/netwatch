package com.netwatch.topology.dto;

import java.util.List;

public final class MapData {
    private MapData() {}

    public record Summary(long id, String name, long revision) {}
    public record Node(Long deviceId, Integer x, Integer y) {}
    public record Edge(Long sourceDeviceId, Long targetDeviceId, String name) {}
    public record Layout(long id, String name, long revision, List<Node> nodes, List<Edge> edges) {}
    public record CreateRequest(String name) {}
    public record UpdateRequest(String name, Long revision, List<Node> nodes, List<Edge> edges) {}
}
