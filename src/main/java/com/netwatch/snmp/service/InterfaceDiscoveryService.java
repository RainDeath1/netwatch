
package com.netwatch.snmp.service;

import com.netwatch.probe.model.ProbeTarget;
import com.netwatch.snmp.discovery.SnmpInterfaceDiscovery;
import com.netwatch.snmp.model.DiscoveredInterface;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

import java.io.IOException;
import java.util.List;

@Service
public class InterfaceDiscoveryService {

    private final SnmpTargetService targetService;
    private final SnmpInterfaceDiscovery discovery;
    private final NetworkInterfaceService interfaceService;

    public InterfaceDiscoveryService(
            SnmpTargetService targetService,
            SnmpInterfaceDiscovery discovery,
            NetworkInterfaceService interfaceService) {

        this.targetService = targetService;
        this.discovery = discovery;
        this.interfaceService = interfaceService;
    }

    public DiscoveryResult discover(
            Long deviceId,
            Long checkId) {

        ProbeTarget target = targetService.findTarget(
                deviceId,
                checkId
        );

        List<DiscoveredInterface> interfaces;

        try {

            interfaces = discovery.discover(target);

        } catch (IOException exception) {

            throw new ResponseStatusException(
                    HttpStatus.BAD_GATEWAY,
                    "SNMP interface discovery failed"
            );

        } catch (IllegalStateException |
                 IllegalArgumentException exception) {

            throw new ResponseStatusException(
                    HttpStatus.CONFLICT,
                    "Invalid SNMP discovery configuration"
            );
        }

        int saved = interfaceService.saveDiscovered(
                deviceId,
                interfaces
        );

        return new DiscoveryResult(
                deviceId,
                checkId,
                interfaces.size(),
                saved
        );
    }

    public record DiscoveryResult(
            Long deviceId,
            Long checkId,
            int discovered,
            int saved
    ) {
    }
}
