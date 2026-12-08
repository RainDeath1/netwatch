
package com.netwatch.snmp.service;

import com.netwatch.snmp.entity.NetworkInterface;
import com.netwatch.snmp.model.DiscoveredInterface;
import com.netwatch.snmp.repository.NetworkInterfaceRepository;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

@Service
public class NetworkInterfaceService {

    private final NetworkInterfaceRepository repository;

    public NetworkInterfaceService(
            NetworkInterfaceRepository repository) {

        this.repository = repository;
    }

    @Transactional
    public int saveDiscovered(
            Long deviceId,
            List<DiscoveredInterface> interfaces) {

        if (deviceId == null || deviceId <= 0) {

            throw new IllegalArgumentException(
                    "Invalid device ID"
            );
        }

        if (interfaces == null) {

            throw new IllegalArgumentException(
                    "Interface list is required"
            );
        }

        int saved = 0;

        for (DiscoveredInterface networkInterface :
                interfaces) {

            saved += repository.upsert(
                    deviceId,
                    networkInterface.interfaceIndex(),
                    networkInterface.name(),
                    networkInterface.description(),
                    networkInterface.macAddress(),
                    networkInterface.speedBps(),
                    networkInterface.adminStatus(),
                    networkInterface.operStatus()
            );
        }

        return saved;
    }

    @Transactional(readOnly = true)
    public List<NetworkInterface> findByDeviceId(
            Long deviceId) {

        return repository
                .findAllByDeviceIdOrderByInterfaceIndexAsc(
                        deviceId
                );
    }

    @Transactional(readOnly = true)
    public long countByDeviceId(Long deviceId) {

        return repository.countByDeviceId(deviceId);
    }
}
