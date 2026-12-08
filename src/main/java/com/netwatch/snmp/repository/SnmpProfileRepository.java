
package com.netwatch.snmp.repository;

import com.netwatch.snmp.enums.SnmpVersion;
import com.netwatch.snmp.model.SnmpProfile;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.stereotype.Repository;

import java.time.OffsetDateTime;
import java.util.Optional;

@Repository
public class SnmpProfileRepository {

    private final JdbcTemplate jdbcTemplate;

    public SnmpProfileRepository(
            JdbcTemplate jdbcTemplate) {

        this.jdbcTemplate = jdbcTemplate;
    }

    private static final RowMapper<SnmpProfile> ROW_MAPPER =
            (rs, rowNum) -> new SnmpProfile(

                    rs.getLong("id"),
                    rs.getLong("device_id"),

                    SnmpVersion.valueOf(
                            rs.getString("version")
                    ),

                    rs.getString("credential_key"),
                    rs.getBoolean("enabled"),

                    rs.getObject(
                            "created_at",
                            OffsetDateTime.class
                    ).toInstant(),

                    rs.getObject(
                            "updated_at",
                            OffsetDateTime.class
                    ).toInstant()
            );

    public Optional<SnmpProfile> findByDeviceId(
            Long deviceId) {

        return jdbcTemplate.query(
                """
                SELECT *
                FROM snmp_profiles
                WHERE device_id = ?
                """,
                ROW_MAPPER,
                deviceId
        ).stream().findFirst();
    }

    public SnmpProfile save(
            Long deviceId,
            SnmpVersion version,
            String credentialKey,
            boolean enabled) {

        return jdbcTemplate.queryForObject(
                """
                INSERT INTO snmp_profiles (
                    device_id,
                    version,
                    credential_key,
                    enabled
                )
                VALUES (?, ?, ?, ?)

                ON CONFLICT (device_id)
                DO UPDATE SET
                    version = EXCLUDED.version,
                    credential_key = EXCLUDED.credential_key,
                    enabled = EXCLUDED.enabled,
                    updated_at = clock_timestamp()

                RETURNING *
                """,
                ROW_MAPPER,
                deviceId,
                version.name(),
                credentialKey,
                enabled
        );
    }

    public boolean deleteByDeviceId(Long deviceId) {

        return jdbcTemplate.update(
                """
                DELETE FROM snmp_profiles
                WHERE device_id = ?
                """,
                deviceId
        ) > 0;
    }
}
