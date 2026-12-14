
package com.netwatch.topology.discovery;

import com.netwatch.probe.model.ProbeTarget;
import com.netwatch.snmp.client.SnmpQueryClient;
import com.netwatch.topology.model.LldpNeighbor;
import com.netwatch.topology.model.LldpNeighbor.Identifier;

import org.snmp4j.smi.Integer32;
import org.snmp4j.smi.OctetString;
import org.snmp4j.smi.OID;
import org.snmp4j.smi.Variable;
import org.snmp4j.smi.VariableBinding;

import org.springframework.stereotype.Component;

import java.io.IOException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

@Component
public class LldpDiscoveryCollector {

    private static final String LOCAL_TABLE =
            "1.0.8802.1.1.2.1.3.7.1";

    private static final String REMOTE_TABLE =
            "1.0.8802.1.1.2.1.4.1.1";

    private final SnmpQueryClient client;

    public LldpDiscoveryCollector(
            SnmpQueryClient client) {

        this.client = client;
    }

    public List<LldpNeighbor> discover(
            ProbeTarget target) throws IOException {

        Map<RemoteKey, RemoteRow> remoteRows =
                readRemoteRows(target);

        if (remoteRows.isEmpty()) {
            return List.of();
        }

        Map<Integer, LocalRow> localRows =
                readLocalRows(target);

        List<LldpNeighbor> result =
                new ArrayList<>();

        for (var entry : remoteRows.entrySet()) {

            RemoteKey key = entry.getKey();

            RemoteRow remote = entry.getValue();

            LocalRow local =
                    localRows.get(key.localPort());

            // LLDP-сосед без обоих идентификаторов
            // не может быть надёжно сопоставлен.

            if (remote.chassisId == null
                    || remote.portId == null) {

                continue;
            }

            result.add(
                    new LldpNeighbor(

                            key.timeMark(),

                            key.localPort(),

                            key.remoteIndex(),

                            local == null
                                    ? null
                                    : identifier(
                                    local.portSubtype,
                                    local.portId
                            ),

                            local == null
                                    ? null
                                    : local.description,

                            identifier(
                                    remote.chassisSubtype,
                                    remote.chassisId
                            ),

                            identifier(
                                    remote.portSubtype,
                                    remote.portId
                            ),

                            remote.portDescription,

                            remote.systemName
                    )
            );
        }

        return List.copyOf(result);
    }

    private Map<RemoteKey, RemoteRow> readRemoteRows(
            ProbeTarget target) throws IOException {

        Map<RemoteKey, RemoteRow> rows =
                new LinkedHashMap<>();

        OID root = new OID(REMOTE_TABLE);

        for (VariableBinding binding :
                client.walk(target, REMOTE_TABLE)) {

            OID oid = binding.getOid();

            if (!oid.startsWith(root)
                    || oid.size() != root.size() + 4) {

                throw new IOException(
                        "Invalid LLDP remote table OID"
                );
            }

            int offset = root.size();

            int column = oid.get(offset);

            long timeMark = Integer.toUnsignedLong(
                    oid.get(offset + 1)
            );

            int localPort = oid.get(offset + 2);

            int remoteIndex = oid.get(offset + 3);

            if (localPort <= 0 || remoteIndex <= 0) {

                throw new IOException(
                        "Invalid LLDP remote table index"
                );
            }

            RemoteKey key = new RemoteKey(
                    timeMark,
                    localPort,
                    remoteIndex
            );

            RemoteRow row = rows.computeIfAbsent(
                    key,
                    ignored -> new RemoteRow()
            );

            Variable value = binding.getVariable();

            switch (column) {

                case 4 ->
                        row.chassisSubtype = integer(value);

                case 5 ->
                        row.chassisId = octets(value);

                case 6 ->
                        row.portSubtype = integer(value);

                case 7 ->
                        row.portId = octets(value);

                case 8 ->
                        row.portDescription = text(value);

                case 9 ->
                        row.systemName = text(value);

                default -> {
                    // Неиспользуемые LLDP-колонки.
                }
            }
        }

        return rows;
    }

    private Map<Integer, LocalRow> readLocalRows(
            ProbeTarget target) throws IOException {

        Map<Integer, LocalRow> rows =
                new HashMap<>();

        OID root = new OID(LOCAL_TABLE);

        for (VariableBinding binding :
                client.walk(target, LOCAL_TABLE)) {

            OID oid = binding.getOid();

            if (!oid.startsWith(root)
                    || oid.size() != root.size() + 2) {

                throw new IOException(
                        "Invalid LLDP local table OID"
                );
            }

            int column = oid.get(root.size());

            int localPort = oid.get(root.size() + 1);

            if (localPort <= 0) {

                throw new IOException(
                        "Invalid LLDP local port number"
                );
            }

            LocalRow row = rows.computeIfAbsent(
                    localPort,
                    ignored -> new LocalRow()
            );

            Variable value = binding.getVariable();

            switch (column) {

                case 2 ->
                        row.portSubtype = integer(value);

                case 3 ->
                        row.portId = octets(value);

                case 4 ->
                        row.description = text(value);

                default -> {
                }
            }
        }

        return rows;
    }

    private static Integer integer(
            Variable value) throws IOException {

        if (value instanceof Integer32 number) {

            return number.getValue();
        }

        throw new IOException(
                "Unexpected LLDP integer type"
        );
    }

    private static OctetString octets(
            Variable value) throws IOException {

        if (value instanceof OctetString string) {

            return string;
        }

        throw new IOException(
                "Unexpected LLDP string type"
        );
    }

    private static String text(
            Variable value) throws IOException {

        return octets(value).toString();
    }

    private static Identifier identifier(
            Integer subtype,
            OctetString value) {

        if (value == null
                || value.getValue().length == 0) {

            return null;
        }

        return new Identifier(

                subtype,

                HexFormat.of().formatHex(
                        value.getValue()
                ),

                value.toString()
        );
    }

    private record RemoteKey(

            long timeMark,

            int localPort,

            int remoteIndex

    ) {
    }

    private static final class RemoteRow {

        private Integer chassisSubtype;

        private OctetString chassisId;

        private Integer portSubtype;

        private OctetString portId;

        private String portDescription;

        private String systemName;
    }

    private static final class LocalRow {

        private Integer portSubtype;

        private OctetString portId;

        private String description;
    }
}
