
package com.netwatch.snmp.repository;

import com.netwatch.snmp.entity.NetworkInterface;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

@Repository
public interface NetworkInterfaceRepository
        extends JpaRepository<NetworkInterface, Long> {

    List<NetworkInterface>
    findAllByDeviceIdOrderByInterfaceIndexAsc(
            Long deviceId
    );

    Optional<NetworkInterface>
    findByDeviceIdAndInterfaceIndex(
            Long deviceId,
            Integer interfaceIndex
    );

    long countByDeviceId(Long deviceId);

    @Modifying(
            clearAutomatically = true,
            flushAutomatically = true
    )
    @Query(value = """
            INSERT INTO network_interfaces (
                device_id,
                interface_index,
                name,
                description,
                mac_address,
                speed_bps,
                admin_status,
                oper_status,
                last_polled_at
            )
            VALUES (
                :deviceId,
                :interfaceIndex,
                :name,
                :description,
                :macAddress,
                :speedBps,
                :adminStatus,
                :operStatus,
                CURRENT_TIMESTAMP
            )
            ON CONFLICT (device_id, interface_index)
            DO UPDATE SET
                name = EXCLUDED.name,
                description = EXCLUDED.description,
                mac_address = EXCLUDED.mac_address,
                speed_bps = EXCLUDED.speed_bps,
                admin_status = EXCLUDED.admin_status,
                oper_status = EXCLUDED.oper_status,
                last_polled_at = CURRENT_TIMESTAMP
            """, nativeQuery = true)
    int upsert(
            @Param("deviceId") Long deviceId,
            @Param("interfaceIndex") Integer interfaceIndex,
            @Param("name") String name,
            @Param("description") String description,
            @Param("macAddress") String macAddress,
            @Param("speedBps") Long speedBps,
            @Param("adminStatus") String adminStatus,
            @Param("operStatus") String operStatus
    );
}
