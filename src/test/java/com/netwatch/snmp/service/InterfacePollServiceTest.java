package com.netwatch.snmp.service;

import com.netwatch.trigger.engine.TriggerEvaluator;
import com.netwatch.trigger.enums.TriggerOperator;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.math.BigDecimal;

import static com.netwatch.snmp.service.InterfacePollService.*;
import static org.junit.jupiter.api.Assertions.assertEquals;

class InterfacePollServiceTest {
    @ParameterizedTest
    @CsvSource({
        "UP,UP,1,1,0", "UP,DOWN,1,2,1", "UP,TESTING,1,3,0.5",
        "UP,UNKNOWN,1,4,0.5", "UP,DORMANT,1,5,0.5",
        "UP,NOT_PRESENT,1,6,1", "UP,LOWER_LAYER_DOWN,1,7,1",
        "DOWN,DOWN,2,2,0.5", "TESTING,DOWN,3,2,0.5", "UNKNOWN,DOWN,0,2,0.5"
    })
    void mapsPoll(String admin, String oper, int a, int o, BigDecimal expected) {
        assertEquals(a, adminCode(admin));
        assertEquals(o, operCode(oper));
        assertEquals(expected, linkDown(admin, oper));
    }

    @Test
    void neutralInterruptsBothCounters() {
        var state = TriggerEvaluator.State.normal();
        var evaluator = new TriggerEvaluator();
        String[] sequence = {"DOWN", "UNKNOWN", "DOWN", "DOWN", "UP", "DORMANT", "UP", "UP"};
        for (int i = 0; i < sequence.length; i++) {
            var result = evaluator.evaluate(TriggerOperator.GT, new BigDecimal("0.5"),
                    BigDecimal.ZERO, 2, 2, state, linkDown("UP", sequence[i]));
            assertEquals(i == 3 ? "OPEN" : i == 7 ? "RESOLVE" : "NONE",
                    result.transition().name());
            state = result.state();
        }
    }
}
