
package com.netwatch.trigger.engine;

import com.netwatch.trigger.enums.TriggerOperator;
import com.netwatch.trigger.engine.TriggerEvaluator.State;
import com.netwatch.trigger.engine.TriggerEvaluator.Evaluation;
import com.netwatch.trigger.engine.TriggerEvaluator.Transition;

import org.junit.jupiter.api.Test;

import java.math.BigDecimal;

import static org.junit.jupiter.api.Assertions.*;

class TriggerEvaluatorTest {

    private final TriggerEvaluator evaluator =
            new TriggerEvaluator();

    @Test
    void shouldOpenAfterThreeBreaches() {

        Evaluation first = evaluate(
                State.normal(), 85
        );

        assertFalse(first.state().problem());
        assertEquals(1, first.state().breachCount());
        assertEquals(Transition.NONE, first.transition());

        Evaluation second = evaluate(
                first.state(), 90
        );

        assertFalse(second.state().problem());
        assertEquals(2, second.state().breachCount());

        Evaluation third = evaluate(
                second.state(), 95
        );

        assertTrue(third.state().problem());
        assertEquals(Transition.OPEN, third.transition());
    }

    @Test
    void shouldResetBreachCounter() {

        Evaluation first = evaluate(
                State.normal(), 90
        );

        Evaluation second = evaluate(
                first.state(), 80
        );

        assertFalse(second.state().problem());
        assertEquals(0, second.state().breachCount());
        assertEquals(Transition.NONE, second.transition());
    }

    @Test
    void shouldNotOpenDuplicateIncident() {

        State problem = new State(true, 0, 0);

        Evaluation result = evaluate(
                problem, 95
        );

        assertTrue(result.state().problem());
        assertEquals(Transition.NONE, result.transition());
    }

    @Test
    void shouldKeepProblemInsideHysteresisRange() {

        State problem = new State(true, 0, 0);

        Evaluation result = evaluate(
                problem, 75
        );

        assertTrue(result.state().problem());
        assertEquals(0, result.state().recoveryCount());
        assertEquals(Transition.NONE, result.transition());
    }

    @Test
    void shouldResolveAfterTwoRecoverySamples() {

        State problem = new State(true, 0, 0);

        Evaluation first = evaluate(problem, 65);

        assertTrue(first.state().problem());
        assertEquals(1, first.state().recoveryCount());

        Evaluation interrupted = evaluate(
                first.state(), 75
        );

        assertEquals(
                0,
                interrupted.state().recoveryCount()
        );

        Evaluation second = evaluate(
                interrupted.state(), 60
        );

        Evaluation third = evaluate(
                second.state(), 70
        );

        assertFalse(third.state().problem());
        assertEquals(
                Transition.RESOLVE,
                third.transition()
        );
    }

    @Test
    void shouldSupportLessThanOperator() {

        Evaluation first = evaluator.evaluate(
                TriggerOperator.LT,
                BigDecimal.valueOf(300),
                BigDecimal.valueOf(600),
                1,
                1,
                State.normal(),
                BigDecimal.valueOf(200)
        );

        assertTrue(first.state().problem());
        assertEquals(Transition.OPEN, first.transition());

        Evaluation recovered = evaluator.evaluate(
                TriggerOperator.LT,
                BigDecimal.valueOf(300),
                BigDecimal.valueOf(600),
                1,
                1,
                first.state(),
                BigDecimal.valueOf(600)
        );

        assertFalse(recovered.state().problem());
        assertEquals(
                Transition.RESOLVE,
                recovered.transition()
        );
    }

    @Test
    void shouldRejectInvalidConfiguration() {

        assertThrows(
                IllegalArgumentException.class,
                () -> evaluator.evaluate(
                        TriggerOperator.GT,
                        BigDecimal.valueOf(80),
                        BigDecimal.valueOf(90),
                        3,
                        2,
                        State.normal(),
                        BigDecimal.valueOf(95)
                )
        );

        assertThrows(
                IllegalArgumentException.class,
                () -> evaluator.evaluate(
                        TriggerOperator.LT,
                        BigDecimal.valueOf(300),
                        BigDecimal.valueOf(200),
                        3,
                        2,
                        State.normal(),
                        BigDecimal.valueOf(100)
                )
        );

        assertThrows(
                IllegalArgumentException.class,
                () -> evaluator.evaluate(
                        TriggerOperator.GT,
                        BigDecimal.valueOf(80),
                        BigDecimal.valueOf(70),
                        0,
                        2,
                        State.normal(),
                        BigDecimal.valueOf(95)
                )
        );
    }

    private Evaluation evaluate(
            State state,
            int value) {

        return evaluator.evaluate(
                TriggerOperator.GT,
                BigDecimal.valueOf(80),
                BigDecimal.valueOf(70),
                3,
                2,
                state,
                BigDecimal.valueOf(value)
        );
    }
}
