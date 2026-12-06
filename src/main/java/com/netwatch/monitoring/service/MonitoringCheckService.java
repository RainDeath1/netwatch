
package com.netwatch.monitoring.service;

import com.netwatch.device.Device;
import com.netwatch.device.DeviceRepository;
import com.netwatch.common.exception.DeviceNotFoundException;
import com.netwatch.monitoring.enums.CheckStatus;
import com.netwatch.monitoring.entity.MonitoringCheck;
import com.netwatch.monitoring.repository.MonitoringCheckRepository;
import com.netwatch.monitoring.dto.MonitoringCheckRequest;
import com.netwatch.monitoring.dto.MonitoringCheckResponse;

import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.Sort;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.net.URI;
import java.util.List;
import java.util.Objects;

@Service
@Transactional(readOnly = true)
public class MonitoringCheckService {

    private final MonitoringCheckRepository checkRepository;
    private final DeviceRepository deviceRepository;

    public MonitoringCheckService(
            MonitoringCheckRepository checkRepository,
            DeviceRepository deviceRepository) {

        this.checkRepository = checkRepository;
        this.deviceRepository = deviceRepository;
    }

    public List<MonitoringCheckResponse> findAll(Long deviceId) {

        List<MonitoringCheck> checks;

        if (deviceId == null) {
            checks = checkRepository.findAll(Sort.by("id"));
        } else {
            checks = checkRepository.findByDevice_Id(deviceId);
        }

        return checks.stream()
                .map(this::toResponse)
                .toList();
    }

    public MonitoringCheckResponse findById(Long id) {
        return toResponse(findCheck(id));
    }

    @Transactional
    public MonitoringCheckResponse create(
            MonitoringCheckRequest request) {

        Device device = findDevice(request.deviceId());

        MonitoringCheck check = new MonitoringCheck();
        check.setDevice(device);

        applyRequest(check, request);

        check.setStatus(CheckStatus.UNKNOWN);

        return saveCheck(check);
    }

    @Transactional
    public MonitoringCheckResponse update(
            Long id,
            MonitoringCheckRequest request) {

        MonitoringCheck check = findCheck(id);

        if (!Objects.equals(
                check.getDevice().getId(),
                request.deviceId())) {

            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Changing the device of an existing check is not allowed"
            );
        }

        applyRequest(check, request);

        check.setStatus(CheckStatus.UNKNOWN);

