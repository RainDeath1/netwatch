package com.netwatch.probe;

import com.netwatch.probe.protocol.snmp.SnmpProbe;
import com.netwatch.probe.security.ProbeTargetPolicy;
import com.netwatch.snmp.enums.SnmpVersion;
import com.netwatch.snmp.model.SnmpCredentials;
import com.netwatch.snmp.model.SnmpProfile;
import com.netwatch.snmp.repository.SnmpProfileRepository;
import com.netwatch.snmp.security.SnmpCredentialsResolver;
import java.time.Instant;
import java.util.Optional;
import static org.mockito.Mockito.*;

final class SnmpTestProfiles {
    private SnmpTestProfiles() {}

    static SnmpProbe v2(String community) {
        return create(new ProbeTargetPolicy("127.0.0.1/32"),
                new SnmpCredentials(SnmpVersion.V2C, community, null, null, null));
    }

    static SnmpProbe v3(ProbeTargetPolicy policy, String community,
                        String username, String auth, String privacy) {
        return create(policy, new SnmpCredentials(SnmpVersion.V3, community, username, auth, privacy));
    }

    private static SnmpProbe create(ProbeTargetPolicy policy, SnmpCredentials credentials) {
        var repository = mock(SnmpProfileRepository.class);
        var resolver = mock(SnmpCredentialsResolver.class);
        var profile = new SnmpProfile(1L, 1L, credentials.version(), "TEST", true,
                Instant.EPOCH, Instant.EPOCH);
        when(repository.findByDeviceId(1L)).thenReturn(Optional.of(profile));
        when(resolver.resolve(profile)).thenReturn(Optional.of(credentials));
        return new SnmpProbe(policy, repository, resolver);
    }
}
