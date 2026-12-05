
package com.netwatch.device;

import com.netwatch.common.exception.DeviceInUseException;
import com.netwatch.common.exception.DeviceNotFoundException;
import com.netwatch.device.dto.DeviceRequest;
import com.netwatch.device.dto.DeviceResponse;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

@Service
@Transactional(readOnly = true)
public class DeviceService {

    private final DeviceRepository deviceRepository;

    public DeviceService(DeviceRepository deviceRepository) {
        this.deviceRepository = deviceRepository;
    }

    public List<DeviceResponse> findAll(
            String name,
            DeviceType deviceType,
            Boolean enabled) {

        return deviceRepository.findAll(
                        DeviceSpecification.filter(
                                name, deviceType, enabled
                        ),
                        Sort.by("id")
                )
                .stream()
                .map(this::toResponse)
                .toList();
    }

    public DeviceResponse findById(Long id) {
        return toResponse(findDevice(id));
    }

    @Transactional
    public DeviceResponse create(DeviceRequest request) {

        Device device = new Device();

        device.setName(request.name().strip());
        device.setHost(request.host().strip());
        device.setDeviceType(request.deviceType());
        device.setDescription(request.description());
        device.setLocation(request.location());
        device.setEnabled(
                request.enabled() == null || request.enabled()
        );

        Device savedDevice = deviceRepository.saveAndFlush(device);

        return toResponse(savedDevice);
    }

    @Transactional
    public DeviceResponse update(Long id, DeviceRequest request) {

        Device device = findDevice(id);

        device.setName(request.name().strip());
        device.setHost(request.host().strip());
        device.setDeviceType(request.deviceType());
        device.setDescription(request.description());
        device.setLocation(request.location());

        if (request.enabled() != null) {
            device.setEnabled(request.enabled());
        }

        Device updatedDevice = deviceRepository.saveAndFlush(device);

        return toResponse(updatedDevice);
    }

    @Transactional
    public void delete(Long id) {

        Device device = findDevice(id);

        try {
            deviceRepository.delete(device);
            deviceRepository.flush();
        } catch (DataIntegrityViolationException exception) {
            throw new DeviceInUseException(id, exception);
        }
    }

    private Device findDevice(Long id) {
        return deviceRepository.findById(id)
                .orElseThrow(() -> new DeviceNotFoundException(id));
    }

    private DeviceResponse toResponse(Device device) {

        return new DeviceResponse(
                device.getId(),
                device.getName(),
                device.getHost(),
                device.getDeviceType(),
                device.getDescription(),
                device.getLocation(),
                device.isEnabled(),
                device.getCreatedAt(),
                device.getUpdatedAt()
        );
    }
}
