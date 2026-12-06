
package com.netwatch.probe.protocol;

import com.netwatch.monitoring.enums.CheckType;
import com.netwatch.probe.model.ProbeResult;
import com.netwatch.probe.model.ProbeTarget;

public interface Probe {

    CheckType type();

    ProbeResult execute(ProbeTarget target);
}
