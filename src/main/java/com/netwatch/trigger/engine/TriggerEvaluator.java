
package com.netwatch.trigger.engine;

import com.netwatch.trigger.enums.TriggerOperator;

import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.util.Objects;

@Component
public class TriggerEvaluator {

    public Evaluation evaluate(
            TriggerOperator operator,
            BigDecimal threshold,
            BigDecimal recoveryThreshold,
            int requiredSamples,
            int recoverySamples,
            State currentState,
            BigDecimal value) {

        Objects.requireNonNull(operator);
        Objects.requireNonNull(threshold);
        Objects.requireNonNull(recoveryThreshold);
        Objects.requireNonNull(currentState);
        Objects.requireNonNull(value);

        if (requiredSamples < 1
                || requiredSamples > 1000
                || recoverySamples < 1
                || recoverySamples > 1000) {

            throw new IllegalArgumentException(
                    "Invalid sample threshold"
            );
        }

        validateThresholds(
                operator,
                threshold,
                recoveryThreshold
        );

        if (currentState.problem()) {

            return evaluateRecovery(
                    operator,
                    recoveryThreshold,
                    recoverySamples,
                    currentState,
                    value
            );
        }

        return evaluateProblem(
                operator,
                threshold,
                requiredSamples,
                currentState,
                value
        );
    }

    private Evaluation evaluateProblem(
            TriggerOperator operator,
            BigDecimal threshold,
            int requiredSamples,
            State currentState,
            BigDecimal value) {

        if (!operator.isBreached(value, threshold)) {

            return new Evaluation(
                    State.normal(),
                    Transition.NONE
            );
        }

        int count = currentState.breachCount() + 1;

        if (count >= requiredSamples) {

            return new Evaluation(
                    new State(true, 0, 0),
                    Transition.OPEN
            );
        }

        return new Evaluation(
                new State(false, count, 0),
                Transition.NONE
        );
    }

    private Evaluation evaluateRecovery(
            TriggerOperator operator,
            BigDecimal recoveryThreshold,
            int recoverySamples,
            State currentState,
            BigDecimal value) {

        if (!operator.isRecovered(
                value,
                recoveryThreshold)) {

            return new Evaluation(
                    new State(true, 0, 0),
                    Transition.NONE
            );
        }

        int count = currentState.recoveryCount() + 1;

        if (count >= recoverySamples) {

            return new Evaluation(
                    State.normal(),
                    Transition.RESOLVE
            );
        }

        return new Evaluation(
                new State(true, 0, count),
                Transition.NONE
        );
    }

    private void validateThresholds(
            TriggerOperator operator,
            BigDecimal threshold,
            BigDecimal recoveryThreshold) {

        if (operator == TriggerOperator.GT
                && recoveryThreshold.compareTo(threshold) > 0) {

            throw new IllegalArgumentException(
                    "Recovery threshold exceeds problem threshold"
            );
        }

        if (operator == TriggerOperator.LT
                && recoveryThreshold.compareTo(threshold) < 0) {

            throw new IllegalArgumentException(
                    "Recovery threshold is below problem threshold"
            );
        }
    }

    public enum Transition {

        NONE,
        OPEN,
        RESOLVE
    }

    public record State(
            boolean problem,
            int breachCount,
            int recoveryCount
    ) {

        public static State normal() {

            return new State(false, 0, 0);
        }
    }

    public record Evaluation(
            State state,
            Transition transition
    ) {
    }
}
