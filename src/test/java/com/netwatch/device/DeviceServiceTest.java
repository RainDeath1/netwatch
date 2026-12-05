
package com.netwatch.device;

import com.netwatch.common.exception.DeviceInUseException;
import com.netwatch.common.exception.DeviceNotFoundException;
import com.netwatch.device.dto.DeviceRequest;
import com.netwatch.device.dto.DeviceResponse;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DataIntegrityViolationException;

import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class DeviceServiceTest {

    private DeviceRepository deviceRepository;
    private DeviceService deviceService;

    @BeforeEach
    void setUp() {
        deviceRepository = mock(DeviceRepository.class);
        deviceService = new DeviceService(deviceRepository);
    }

    @Test
    void shouldCreateDevice() {

        DeviceRequest request = new DeviceRequest(
                "Debian-01",
                "192.168.56.10",
                DeviceType.SERVER,
                "Test server",
                "Test Laboratory",
                true
        );

        when(deviceRepository.saveAndFlush(any(Device.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));

        DeviceResponse response = deviceService.create(request);

        assertEquals("Debian-01", response.name());
        assertEquals("192.168.56.10", response.host());
        assertEquals(DeviceType.SERVER, response.deviceType());
        assertTrue(response.enabled());

        verify(deviceRepository).saveAndFlush(any(Device.class));
    }

    @Test
    void shouldEnableDeviceByDefault() {

        DeviceRequest request = new DeviceRequest(
                "Router-01",
                "192.168.56.20",
                DeviceType.ROUTER,
                null,
                null,
                null
        );

        when(deviceRepository.saveAndFlush(any(Device.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));

        DeviceResponse response = deviceService.create(request);

        assertTrue(response.enabled());
    }

    @Test
    void shouldFindDeviceById() {

        Device device = new Device();
        device.setName("Switch-01");
        device.setHost("192.168.56.30");
        device.setDeviceType(DeviceType.SWITCH);

        when(deviceRepository.findById(1L))
                .thenReturn(Optional.of(device));

        DeviceResponse response = deviceService.findById(1L);

        assertEquals("Switch-01", response.name());
        assertEquals(DeviceType.SWITCH, response.deviceType());

        verify(deviceRepository).findById(1L);
    }

    @Test
    void shouldThrowExceptionWhenDeviceNotFound() {

        when(deviceRepository.findById(999L))
                .thenReturn(Optional.empty());

        assertThrows(
                DeviceNotFoundException.class,
                () -> deviceService.findById(999L)
        );
    }

    @Test
    void shouldUpdateDevice() {

        Device device = new Device();
        device.setName("Old name");
        device.setHost("192.168.56.10");
        device.setDeviceType(DeviceType.SERVER);

        DeviceRequest request = new DeviceRequest(
                "New name",
                "192.168.56.11",
                DeviceType.VIRTUAL_MACHINE,
                "Updated server",
                "VirtualBox",
                false
        );

        when(deviceRepository.findById(1L))
                .thenReturn(Optional.of(device));

        when(deviceRepository.saveAndFlush(any(Device.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));

        DeviceResponse response = deviceService.update(1L, request);

        assertEquals("New name", response.name());
        assertEquals("192.168.56.11", response.host());
        assertEquals(DeviceType.VIRTUAL_MACHINE, response.deviceType());
        assertFalse(response.enabled());

        verify(deviceRepository).saveAndFlush(device);
    }

    @Test
    void shouldDeleteDevice() {

        Device device = new Device();

        when(deviceRepository.findById(1L))
                .thenReturn(Optional.of(device));

        deviceService.delete(1L);

        verify(deviceRepository).delete(device);
        verify(deviceRepository).flush();
    }

    @Test
    void shouldThrowExceptionWhenDeviceInUse() {

        Device device = new Device();

        when(deviceRepository.findById(1L))
                .thenReturn(Optional.of(device));

        doThrow(new DataIntegrityViolationException(
                "Foreign key constraint violation"
        )).when(deviceRepository).flush();

        assertThrows(
                DeviceInUseException.class,
                () -> deviceService.delete(1L)
        );
    }
}
