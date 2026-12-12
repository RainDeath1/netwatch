
package com.netwatch.trigger.enums;

import java.math.BigDecimal;

public enum TriggerOperator {

    GT,
    LT;

    public boolean isBreached(
            BigDecimal value,
            BigDecimal threshold) {

        return switch (this) {

            case GT ->
                    value.compareTo(threshold) > 0;

            case LT ->
                    value.compareTo(threshold) < 0;
        };
    }

    public boolean isRecovered(
            BigDecimal value,
            BigDecimal recoveryThreshold) {

        return switch (this) {

            case GT ->
                    value.compareTo(recoveryThreshold) <= 0;

            case LT ->
                    value.compareTo(recoveryThreshold) >= 0;
        };
    }
}
