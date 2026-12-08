
package com.netwatch.snmp.service;

import com.netwatch.probe.model.ProbeTarget;
import com.netwatch.snmp.entity.Metric;
import com.netwatch.snmp.metrics.SnmpTrafficCollector;
import com.netwatch.snmp.repository.MetricRepository;
import com.netwatch.snmp.repository.NetworkInterfaceRepository;

import org.springframework.data.domain.PageRequest;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

import java.io.IOException;
import java.util.List;

@Service
public class TrafficCollectionService {

    private final SnmpTargetService targetService;
    private final SnmpTrafficCollector collector;
    private final MetricRepository metricRepository;
    private final NetworkInterfaceRepository interfaceRepository;

    public TrafficCollectionService(
            SnmpTargetService targetService,
            SnmpTrafficCollector collector,
            MetricRepository metricRepository,
            NetworkInterfaceRepository interfaceRepository) {

        this.targetService = targetService;
        this.collector = collector;
        this.metricRepository = metricRepository;
        this.interfaceRepository = interfaceRepository;
    }

    public SnmpTrafficCollector.CollectionResult collect(
            Long deviceId,
            Long checkId) {

        ProbeTarget target = targetService.findTarget(
                deviceId,
                checkId
        );

        try {

            return collector.collect(target);

        } catch (IOException exception) {

            throw new ResponseStatusException(
                    HttpStatus.BAD_GATEWAY,
                    "SNMP traffic collection failed"
            );

        } catch (IllegalStateException |
                 IllegalArgumentException exception) {

            throw new ResponseStatusException(
                    HttpStatus.CONFLICT,
                    "Invalid traffic collection configuration"
            );
        }
    }

    public List<Metric> findRecent(
            Long deviceId,
            Long interfaceId,
            int limit) {

        if (limit < 1 || limit > 1000) {

            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Limit must be between 1 and 1000"
            );
        }

        interfaceRepository.findById(interfaceId)
                .filter(item ->
                        deviceId.equals(item.getDeviceId())
                )
                .orElseThrow(() ->
                        new ResponseStatusException(
                                HttpStatus.NOT_FOUND,
                                "Network interface not found"
                        )
                );

        return metricRepository
                .findAllByDeviceIdAndInterfaceIdOrderByCollectedAtDescIdDesc(
                        deviceId,
                        interfaceId,
                        PageRequest.of(0, limit)
                );
    }
}
