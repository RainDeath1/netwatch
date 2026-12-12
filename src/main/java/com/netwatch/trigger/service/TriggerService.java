
package com.netwatch.trigger.service;

import com.netwatch.incident.service.IncidentService;
import com.netwatch.trigger.dto.TriggerRequest;
import com.netwatch.trigger.entity.MetricTrigger;
import com.netwatch.trigger.entity.MetricTrigger.Definition;
import com.netwatch.trigger.enums.TriggerOperator;
import com.netwatch.trigger.repository.TriggerRepository;

import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.util.List;
import java.util.Objects;

@Service
@Transactional(readOnly = true)
public class TriggerService {

    private final TriggerRepository repository;
    private final IncidentService incidentService;
    private final JdbcTemplate jdbcTemplate;

    public TriggerService(
            TriggerRepository repository,
            IncidentService incidentService,
            JdbcTemplate jdbcTemplate) {

        this.repository = repository;
        this.incidentService = incidentService;
        this.jdbcTemplate = jdbcTemplate;
    }

    @Transactional
    public MetricTrigger create(TriggerRequest request) {

        Definition definition = request.toDefinition();

        validateThresholds(definition);

        validateTarget(definition);

        return repository.create(definition);
    }

    public MetricTrigger findById(Long triggerId) {

        return repository.findById(triggerId)
                .orElseThrow(() ->
                        new ResponseStatusException(
                                HttpStatus.NOT_FOUND,
                                "Trigger not found: " + triggerId
                        )
                );
    }

    public List<MetricTrigger> findAll(
            Long deviceId,
            int limit,
            int offset) {

        if (limit < 1 || limit > 500 || offset < 0) {

            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Invalid pagination parameters"
            );
        }

        return repository.findAll(
                deviceId,
                limit,
                offset
        );
    }

    @Transactional
    public MetricTrigger update(
            Long triggerId,
            TriggerRequest request) {

        MetricTrigger current = findForUpdate(triggerId);

        Definition definition = request.toDefinition();

        validateThresholds(definition);

        validateImmutableTarget(
                current,
                definition
        );

        return applyConfiguration(
                current,
                definition
        );
    }

    @Transactional
    public MetricTrigger setEnabled(
            Long triggerId,
            boolean enabled) {

        MetricTrigger current = findForUpdate(triggerId);

        if (current.enabled() == enabled) {

            return current;
        }

        Definition definition = new Definition(

                current.deviceId(),
                current.interfaceId(),

                current.name(),
                current.description(),
                current.metricName(),

                current.comparisonOperator(),

                current.thresholdValue(),
                current.recoveryValue(),

                current.severity(),

                current.requiredSamples(),
                current.recoverySamples(),

                enabled
        );

        return applyConfiguration(
                current,
                definition
        );
    }

    private MetricTrigger applyConfiguration(
            MetricTrigger current,
            Definition definition) {

        boolean resetRequired =
                current.comparisonOperator()
                        != definition.comparisonOperator()

                        || current.thresholdValue().compareTo(
                        definition.thresholdValue()
                ) != 0

                        || current.recoveryValue().compareTo(
                        definition.recoveryValue()
                ) != 0

                        || current.requiredSamples()
                        != definition.requiredSamples()

                        || current.recoverySamples()
                        != definition.recoverySamples()

                        || current.enabled()
                        != definition.enabled();

        MetricTrigger updated =
                repository.updateConfiguration(
                        current.id(),
                        definition
                );

        if (resetRequired) {

            incidentService.resolveMetricIncident(
                    current.id()
            );

            return repository.resetEvaluation(
                    current.id()
            );
        }

        return updated;
    }

    private MetricTrigger findForUpdate(Long triggerId) {

        return repository.findByIdForUpdate(triggerId)
                .orElseThrow(() ->
                        new ResponseStatusException(
                                HttpStatus.NOT_FOUND,
                                "Trigger not found: " + triggerId
                        )
                );
    }

    private void validateThresholds(
            Definition definition) {

        int comparison =
                definition.recoveryValue().compareTo(
                        definition.thresholdValue()
                );

        if (definition.comparisonOperator()
                == TriggerOperator.GT
                && comparison > 0) {

            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Recovery threshold must not exceed problem threshold"
            );
        }

        if (definition.comparisonOperator()
                == TriggerOperator.LT
                && comparison < 0) {

            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Recovery threshold must not be below problem threshold"
            );
        }
    }

    private void validateTarget(Definition definition) {

        Boolean deviceExists =
                jdbcTemplate.queryForObject(
                        """
                        SELECT EXISTS (
                            SELECT 1
                            FROM devices
                            WHERE id = ?
                        )
                        """,
                        Boolean.class,
                        definition.deviceId()
                );

        if (!Boolean.TRUE.equals(deviceExists)) {

            throw new ResponseStatusException(
                    HttpStatus.NOT_FOUND,
                    "Device not found: "
                            + definition.deviceId()
            );
        }

        if (definition.metricName().startsWith("interface.")
                && definition.interfaceId() == null) {

            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Interface ID is required for interface metrics"
            );
        }

        if (definition.metricName().startsWith("system.")
                && definition.interfaceId() != null) {

            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "System metrics must not have an interface ID"
            );
        }

        if (definition.interfaceId() != null) {

            Boolean interfaceExists =
                    jdbcTemplate.queryForObject(
                            """
                            SELECT EXISTS (
                                SELECT 1
                                FROM network_interfaces
                                WHERE id = ?
                                  AND device_id = ?
                            )
                            """,
                            Boolean.class,
                            definition.interfaceId(),
                            definition.deviceId()
                    );

            if (!Boolean.TRUE.equals(interfaceExists)) {

                throw new ResponseStatusException(
                        HttpStatus.BAD_REQUEST,
                        "Interface does not belong to the device"
                );
            }
        }
    }

    private void validateImmutableTarget(
            MetricTrigger current,
            Definition definition) {

        if (!Objects.equals(
                current.deviceId(),
                definition.deviceId()
        )

                || !Objects.equals(
                current.interfaceId(),
                definition.interfaceId()
        )

                || !Objects.equals(
                current.metricName(),
                definition.metricName()
        )) {

            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Trigger target cannot be changed"
            );
        }
    }
}
