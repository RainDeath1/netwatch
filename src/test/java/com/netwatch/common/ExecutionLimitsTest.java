package com.netwatch.common;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class ExecutionLimitsTest {
    @Test
    void rejectsUnsafeSettings() {
        assertThrows(IllegalArgumentException.class, () -> new ExecutionLimits(1001, 120, 120, 3));
        assertThrows(IllegalArgumentException.class, () -> new ExecutionLimits(1, 0, 120, 3));
        assertThrows(IllegalArgumentException.class, () -> new ExecutionLimits(1, 120, 0, 3));
        assertThrows(IllegalArgumentException.class, () -> new ExecutionLimits(1, 120, 120, 0));
    }
}
