package com.netwatch.topology.service;

import com.netwatch.probe.model.ProbeTarget;
import com.netwatch.snmp.client.SnmpQueryClient.ConfigurationException;
import com.netwatch.snmp.client.SnmpQueryClient.OidUnavailableException;
import com.netwatch.snmp.client.SnmpQueryClient.TargetNotAllowedException;
import com.netwatch.topology.discovery.LldpTopologyDiscoveryService;
import com.netwatch.topology.repository.TopologyRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.web.server.ResponseStatusException;

import java.io.IOException;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class LldpDiscoveryErrorHandlingTest {

    private final TopologyRepository repository = mock(TopologyRepository.class);
    private final LldpTopologyDiscoveryService discovery = mock(LldpTopologyDiscoveryService.class);
    private final LldpLinkPersistenceService persistence = mock(LldpLinkPersistenceService.class);
    private final ProbeTarget source = mock(ProbeTarget.class);
    private final ProbeTarget target = mock(ProbeTarget.class);
    private final LldpDiscoveryService service = new LldpDiscoveryService(repository, discovery, persistence);

    @BeforeEach
    void setUp() {
        when(source.deviceId()).thenReturn(7L);
        when(target.deviceId()).thenReturn(8L);
        when(repository.findLldpTarget(14L)).thenReturn(Optional.of(source));
        when(repository.findLldpTarget(15L)).thenReturn(Optional.of(target));
    }

    @Test
    void rejectsForbiddenTarget() throws IOException {
        assertFailure(new TargetNotAllowedException(), 403, "target is not allowed");
    }

    @Test
    void rejectsMissingCredentials() throws IOException {
        assertFailure(new ConfigurationException("SNMP credentials are not configured"),
                409, "profile or credentials");
    }

    @Test
    void rejectsDisabledProfile() throws IOException {
        assertFailure(new ConfigurationException("SNMP profile is disabled"),
                409, "profile or credentials");
    }

    @Test
    void reportsMissingLldpOidWithoutPretendingSuccess() throws IOException {
        assertFailure(new OidUnavailableException("1.0.8802.1.1.2.1.3.2.0"),
                422, "Required LLDP data is unavailable");
    }

    @Test
    void reportsInvalidParameters() throws IOException {
        assertFailure(new IllegalArgumentException("Invalid SNMP port"),
                400, "Invalid SNMP target");
    }

    @Test
    void stillReportsTransportFailure() throws IOException {
        assertFailure(new IOException("SNMP request timed out"), 502, "LLDP discovery failed");
    }

    @Test
    void acceptsSuccessfulDiscoveryWithNoConfirmedLinks() throws IOException {
        when(discovery.discover(source, target)).thenReturn(List.of());
        var result = service.discover(14L, 15L, "ETHERNET", false);
        assertEquals(0, result.confirmedCount());
        assertEquals(0, result.createdCount());
        assertTrue(result.confirmedLinks().isEmpty());
        verifyNoInteractions(persistence);
    }

    private void assertFailure(Exception failure, int expectedStatus, String expectedReason)
            throws IOException {
        when(discovery.discover(source, target)).thenThrow(failure);
        var error = assertThrows(ResponseStatusException.class,
                () -> service.discover(14L, 15L, "ETHERNET", true));
        assertEquals(expectedStatus, error.getStatusCode().value());
        assertNotNull(error.getReason());
        assertTrue(error.getReason().contains(expectedReason));
        verifyNoInteractions(persistence);
    }
}
