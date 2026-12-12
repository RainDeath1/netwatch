
package com.netwatch.snmp.repository;

import com.netwatch.snmp.entity.Metric;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;
import org.springframework.data.domain.Pageable;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

@Repository
public interface MetricRepository
        extends JpaRepository<Metric, Long> {

    Optional<Metric>
    findFirstByDeviceIdAndInterfaceIdAndMetricNameOrderByCollectedAtDescIdDesc(
            Long deviceId,
            Long interfaceId,
            String metricName
    );

    List<Metric>
    findAllByInterfaceIdAndMetricNameAndCollectedAtBetweenOrderByCollectedAtAsc(
            Long interfaceId,
            String metricName,
            Instant from,
            Instant to
    );

    long countByDeviceId(Long deviceId);

    long countByInterfaceId(Long interfaceId);

    List<Metric>
    findAllByDeviceIdAndInterfaceIdOrderByCollectedAtDescIdDesc(
            Long deviceId,
            Long interfaceId,
            Pageable pageable
    );

    List<Metric>
    findAllByDeviceIdAndInterfaceIdIsNullOrderByCollectedAtDescIdDesc(
            Long deviceId,
            Pageable pageable
    );
}
