
package com.netwatch.snmp.controller;

import com.netwatch.snmp.dto.SnmpProfileRequest;
import com.netwatch.snmp.model.SnmpProfile;
import com.netwatch.snmp.service.SnmpProfileService;

import jakarta.validation.Valid;

import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/devices/{deviceId}/snmp-profile")
public class SnmpProfileController {

    private final SnmpProfileService service;

    public SnmpProfileController(
            SnmpProfileService service) {

        this.service = service;
    }

    @GetMapping
    public SnmpProfile findByDeviceId(
            @PathVariable Long deviceId) {

        return service.findByDeviceId(deviceId);
    }

    @PutMapping
    public SnmpProfile save(
            @PathVariable Long deviceId,
            @Valid @RequestBody SnmpProfileRequest request) {

        return service.save(deviceId, request);
    }

    @DeleteMapping
    public ResponseEntity<Void> delete(
            @PathVariable Long deviceId) {

        service.delete(deviceId);

        return ResponseEntity.noContent().build();
    }
}
