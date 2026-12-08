
package com.netwatch.snmp.service;

import com.netwatch.snmp.dto.SnmpProfileRequest;
import com.netwatch.snmp.model.SnmpProfile;
import com.netwatch.snmp.repository.SnmpProfileRepository;

import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

@Service
@Transactional(readOnly = true)
public class SnmpProfileService {

    private final SnmpProfileRepository repository;
    private final JdbcTemplate jdbcTemplate;

    public SnmpProfileService(
            SnmpProfileRepository repository,
            JdbcTemplate jdbcTemplate) {

        this.repository = repository;
        this.jdbcTemplate = jdbcTemplate;
    }

    public SnmpProfile findByDeviceId(Long deviceId) {

        ensureDeviceExists(deviceId);

        return repository.findByDeviceId(deviceId)
                .orElseThrow(() ->
                        new ResponseStatusException(
                                HttpStatus.NOT_FOUND,
                                "SNMP profile not found"
                        )
                );
    }

    @Transactional
    public SnmpProfile save(
            Long deviceId,
            SnmpProfileRequest request) {

        ensureDeviceExists(deviceId);

        return repository.save(
                deviceId,
                request.version(),
                request.credentialKey(),
                request.enabled()
        );
    }

    @Transactional
    public void delete(Long deviceId) {

        ensureDeviceExists(deviceId);

        if (!repository.deleteByDeviceId(deviceId)) {

            throw new ResponseStatusException(
                    HttpStatus.NOT_FOUND,
                    "SNMP profile not found"
            );
        }
    }

    private void ensureDeviceExists(Long deviceId) {

        Boolean exists = jdbcTemplate.queryForObject(
                """
                SELECT EXISTS (
                    SELECT 1
                    FROM devices
                    WHERE id = ?
                )
                """,
                Boolean.class,
                deviceId
        );

        if (!Boolean.TRUE.equals(exists)) {

            throw new ResponseStatusException(
                    HttpStatus.NOT_FOUND,
                    "Device not found with id: " + deviceId
            );
        }
    }
}
