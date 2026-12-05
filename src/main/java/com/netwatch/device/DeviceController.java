
package com.netwatch.device;

import com.netwatch.device.dto.DeviceRequest;
import com.netwatch.device.dto.DeviceResponse;
import jakarta.validation.Valid;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.net.URI;
import java.util.List;

@RestController
@RequestMapping("/api/devices")
public class DeviceController {

    private final DeviceService deviceService;

    public DeviceController(DeviceService deviceService) {
        this.deviceService = deviceService;
    }

    @GetMapping
    public List<DeviceResponse> findAll(
            @RequestParam(required = false) String name,
            @RequestParam(required = false) DeviceType deviceType,
            @RequestParam(required = false) Boolean enabled) {

        return deviceService.findAll(name, deviceType, enabled);
    }

    @GetMapping("/{id}")
    public DeviceResponse findById(@PathVariable Long id) {
        return deviceService.findById(id);
    }

    @PostMapping
    public ResponseEntity<DeviceResponse> create(
            @Valid @RequestBody DeviceRequest request) {

        DeviceResponse response = deviceService.create(request);

        return ResponseEntity
                .created(URI.create("/api/devices/" + response.id()))
                .body(response);
    }

    @PutMapping("/{id}")
    public DeviceResponse update(
            @PathVariable Long id,
            @Valid @RequestBody DeviceRequest request) {

        return deviceService.update(id, request);
    }

    @DeleteMapping("/{id}")
    public ResponseEntity<Void> delete(@PathVariable Long id) {

        deviceService.delete(id);

        return ResponseEntity.noContent().build();
    }
}
