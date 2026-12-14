
package com.netwatch.topology.service;

import com.netwatch.topology.dto.TopologyLinkRequest;
import com.netwatch.topology.dto.TopologyResponse;
import com.netwatch.topology.engine.LinkStatusEvaluator;
import com.netwatch.topology.model.TopologyLink;
import com.netwatch.topology.repository.TopologyRepository;
import com.netwatch.topology.dto.LinkUtilizationResponse;
import com.netwatch.topology.repository.TopologyRepository.InterfaceTraffic;

import org.springframework.beans.factory.annotation.Value;

import java.time.Duration;


import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.time.Instant;
import java.util.List;

@Service
@Transactional(readOnly = true)
public class TopologyService {

    private final TopologyRepository repository;

    private final Duration maxMetricAge;

    private final LinkStatusEvaluator statusEvaluator;

    public TopologyService(
            TopologyRepository repository,
            LinkStatusEvaluator statusEvaluator,
            @Value("${netwatch.topology.max-metric-age-seconds:180}")
            long maxMetricAgeSeconds) {

        if (maxMetricAgeSeconds <= 0) {
            throw new IllegalArgumentException(
                    "Maximum metric age must be positive"
            );
        }

        this.repository = repository;
        this.statusEvaluator = statusEvaluator;
        this.maxMetricAge = Duration.ofSeconds(maxMetricAgeSeconds);
    }

    @Transactional(
            readOnly = true,
            isolation = Isolation.REPEATABLE_READ
    )
    public TopologyResponse getTopology() {

        var nodes = repository.findNodes();

        var links = repository.findLinks();

        Instant now = Instant.now();

        return new TopologyResponse(

                nodes,

                applyStatuses(links, now),

                now
        );
    }

    public List<TopologyLink> findLinks(
            Long deviceId) {

        List<TopologyLink> links;

        if (deviceId == null) {

            links = repository.findLinks();

        } else {

            links = repository.findLinksByDeviceId(
                    deviceId
            );
        }

        return applyStatuses(
                links,
                Instant.now()
        );
    }

    public TopologyLink findById(Long linkId) {

        TopologyLink link = repository.findLinkById(linkId)

                .orElseThrow(
                        () -> new ResponseStatusException(
                                HttpStatus.NOT_FOUND,
                                "Network link not found: " + linkId
                        )
                );

        return link.withStatus(

                statusEvaluator.evaluate(
                        link,
                        Instant.now()
                )
        );
    }

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public TopologyLink create(
            TopologyLinkRequest request) {

        validate(request, null);

        try {

            Long linkId =
                    repository.insertLink(request);

            return findById(linkId);

        } catch (DataIntegrityViolationException exception) {

            throw new ResponseStatusException(
                    HttpStatus.CONFLICT,
                    "Network link conflicts with database constraints"
            );
        }
    }

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public TopologyLink update(
            Long linkId,
            TopologyLinkRequest request) {

        findById(linkId);

        validate(request, linkId);

        try {

            if (!repository.updateLink(linkId, request)) {

                throw new ResponseStatusException(
                        HttpStatus.NOT_FOUND,
                        "Network link not found: " + linkId
                );
            }

            return findById(linkId);

        } catch (DataIntegrityViolationException exception) {

            throw new ResponseStatusException(
                    HttpStatus.CONFLICT,
                    "Network link conflicts with database constraints"
            );
        }
    }

    @Transactional
    public void delete(Long linkId) {

        if (!repository.deleteLink(linkId)) {

            throw new ResponseStatusException(
                    HttpStatus.NOT_FOUND,
                    "Network link not found: " + linkId
            );
        }
    }

    private List<TopologyLink> applyStatuses(
            List<TopologyLink> links,
            Instant now) {

        return links.stream()

                .map(link -> link.withStatus(

                        statusEvaluator.evaluate(
                                link,
                                now
                        )
                ))

                .toList();
    }

    private void validate(
            TopologyLinkRequest request,
            Long excludedLinkId) {

        if (request.sourceDeviceId()
                .equals(request.targetDeviceId())) {

            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Source and target devices must differ"
            );
        }

        if (!repository.lockDevices(
                request.sourceDeviceId(),
                request.targetDeviceId())) {

            throw new ResponseStatusException(
                    HttpStatus.NOT_FOUND,
                    "Source or target device not found"
            );
        }

        if (!repository.interfaceBelongsToDevice(
                request.sourceInterfaceId(),
                request.sourceDeviceId())) {

            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Source interface does not belong to source device"
            );
        }

        if (!repository.interfaceBelongsToDevice(
                request.targetInterfaceId(),
                request.targetDeviceId())) {

            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Target interface does not belong to target device"
            );
        }

        if (repository.existsDuplicate(
                request,
                excludedLinkId)) {

            throw new ResponseStatusException(
                    HttpStatus.CONFLICT,
                    "Network link already exists"
            );
        }
    }

    @Transactional(
            readOnly = true,
            isolation = Isolation.REPEATABLE_READ
    )
    public LinkUtilizationResponse getUtilization(Long linkId) {

        TopologyLink link = findById(linkId);

        Instant now = Instant.now();

        return new LinkUtilizationResponse(
                link.id(),
                statusEvaluator.evaluate(link, now),

                readEndpoint(
                        link.sourceDeviceId(),
                        link.sourceInterfaceId(),
                        link.sourceInterfaceName(),
                        now
                ),

                readEndpoint(
                        link.targetDeviceId(),
                        link.targetInterfaceId(),
                        link.targetInterfaceName(),
                        now
                ),

                now
        );
    }

    private LinkUtilizationResponse.Endpoint readEndpoint(
            Long deviceId,
            Long interfaceId,
            String interfaceName,
            Instant now) {

        InterfaceTraffic traffic = interfaceId == null
                ? null
                : repository.findLatestInterfaceTraffic(
                deviceId,
                interfaceId
        ).orElse(null);

        Instant collectedAt = traffic == null
                ? null
                : traffic.collectedAt();

        boolean fresh = collectedAt != null
                && !collectedAt.isAfter(now)
                && Duration.between(collectedAt, now)
                .compareTo(maxMetricAge) <= 0;

        return new LinkUtilizationResponse.Endpoint(
                deviceId,
                interfaceId,
                interfaceName,
                fresh ? traffic.inBps() : null,
                fresh ? traffic.outBps() : null,
                fresh ? traffic.inUtilization() : null,
                fresh ? traffic.outUtilization() : null,
                collectedAt,
                fresh
        );
    }
}
