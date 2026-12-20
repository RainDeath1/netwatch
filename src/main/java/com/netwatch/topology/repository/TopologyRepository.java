
package com.netwatch.topology.repository;

import com.netwatch.device.DeviceType;
import com.netwatch.topology.model.TopologyNode;
import com.netwatch.topology.model.TopologyLink;
import com.netwatch.topology.enums.LinkStatus;
import com.netwatch.probe.model.ProbeTarget;
import com.netwatch.topology.engine.RcaEngine.Failure;
import com.netwatch.topology.engine.RcaEngine.Connection;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.stereotype.Repository;

import java.sql.ResultSet;
import java.sql.SQLException;

import java.time.Instant;
import java.time.OffsetDateTime;

import java.util.List;
import java.util.Optional;
import java.math.BigDecimal;

import com.netwatch.topology.dto.TopologyLinkRequest;

@Repository
public class TopologyRepository {

    private final JdbcTemplate jdbcTemplate;


    private static final String LINK_QUERY = """
        SELECT
            nl.id,
            nl.name,
            nl.link_type,
            nl.source_device_id,
            nl.target_device_id,
            nl.source_interface_id,
            nl.target_interface_id,

            si.name AS source_interface_name,
            ti.name AS target_interface_name,

            si.admin_status AS source_admin_status,
            si.oper_status AS source_oper_status,

            ti.admin_status AS target_admin_status,
            ti.oper_status AS target_oper_status,

            si.last_polled_at AS source_last_polled_at,
            ti.last_polled_at AS target_last_polled_at,

            sd.enabled AS source_device_enabled,
            td.enabled AS target_device_enabled,

            nl.created_at

        FROM network_links nl

        JOIN devices sd
            ON sd.id = nl.source_device_id

        JOIN devices td
            ON td.id = nl.target_device_id

        LEFT JOIN network_interfaces si
            ON si.id = nl.source_interface_id

        LEFT JOIN network_interfaces ti
            ON ti.id = nl.target_interface_id
        """;


    private static final RowMapper<TopologyNode>
            NODE_MAPPER = (rs, rowNum) ->

            new TopologyNode(

                    rs.getLong("id"),

                    rs.getString("name"),

                    rs.getString("host"),

                    DeviceType.valueOf(
                            rs.getString("device_type")
                    ),

                    rs.getBoolean("enabled")
            );


    private static final RowMapper<TopologyLink>
            LINK_MAPPER = (rs, rowNum) ->

            new TopologyLink(

                    rs.getLong("id"),

                    rs.getString("name"),

                    rs.getString("link_type"),

                    rs.getLong("source_device_id"),

                    rs.getLong("target_device_id"),

                    rs.getObject(
                            "source_interface_id",
                            Long.class
                    ),

                    rs.getObject(
                            "target_interface_id",
                            Long.class
                    ),

                    rs.getString("source_interface_name"),

                    rs.getString("target_interface_name"),

                    rs.getString("source_admin_status"),

                    rs.getString("source_oper_status"),

                    rs.getString("target_admin_status"),

                    rs.getString("target_oper_status"),

                    readInstant(
                            rs,
                            "source_last_polled_at"
                    ),

                    readInstant(
                            rs,
                            "target_last_polled_at"
                    ),

                    readInstant(rs, "created_at"),

                    rs.getBoolean("source_device_enabled"),

                    rs.getBoolean("target_device_enabled"),

                    LinkStatus.UNKNOWN
            );


    public TopologyRepository(
            JdbcTemplate jdbcTemplate) {

        this.jdbcTemplate = jdbcTemplate;
    }

    public List<TopologyNode> findNodes() {

        return jdbcTemplate.query(
                """
                SELECT
                    id,
                    name,
                    host,
                    device_type,
                    enabled
                FROM devices
                ORDER BY id ASC
                """,

                NODE_MAPPER
        );
    }

    public List<TopologyLink> findLinks() {

        return jdbcTemplate.query(

                LINK_QUERY + " ORDER BY nl.id ASC",

                LINK_MAPPER
        );
    }

