
package com.netwatch.snmp.service;

import com.netwatch.device.DeviceRepository;
import com.netwatch.probe.model.ProbeTarget;
import com.netwatch.snmp.entity.Metric;
import com.netwatch.snmp.metrics.SnmpSystemMetricsCollector;
import com.netwatch.snmp.repository.MetricRepository;

import org.springframework.data.domain.PageRequest;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

import java.io.IOException;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

@Service
public class SystemMetricsCollectionService {

    private final Set<Long> activeCollections =
            ConcurrentHashMap.newKeySet();

    private final SnmpTargetService targetService;
    private final SnmpSystemMetricsCollector collector;
    private final MetricRepository metricRepository;
    private final DeviceRepository deviceRepository;

    public SystemMetricsCollectionService(
            SnmpTargetService targetService,
            SnmpSystemMetricsCollector collector,
            MetricRepository metricRepository,
            DeviceRepository deviceRepository) {

        this.targetService = targetService;
        this.collector = collector;
        this.metricRepository = metricRepository;
        this.deviceRepository = deviceRepository;
    }

    public SnmpSystemMetricsCollector.CollectionResult collect(
            Long deviceId,
            Long checkId) {

        ProbeTarget target = targetService.findTarget(
                deviceId,
                checkId
        );

        if (!activeCollections.add(deviceId)) {

            throw new ResponseStatusException(
                    HttpStatus.CONFLICT,
                    "System metrics collection is already running"
            );
        }

        try {

            return collector.collect(target);

        } catch (IOException exception) {

            throw new ResponseStatusException(
                    HttpStatus.BAD_GATEWAY,
                    "SNMP system metrics collection failed"
            );

        } catch (IllegalArgumentException |
                 IllegalStateException exception) {

            throw new ResponseStatusException(
                    HttpStatus.CONFLICT,
                    "Invalid system metrics configuration"
            );

        } finally {

            activeCollections.remove(deviceId);
        }
    }

    public List<Metric> findRecent(
            Long deviceId,
            int limit) {

        if (limit < 1 || limit > 1000) {

            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Limit must be between 1 and 1000"
            );
        }

        if (!deviceRepository.existsById(deviceId)) {

            throw new ResponseStatusException(
                    HttpStatus.NOT_FOUND,
                    "Device not found"
            );
        }

        return metricRepository
                .findAllByDeviceIdAndInterfaceIdIsNullOrderByCollectedAtDescIdDesc(
                        deviceId,
                        PageRequest.of(0, limit)
                );
    }
}
