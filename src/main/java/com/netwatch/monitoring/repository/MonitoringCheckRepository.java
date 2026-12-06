
package com.netwatch.monitoring.repository;

import com.netwatch.monitoring.entity.MonitoringCheck;
import com.netwatch.monitoring.enums.CheckStatus;
import com.netwatch.monitoring.enums.CheckType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;

import java.util.List;

public interface MonitoringCheckRepository
        extends JpaRepository<MonitoringCheck, Long>,
        JpaSpecificationExecutor<MonitoringCheck> {

    List<MonitoringCheck> findByDevice_Id(Long deviceId);

    List<MonitoringCheck> findByEnabledTrue();

    List<MonitoringCheck> findByCheckType(CheckType checkType);

    List<MonitoringCheck> findByStatus(CheckStatus status);

    List<MonitoringCheck> findByEnabledTrueAndDevice_EnabledTrue();
}
