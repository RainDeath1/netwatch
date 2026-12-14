
package com.netwatch.topology.service;

import com.netwatch.topology.discovery
        .LldpTopologyDiscoveryService.ConfirmedLink;
import com.netwatch.topology.repository.TopologyRepository;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Optional;

@Service
public class LldpLinkPersistenceService {

    private final TopologyRepository repository;

    public LldpLinkPersistenceService(
            TopologyRepository repository) {

        this.repository = repository;
    }

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public Optional<Long> persist(
            ConfirmedLink link,
            String linkType) {

        Objects.requireNonNull(link);

        Long sourceDeviceId = link.sourceDeviceId();
        Long targetDeviceId = link.targetDeviceId();

        Long sourceInterfaceId = link.sourceInterfaceId();
        Long targetInterfaceId = link.targetInterfaceId();

        if (sourceDeviceId == null
                || targetDeviceId == null
                || sourceInterfaceId == null
                || targetInterfaceId == null
                || sourceDeviceId.equals(targetDeviceId)
                || linkType == null
                || linkType.isBlank()) {

            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Invalid discovered link"
            );
        }

        if (!repository.lockDevices(
                sourceDeviceId,
                targetDeviceId)) {

            throw new ResponseStatusException(
                    HttpStatus.NOT_FOUND,
                    "Source or target device not found"
            );
        }

        if (!repository.areDevicesEnabled(
                sourceDeviceId,
                targetDeviceId)) {

            throw new ResponseStatusException(
                    HttpStatus.CONFLICT,
                    "Source or target device is disabled"
            );
        }

        if (!repository.interfaceBelongsToDevice(
                sourceInterfaceId,
                sourceDeviceId)
                || !repository.interfaceBelongsToDevice(
                targetInterfaceId,
                targetDeviceId)) {

            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Invalid interface ownership"
            );
        }

        // Приводим направление соединения
        // к единому порядку идентификаторов.

        if (sourceDeviceId > targetDeviceId) {

            Long device = sourceDeviceId;

            sourceDeviceId = targetDeviceId;
            targetDeviceId = device;

            Long networkInterface = sourceInterfaceId;

            sourceInterfaceId = targetInterfaceId;
            targetInterfaceId = networkInterface;
        }

        String name = String.format(
                "LLDP %d:%d - %d:%d",
                sourceDeviceId,
                sourceInterfaceId,
                targetDeviceId,
                targetInterfaceId
        );

        return repository.insertDiscoveredLinkIfAbsent(
                sourceDeviceId,
                targetDeviceId,
                sourceInterfaceId,
                targetInterfaceId,
                name,
                linkType
        );
    }

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public List<Long> persistAll(
            List<ConfirmedLink> links,
            String linkType) {

        List<Long> createdIds = new ArrayList<>();

        for (ConfirmedLink link : links) {

            persist(link, linkType)
                    .ifPresent(createdIds::add);
        }

        return List.copyOf(createdIds);
    }

}
