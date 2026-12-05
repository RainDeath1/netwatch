
package com.netwatch.device;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.stereotype.Repository;

import java.util.List;

@Repository
public interface DeviceRepository extends
        JpaRepository<Device, Long>,
        JpaSpecificationExecutor<Device> {

    List<Device> findByEnabledTrue();

    List<Device> findByDeviceType(DeviceType deviceType);

    boolean existsByHost(String host);

    List<Device> findByNameContainingIgnoreCase(String name);
}
