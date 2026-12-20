package com.netwatch.snmp.service;

import com.netwatch.snmp.model.DiscoveredInterface;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.util.HashSet;
import java.util.List;

@Service
public class InterfacePollService {

    // Only interfaces present in this poll get samples. Match by device and ifIndex,
    // but store the database interface ID used by TriggerRepository.
    private static final String INSERT = """
            INSERT INTO metrics (device_id, interface_id, metric_name,
                                 metric_value, unit, collected_at)
            SELECT n.device_id, n.id, m.name, m.val, m.unit, statement_timestamp()
            FROM network_interfaces n
            CROSS JOIN (VALUES
                ('interface.admin.status', CAST(? AS numeric), 'enum'),
                ('interface.oper.status', CAST(? AS numeric), 'enum'),
                ('interface.link.down', CAST(? AS numeric), 'state')
            ) AS m(name, val, unit)
            WHERE n.device_id = ? AND n.interface_index = ?
            """;

    private final NetworkInterfaceService inventory;
    private final JdbcTemplate jdbc;

    public InterfacePollService(NetworkInterfaceService inventory, JdbcTemplate jdbc) {
        this.inventory = inventory;
        this.jdbc = jdbc;
    }

    @Transactional
    public int savePoll(Long deviceId, List<DiscoveredInterface> interfaces) {
        var indexes = new HashSet<Integer>();
        for (var port : interfaces) {
            if (!indexes.add(port.interfaceIndex())) {
                throw new IllegalArgumentException("Duplicate ifIndex in discovery");
            }
        }
        int saved = inventory.saveDiscovered(deviceId, interfaces);
        if (interfaces.isEmpty()) {
            return saved;
        }
        jdbc.batchUpdate(INSERT, interfaces, 250, (ps, port) -> {
            ps.setInt(1, adminCode(port.adminStatus()));
            ps.setInt(2, operCode(port.operStatus()));
            ps.setBigDecimal(3, linkDown(port.adminStatus(), port.operStatus()));
            ps.setLong(4, deviceId);
            ps.setInt(5, port.interfaceIndex());
        });
        return saved;
    }

    static int adminCode(String admin) {
        return switch (admin) {
            case "UP" -> 1;
            case "DOWN" -> 2;
            case "TESTING" -> 3;
            default -> 0; // Local sentinel for an unavailable administrative state
        };
    }

    static int operCode(String oper) {
        return switch (oper) {
            case "UP" -> 1;
            case "DOWN" -> 2;
            case "TESTING" -> 3;
            case "DORMANT" -> 5;
            case "NOT_PRESENT" -> 6;
            case "LOWER_LAYER_DOWN" -> 7;
            default -> 4;
        };
    }

    // GT 0.5, recovery <= 0. Neutral samples interrupt both consecutive
    // counters without opening an incident or claiming a confirmed recovery.
    static BigDecimal linkDown(String admin, String oper) {
        if (!"UP".equals(admin)) {
            return BigDecimal.valueOf(5, 1);
        }
        return switch (oper) {
            case "UP" -> BigDecimal.ZERO;
            case "DOWN", "NOT_PRESENT", "LOWER_LAYER_DOWN" -> BigDecimal.ONE;
            default -> BigDecimal.valueOf(5, 1);
        };
    }
}