    public Optional<TopologyLink> findLinkById(
            Long linkId) {

        return jdbcTemplate.query(

                LINK_QUERY + " WHERE nl.id = ?",

                LINK_MAPPER,

                linkId

        ).stream().findFirst();
    }

    public List<TopologyLink> findLinksByDeviceId(
            Long deviceId) {

        return jdbcTemplate.query(

                LINK_QUERY + """
                     WHERE nl.source_device_id = ?
                        OR nl.target_device_id = ?
                     ORDER BY nl.id ASC
                    """,

                LINK_MAPPER,

                deviceId,

                deviceId
        );
    }

    private static Instant readInstant(
            ResultSet rs,
            String column) throws SQLException {

        OffsetDateTime value = rs.getObject(
                column,
                OffsetDateTime.class
        );

        return value == null
                ? null
                : value.toInstant();
    }


    public boolean lockDevices(
            Long sourceDeviceId,
            Long targetDeviceId) {

        List<Long> ids = jdbcTemplate.query(
                """
                SELECT id
                FROM devices
                WHERE id IN (?, ?)
                ORDER BY id
                FOR UPDATE
                """,

                (rs, rowNum) -> rs.getLong("id"),

                sourceDeviceId,

                targetDeviceId
        );

        return ids.size() == 2;
    }

    public boolean interfaceBelongsToDevice(
            Long interfaceId,
            Long deviceId) {

        return Boolean.TRUE.equals(
                jdbcTemplate.queryForObject(
                        """
                        SELECT EXISTS (
                            SELECT 1
                            FROM network_interfaces
                            WHERE id = ?
                              AND device_id = ?
                        )
                        """,

                        Boolean.class,

                        interfaceId,

                        deviceId
                )
        );
    }

    public boolean existsDuplicate(
            TopologyLinkRequest request,
            Long excludedLinkId) {

        return Boolean.TRUE.equals(
                jdbcTemplate.queryForObject(
                        """
                        SELECT EXISTS (
                            SELECT 1
                            FROM network_links
                            WHERE id <> ?
                              AND (
                                  (
                                      source_device_id = ?
                                      AND target_device_id = ?
                                      AND source_interface_id = ?
                                      AND target_interface_id = ?
                                  )
                                  OR
                                  (
                                      source_device_id = ?
                                      AND target_device_id = ?
                                      AND source_interface_id = ?
                                      AND target_interface_id = ?
                                  )
                              )
                        )
                        """,

                        Boolean.class,

                        excludedLinkId == null
                                ? 0L
                                : excludedLinkId,

                        request.sourceDeviceId(),

                        request.targetDeviceId(),

                        request.sourceInterfaceId(),

                        request.targetInterfaceId(),

                        request.targetDeviceId(),

                        request.sourceDeviceId(),

                        request.targetInterfaceId(),

                        request.sourceInterfaceId()
                )
        );
    }

    public Long insertLink(TopologyLinkRequest request) {

        return jdbcTemplate.queryForObject(
                """
                INSERT INTO network_links (
                    name,
                    link_type,
                    source_device_id,
                    target_device_id,
                    source_interface_id,
                    target_interface_id
                )
                VALUES (?, ?, ?, ?, ?, ?)
                RETURNING id
                """,

                Long.class,

                request.name().trim(),

                request.linkType(),

                request.sourceDeviceId(),

                request.targetDeviceId(),

                request.sourceInterfaceId(),

                request.targetInterfaceId()
        );
    }

    public boolean updateLink(
            Long linkId,
            TopologyLinkRequest request) {

        int updated = jdbcTemplate.update(
                """
                UPDATE network_links
                SET name = ?,
                    link_type = ?,
                    source_device_id = ?,
                    target_device_id = ?,
                    source_interface_id = ?,
                    target_interface_id = ?
                WHERE id = ?
                """,

                request.name().trim(),

                request.linkType(),

                request.sourceDeviceId(),

                request.targetDeviceId(),

                request.sourceInterfaceId(),

                request.targetInterfaceId(),

                linkId
        );

        return updated > 0;
    }

    public boolean deleteLink(Long linkId) {

        return jdbcTemplate.update(
                """
                DELETE FROM network_links
                WHERE id = ?
                """,

                linkId

        ) > 0;
    }


