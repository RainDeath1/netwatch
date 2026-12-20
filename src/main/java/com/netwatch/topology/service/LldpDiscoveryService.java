package com.netwatch.topology.service;

import com.netwatch.probe.model.ProbeTarget;
import com.netwatch.snmp.client.SnmpQueryClient.ConfigurationException;
import com.netwatch.snmp.client.SnmpQueryClient.OidUnavailableException;
import com.netwatch.snmp.client.SnmpQueryClient.TargetNotAllowedException;
import com.netwatch.topology.discovery.LldpTopologyDiscoveryService;
import com.netwatch.topology.discovery.LldpTopologyDiscoveryService.ConfirmedLink;
import com.netwatch.topology.repository.TopologyRepository;

import org.springframework.http.HttpStatus;
import org.springframework.http.HttpStatusCode;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

import java.io.IOException;
import java.time.Instant;
import java.util.List;

@Service
public class LldpDiscoveryService {

    private final TopologyRepository repository;
    private final LldpTopologyDiscoveryService discovery;
    private final LldpLinkPersistenceService persistence;

    public LldpDiscoveryService(
            TopologyRepository repository,
            LldpTopologyDiscoveryService discovery,
            LldpLinkPersistenceService persistence) {

        this.repository = repository;
        this.discovery = discovery;
        this.persistence = persistence;
    }

    public DiscoveryResponse discover(
            Long sourceCheckId,
            Long targetCheckId,
            String linkType,
            boolean persist) {

        if (sourceCheckId == null
                || targetCheckId == null
                || sourceCheckId.equals(targetCheckId)) {

            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Two different SNMP checks are required"
            );
        }

        if (!"FIBER".equals(linkType)
                && !"ETHERNET".equals(linkType)) {

            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Unsupported discovered link type"
            );
        }

        ProbeTarget source = findTarget(sourceCheckId);
        ProbeTarget target = findTarget(targetCheckId);

        if (source.deviceId().equals(target.deviceId())) {

            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Two different devices are required"
            );
        }

        List<ConfirmedLink> confirmed;

        try {
            confirmed = discovery.discover(source, target);

        } catch (TargetNotAllowedException exception) {
            throw new ResponseStatusException(
                    HttpStatus.FORBIDDEN,
                    "SNMP target is not allowed by the configured target policy",
                    exception
            );
        } catch (ConfigurationException exception) {
            throw new ResponseStatusException(
                    HttpStatus.CONFLICT,
                    "SNMP profile or credentials are missing, disabled or invalid",
                    exception
            );
        } catch (OidUnavailableException exception) {
            throw new ResponseStatusException(
                    HttpStatusCode.valueOf(422),
                    "Required LLDP data is unavailable: check LLDP-MIB support and SNMP access rights",
                    exception
            );
        } catch (IllegalArgumentException exception) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Invalid SNMP target or LLDP discovery parameters",
                    exception
            );
        } catch (IOException exception) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_GATEWAY,
                    "LLDP discovery failed",
                    exception
            );
        }

        List<Long> createdIds = persist
                ? persistence.persistAll(confirmed, linkType)
                : List.of();

        return new DiscoveryResponse(
                source.deviceId(),
                target.deviceId(),
                persist,
                confirmed.size(),
                createdIds.size(),
                persist
                        ? confirmed.size() - createdIds.size()
                        : 0,
                confirmed,
                createdIds,
                Instant.now()
        );
    }

    private ProbeTarget findTarget(Long checkId) {
        return repository.findLldpTarget(checkId)
                .orElseThrow(
                        () -> new ResponseStatusException(
                                HttpStatus.NOT_FOUND,
                                "Enabled SNMP check not found: " + checkId
                        )
                );
    }

    public record DiscoveryResponse(
            Long sourceDeviceId,
            Long targetDeviceId,
            boolean persistenceEnabled,
            int confirmedCount,
            int createdCount,
            int existingCount,
            List<ConfirmedLink> confirmedLinks,
            List<Long> createdLinkIds,
            Instant discoveredAt
    ) { }
}
