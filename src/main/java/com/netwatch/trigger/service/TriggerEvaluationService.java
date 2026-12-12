
package com.netwatch.trigger.service;

import com.netwatch.incident.service.IncidentService;

import com.netwatch.trigger.engine.TriggerEvaluator;
import com.netwatch.trigger.engine.TriggerEvaluator.State;
import com.netwatch.trigger.engine.TriggerEvaluator.Evaluation;

import com.netwatch.trigger.entity.MetricTrigger;
import com.netwatch.trigger.enums.TriggerState;

import com.netwatch.trigger.repository.TriggerRepository;
import com.netwatch.trigger.repository.TriggerRepository.MetricSample;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

@Service
public class TriggerEvaluationService {

    private static final int BATCH_SIZE = 100;

    private final TriggerRepository repository;

    private final TriggerEvaluator evaluator;

    private final IncidentService incidentService;

    public TriggerEvaluationService(
            TriggerRepository repository,
            TriggerEvaluator evaluator,
            IncidentService incidentService) {

        this.repository = repository;
        this.evaluator = evaluator;
        this.incidentService = incidentService;
    }

    @Transactional
    public EvaluationResult evaluate(Long triggerId) {

        MetricTrigger trigger =
                repository.findByIdForUpdate(triggerId)
                        .orElse(null);

        if (trigger == null
                || !trigger.enabled()
                || !repository.isDeviceEnabled(
                trigger.deviceId()
        )) {

            return new EvaluationResult(
                    triggerId,
                    0,
                    0,
                    0
            );
        }

        List<MetricSample> samples =
                repository.findNewSamples(
                        trigger,
                        BATCH_SIZE
                );

        if (samples.isEmpty()) {

            return new EvaluationResult(
                    triggerId,
                    0,
                    0,
                    0
            );
        }

        State state = new State(
                trigger.state() == TriggerState.PROBLEM,
                trigger.breachCount(),
                trigger.recoveryCount()
        );

        int opened = 0;
        int resolved = 0;

        for (MetricSample sample : samples) {

            Evaluation evaluation = evaluator.evaluate(

                    trigger.comparisonOperator(),

                    trigger.thresholdValue(),
                    trigger.recoveryValue(),

                    trigger.requiredSamples(),
                    trigger.recoverySamples(),

                    state,
                    sample.value()
            );

            switch (evaluation.transition()) {

                case OPEN -> {

                    boolean created =
                            incidentService.openMetricIncident(
                                    triggerId,
                                    sample.value()
                            );

                    if (!created) {

                        throw new IllegalStateException(
                                "Unable to open trigger incident"
                        );
                    }

                    opened++;
                }

                case RESOLVE -> {

                    boolean closed =
                            incidentService.resolveMetricIncident(
                                    triggerId
                            );

                    if (!closed) {

                        throw new IllegalStateException(
                                "Unable to resolve trigger incident"
                        );
                    }

                    resolved++;
                }

                case NONE -> {
                }
            }

            state = evaluation.state();
        }

        MetricSample lastSample = samples.getLast();

        repository.saveEvaluation(
                triggerId,

                state.problem()
                        ? TriggerState.PROBLEM
                        : TriggerState.NORMAL,

                state.breachCount(),

                state.recoveryCount(),

                lastSample
        );

        return new EvaluationResult(
                triggerId,
                samples.size(),
                opened,
                resolved
        );
    }

    public record EvaluationResult(
            Long triggerId,
            int processedSamples,
            int openedIncidents,
            int resolvedIncidents
    ) {
    }
}