        return saveCheck(check);
    }

    @Transactional
    public void delete(Long id) {

        MonitoringCheck check = findCheck(id);

        try {
            checkRepository.delete(check);
            checkRepository.flush();

        } catch (DataIntegrityViolationException exception) {

            throw new ResponseStatusException(
                    HttpStatus.CONFLICT,
                    "Monitoring check has related records",
                    exception
            );
        }
    }

    private void applyRequest(
            MonitoringCheck check,
            MonitoringCheckRequest request) {

        Integer port = validateAndResolvePort(
                request,
                check.getDevice()
        );

        check.setName(request.name().strip());
        check.setCheckType(request.checkType());
        check.setPort(port);
        check.setEndpoint(
                request.endpoint() == null
                        ? null
                        : request.endpoint().strip()
        );

        check.setIntervalSeconds(
                request.intervalSeconds() == null
                        ? 60
                        : request.intervalSeconds()
        );

        check.setTimeoutMs(
                request.timeoutMs() == null
                        ? 3000
                        : request.timeoutMs()
        );

        check.setFailureThreshold(
                request.failureThreshold() == null
                        ? 3
                        : request.failureThreshold()
        );

        check.setEnabled(
                request.enabled() == null
                        || request.enabled()
        );
    }

    private Integer validateAndResolvePort(
            MonitoringCheckRequest request,
            Device device) {

        return switch (request.checkType()) {

            case ICMP -> {

                if (request.port() != null
                        || request.endpoint() != null) {

                    throw badRequest(
                            "ICMP does not require port or endpoint"
                    );
                }

                yield null;
            }

            case TCP -> {

                if (request.port() == null) {
                    throw badRequest(
                            "TCP check requires a port"
                    );
                }

                if (request.endpoint() != null) {
                    throw badRequest(
                            "TCP does not require endpoint"
                    );
                }

                yield request.port();
            }

            case HTTP -> validateHttpEndpoint(
                    request, device
            );

            case SNMP -> {

                if (request.endpoint() != null) {
                    throw badRequest(
                            "SNMP does not require HTTP endpoint"
                    );
                }

                yield request.port() == null
                        ? 161
                        : request.port();
            }
        };
    }

    private int validateHttpEndpoint(
            MonitoringCheckRequest request,
            Device device) {

        if (request.endpoint() == null
                || request.endpoint().isBlank()) {

            throw badRequest(
                    "HTTP check requires an endpoint"
            );
        }

        URI uri;

        try {
            uri = URI.create(request.endpoint().strip());

        } catch (IllegalArgumentException exception) {
            throw badRequest("Invalid HTTP endpoint");
        }

        String scheme = uri.getScheme();

        if (!"http".equalsIgnoreCase(scheme)
                && !"https".equalsIgnoreCase(scheme)) {

            throw badRequest(
                    "Only HTTP and HTTPS are supported"
            );
        }

        if (uri.getHost() == null
                || uri.getUserInfo() != null
                || uri.getFragment() != null) {

            throw badRequest("Invalid HTTP endpoint");
        }

        if (!uri.getHost().equalsIgnoreCase(device.getHost())) {

            throw badRequest(
                    "Endpoint host must match device host"
            );
        }

        int port = uri.getPort() == -1
                ? ("https".equalsIgnoreCase(scheme) ? 443 : 80)
                : uri.getPort();

        if (port < 1 || port > 65535) {
            throw badRequest("Invalid HTTP port");
        }

        if (request.port() != null
                && request.port() != port) {

            throw badRequest(
                    "Port must match endpoint port"
            );
        }

        return port;
    }

    private ResponseStatusException badRequest(String message) {

        return new ResponseStatusException(
                HttpStatus.BAD_REQUEST,
                message
        );
    }

    private MonitoringCheck findCheck(Long id) {

        return checkRepository.findById(id)
                .orElseThrow(() ->
                        new ResponseStatusException(
                                HttpStatus.NOT_FOUND,
                                "Monitoring check not found: " + id
                        )
                );
    }

    private Device findDevice(Long id) {

        return deviceRepository.findById(id)
                .orElseThrow(() ->
                        new DeviceNotFoundException(id)
                );
    }

    private MonitoringCheckResponse toResponse(
            MonitoringCheck check) {

        return new MonitoringCheckResponse(
                check.getId(),
                check.getDevice().getId(),
                check.getDevice().getName(),
                check.getDevice().getHost(),
                check.getName(),
                check.getCheckType(),
                check.getPort(),
                check.getEndpoint(),
                check.getIntervalSeconds(),
                check.getTimeoutMs(),
                check.getFailureThreshold(),
                check.isEnabled(),
                check.getStatus(),
                check.getCreatedAt()
        );
    }
    private MonitoringCheckResponse saveCheck(
            MonitoringCheck check) {

        try {
            return toResponse(
                    checkRepository.saveAndFlush(check)
            );

        } catch (DataIntegrityViolationException exception) {

            Throwable cause = exception;

            while (cause != null) {

                if (cause instanceof
                        org.hibernate.exception.ConstraintViolationException violation
                        && "uq_monitoring_check_target"
                        .equals(violation.getConstraintName())) {

                    throw new ResponseStatusException(
                            HttpStatus.CONFLICT,
                            "Monitoring check already exists"
                    );
                }

                cause = cause.getCause();
            }

            throw exception;
        }
    }
}
