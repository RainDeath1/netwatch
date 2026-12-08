
package com.netwatch.snmp.discovery;

import com.netwatch.probe.model.ProbeTarget;
import com.netwatch.snmp.client.SnmpQueryClient;
import com.netwatch.snmp.model.DiscoveredInterface;

import org.snmp4j.smi.*;

import org.springframework.stereotype.Service;

import java.io.IOException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;

@Service
public class SnmpInterfaceDiscovery {

    private static final String IF_INDEX =
            "1.3.6.1.2.1.2.2.1.1";

    private static final String IF_DESCR =
            "1.3.6.1.2.1.2.2.1.2";

    private static final String IF_SPEED =
            "1.3.6.1.2.1.2.2.1.5";

    private static final String IF_PHYS_ADDRESS =
            "1.3.6.1.2.1.2.2.1.6";

    private static final String IF_ADMIN_STATUS =
            "1.3.6.1.2.1.2.2.1.7";

    private static final String IF_OPER_STATUS =
            "1.3.6.1.2.1.2.2.1.8";

    private static final String IF_NAME =
            "1.3.6.1.2.1.31.1.1.1.1";

    private static final String IF_HIGH_SPEED =
            "1.3.6.1.2.1.31.1.1.1.15";

    private static final String IF_ALIAS =
            "1.3.6.1.2.1.31.1.1.1.18";

    private final SnmpQueryClient client;

    public SnmpInterfaceDiscovery(
            SnmpQueryClient client) {

        this.client = client;
    }

    public List<DiscoveredInterface> discover(
            ProbeTarget target) throws IOException {

        Map<Integer, Variable> indexes =
                readColumn(target, IF_INDEX);

        if (indexes.isEmpty()) {

            throw new IOException(
                    "No SNMP interfaces discovered"
            );
        }

        Map<Integer, Variable> descriptions =
                readColumn(target, IF_DESCR);

        Map<Integer, Variable> names =
                readColumn(target, IF_NAME);

        Map<Integer, Variable> aliases =
                readColumn(target, IF_ALIAS);

        Map<Integer, Variable> macAddresses =
                readColumn(target, IF_PHYS_ADDRESS);

        Map<Integer, Variable> speeds =
                readColumn(target, IF_SPEED);

        Map<Integer, Variable> highSpeeds =
                readColumn(target, IF_HIGH_SPEED);

        Map<Integer, Variable> adminStatuses =
                readColumn(target, IF_ADMIN_STATUS);

        Map<Integer, Variable> operStatuses =
                readColumn(target, IF_OPER_STATUS);

        List<DiscoveredInterface> result =
                new ArrayList<>();

        for (Integer index :
                indexes.keySet().stream().sorted().toList()) {

            Variable indexValue = indexes.get(index);

            if (!(indexValue instanceof Integer32 value)
                    || value.getValue() != index) {

                throw new IOException(
                        "Invalid SNMP interface index"
                );
            }

            String description =
                    readText(descriptions.get(index));

            String name =
                    readText(names.get(index));

            String alias =
                    readText(aliases.get(index));

            if (name == null) {

                name = description != null
                        ? description
                        : "Interface-" + index;
            }

            if (alias != null) {

                description = alias;
            }

            result.add(
                    new DiscoveredInterface(
                            index,
                            name,
                            description,
                            readMac(macAddresses.get(index)),
                            resolveSpeed(
                                    speeds.get(index),
                                    highSpeeds.get(index)
                            ),
                            resolveAdminStatus(
                                    adminStatuses.get(index)
                            ),
                            resolveOperStatus(
                                    operStatuses.get(index)
                            )
                    )
            );
        }

        return List.copyOf(result);
    }

    private Map<Integer, Variable> readColumn(
            ProbeTarget target,
            String rootOid) throws IOException {

        OID root = new OID(rootOid);

        Map<Integer, Variable> result =
                new HashMap<>();

        for (VariableBinding binding :
                client.walk(target, rootOid)) {

            OID oid = binding.getOid();

            if (!oid.startsWith(root)
                    || oid.size() != root.size() + 1) {

                throw new IOException(
                        "Invalid interface column OID"
                );
            }

            int index = oid.get(oid.size() - 1);

            if (index <= 0) {

                throw new IOException(
                        "Invalid interface index"
                );
            }

            if (result.putIfAbsent(
                    index,
                    binding.getVariable()
            ) != null) {

                throw new IOException(
                        "Duplicate interface index"
                );
            }
        }

        return result;
    }

    private String readText(Variable variable) {

        if (!(variable instanceof OctetString value)) {

            return null;
        }

        String text = value.toString().strip();

        return text.isBlank() ? null : text;
    }

    private String readMac(Variable variable) {

        if (!(variable instanceof OctetString value)) {

            return null;
        }

        byte[] bytes = value.getValue();

        if (bytes.length != 6) {

            return null;
        }

        return HexFormat.ofDelimiter(":")
                .withUpperCase()
                .formatHex(bytes);
    }

    private Long readUnsigned(Variable variable) {

        if (variable instanceof UnsignedInteger32 value) {

            return value.getValue();
        }

        return null;
    }

    private Long resolveSpeed(
            Variable speed,
            Variable highSpeed) {

        Long standardSpeed = readUnsigned(speed);

        Long extendedSpeed = readUnsigned(highSpeed);

        if (standardSpeed != null
                && standardSpeed > 0
                && standardSpeed < 4294967295L) {

            return standardSpeed;
        }

        if (extendedSpeed != null
                && extendedSpeed > 0) {

            return extendedSpeed * 1_000_000L;
        }

        return null;
    }

    private int readStatus(Variable variable) {

        if (variable instanceof Integer32 value) {

            return value.getValue();
        }

        return -1;
    }

    private String resolveAdminStatus(
            Variable variable) {

        return switch (readStatus(variable)) {

            case 1 -> "UP";
            case 2 -> "DOWN";
            case 3 -> "TESTING";
            default -> "UNKNOWN";
        };
    }

    private String resolveOperStatus(
            Variable variable) {

        return switch (readStatus(variable)) {

            case 1 -> "UP";
            case 2 -> "DOWN";
            case 3 -> "TESTING";
            case 4 -> "UNKNOWN";
            case 5 -> "DORMANT";
            case 6 -> "NOT_PRESENT";
            case 7 -> "LOWER_LAYER_DOWN";
            default -> "UNKNOWN";
        };
    }
}
