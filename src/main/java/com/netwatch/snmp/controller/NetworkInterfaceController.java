
package com.netwatch.snmp.controller;

import com.netwatch.snmp.entity.NetworkInterface;
import com.netwatch.snmp.service.InterfaceDiscoveryService;
import com.netwatch.snmp.service.NetworkInterfaceService;

import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/api/devices/{deviceId}/interfaces")
public class NetworkInterfaceController {

    private final InterfaceDiscoveryService discoveryService;
    private final NetworkInterfaceService interfaceService;

    public NetworkInterfaceController(
            InterfaceDiscoveryService discoveryService,
            NetworkInterfaceService interfaceService) {

        this.discoveryService = discoveryService;
        this.interfaceService = interfaceService;
    }

    @PostMapping("/discover")
    public InterfaceDiscoveryService.DiscoveryResult discover(
            @PathVariable("deviceId") Long deviceId,
            @RequestParam("checkId") Long checkId) {

        return discoveryService.discover(
                deviceId,
                checkId
        );
    }

    @GetMapping
    public List<NetworkInterface> findAll(
            @PathVariable("deviceId") Long deviceId) {

        return interfaceService.findByDeviceId(deviceId);
    }
}