    public Optional<InterfaceTraffic> findLatestInterfaceTraffic(
            Long deviceId,
            Long interfaceId) {

        return jdbcTemplate.query(
                """
                WITH latest AS (
                    SELECT collected_at
                    FROM metrics
                    WHERE device_id = ?
                      AND interface_id = ?
                      AND metric_name IN (
                          'interface.in.octets',
                          'interface.out.octets',
                          'interface.in.bps',
                          'interface.out.bps',
                          'interface.in.utilization',
                          'interface.out.utilization'
                      )
                    ORDER BY collected_at DESC
                    LIMIT 1
                )
                SELECT
                    m.collected_at,
                    MAX(m.metric_value) FILTER (
                        WHERE m.metric_name = 'interface.in.bps'
                    ) AS in_bps,
                    MAX(m.metric_value) FILTER (
                        WHERE m.metric_name = 'interface.out.bps'
                    ) AS out_bps,
                    MAX(m.metric_value) FILTER (
                        WHERE m.metric_name = 'interface.in.utilization'
                    ) AS in_utilization,
                    MAX(m.metric_value) FILTER (
                        WHERE m.metric_name = 'interface.out.utilization'
                    ) AS out_utilization
                FROM metrics m
                JOIN latest l
                    ON l.collected_at = m.collected_at
                WHERE m.device_id = ?
                  AND m.interface_id = ?
                GROUP BY m.collected_at
                """,
                (rs, rowNum) -> new InterfaceTraffic(
                        rs.getBigDecimal("in_bps"),
                        rs.getBigDecimal("out_bps"),
                        rs.getBigDecimal("in_utilization"),
                        rs.getBigDecimal("out_utilization"),
                        readInstant(rs, "collected_at")
                ),
                deviceId,
                interfaceId,
                deviceId,
                interfaceId
        ).stream().findFirst();
    }

    public record InterfaceTraffic(
            BigDecimal inBps,
            BigDecimal outBps,
            BigDecimal inUtilization,
            BigDecimal outUtilization,
            Instant collectedAt
    ) { }


    public List<InterfaceIdentity> findInterfaceIdentities() {

        return jdbcTemplate.query(
                """
                SELECT
                    id,
                    device_id,
                    name,
                    mac_address
                FROM network_interfaces
                ORDER BY device_id, id
                """,
                (rs, rowNum) -> new InterfaceIdentity(
                        rs.getLong("id"),
                        rs.getLong("device_id"),
                        rs.getString("name"),
                        rs.getString("mac_address")
                )
        );
    }

    public record InterfaceIdentity(
            Long id,
            Long deviceId,
            String name,
            String macAddress
    ) { }


    public boolean areDevicesEnabled(
            Long sourceDeviceId,
            Long targetDeviceId) {

        return Boolean.TRUE.equals(
                jdbcTemplate.queryForObject(
                        """
                        SELECT COUNT(*) = 2
                        FROM devices
                        WHERE id IN (?, ?)
                          AND enabled = TRUE
                        """,
                        Boolean.class,
                        sourceDeviceId,
                        targetDeviceId
                )
        );
    }

    public Optional<Long> insertDiscoveredLinkIfAbsent(
            Long sourceDeviceId,
            Long targetDeviceId,
            Long sourceInterfaceId,
            Long targetInterfaceId,
            String name,
            String linkType) {

        return jdbcTemplate.query(
                """
                INSERT INTO network_links (
                    source_device_id,
                    target_device_id,
                    source_interface_id,
                    target_interface_id,
                    name,
                    link_type
                )
                SELECT ?, ?, ?, ?, ?, ?
                WHERE NOT EXISTS (
                    SELECT 1
                    FROM network_links
                    WHERE (
                        source_device_id = ?
                        AND target_device_id = ?
                        AND source_interface_id = ?
                        AND target_interface_id = ?
                    )
                    OR (
                        source_device_id = ?
                        AND target_device_id = ?
                        AND source_interface_id = ?
                        AND target_interface_id = ?
                    )
                )
                RETURNING id
                """,
                (rs, rowNum) -> rs.getLong("id"),

                sourceDeviceId,
                targetDeviceId,
                sourceInterfaceId,
                targetInterfaceId,
                name,
                linkType,

                sourceDeviceId,
                targetDeviceId,
                sourceInterfaceId,
                targetInterfaceId,

                targetDeviceId,
                sourceDeviceId,
                targetInterfaceId,
                sourceInterfaceId

        ).stream().findFirst();
    }

    public Optional<ProbeTarget> findLldpTarget(Long checkId) {

        return jdbcTemplate.query(
                """
                SELECT
                    d.id AS device_id,
                    d.host,
                    mc.port,
                    mc.endpoint,
                    mc.timeout_ms
                FROM monitoring_checks mc
                JOIN devices d
                    ON d.id = mc.device_id
                WHERE mc.id = ?
                  AND mc.check_type = 'SNMP'
                  AND mc.enabled = TRUE
                  AND d.enabled = TRUE
                """,
                (rs, rowNum) -> new ProbeTarget(
                        rs.getString("host"),
                        rs.getObject("port", Integer.class),
                        rs.getString("endpoint"),
                        rs.getInt("timeout_ms"),
                        rs.getLong("device_id")
                ),
                checkId
        ).stream().findFirst();
    }


    @org.springframework.beans.factory.annotation.Value("${netwatch.topology.max-interface-age-seconds:300}")
    private long rcaMaxAgeSeconds = 300;

    public List<Failure> findRcaFailures() {
        return jdbcTemplate.query("""
                SELECT i.id AS incident_id, mc.device_id, i.opened_at, mc.check_type AS kind,
                       CAST(NULL AS bigint) AS interface_id, CAST(NULL AS text) AS interface_name,
                       mc.name
                FROM incidents i
                JOIN monitoring_checks mc ON mc.id = i.check_id
                JOIN devices d ON d.id = mc.device_id
                WHERE i.status = 'OPEN' AND mc.status = 'DOWN'
                  AND mc.enabled AND d.enabled
                  AND mc.check_type IN ('ICMP', 'SNMP', 'TCP', 'HTTP')
                UNION ALL
                SELECT i.id, t.device_id, i.opened_at, 'LINK_DOWN', t.interface_id, n.name, t.name
                FROM incidents i
                JOIN metric_triggers t ON t.id = i.trigger_id
                JOIN devices d ON d.id = t.device_id
                JOIN network_interfaces n ON n.id = t.interface_id AND n.device_id = t.device_id
                WHERE i.status = 'OPEN' AND t.enabled AND d.enabled AND t.state = 'PROBLEM'
                  AND t.metric_name = 'interface.link.down'
                  AND t.comparison_operator = 'GT' AND t.last_value = 1
                  AND n.admin_status = 'UP'
                  AND n.oper_status IN ('DOWN', 'LOWER_LAYER_DOWN', 'NOT_PRESENT')
                  AND n.last_polled_at BETWEEN statement_timestamp() - (? * INTERVAL '1 second')
                                           AND statement_timestamp()
                ORDER BY opened_at, incident_id
                """, (rs, rowNum) -> new Failure(
                rs.getLong("incident_id"), rs.getLong("device_id"),
                readInstant(rs, "opened_at"), rs.getString("kind"),
                rs.getObject("interface_id", Long.class), rs.getString("interface_name"),
                rs.getString("name")), rcaMaxAgeSeconds);
    }

    public List<Connection> findRcaConnections() {

        return jdbcTemplate.query(
                """
                SELECT DISTINCT
                    nl.source_device_id,
                    nl.target_device_id,
                    nl.source_interface_id, nl.target_interface_id
                FROM network_links nl
                JOIN devices source
                    ON source.id = nl.source_device_id
                JOIN devices target
                    ON target.id = nl.target_device_id
                WHERE source.enabled = TRUE
                  AND target.enabled = TRUE
                """,
                (rs, rowNum) -> new Connection(
                        rs.getLong("source_device_id"),
                        rs.getLong("target_device_id"),
                        rs.getObject("source_interface_id", Long.class),
                        rs.getObject("target_interface_id", Long.class)
                )
        );
    }



}
