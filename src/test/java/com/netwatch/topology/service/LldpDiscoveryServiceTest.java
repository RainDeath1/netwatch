
package com.netwatch.topology.service;

import com.netwatch.probe.model.ProbeTarget;
import com.netwatch.topology.discovery.LldpTopologyDiscoveryService;
import com.netwatch.topology.discovery
        .LldpTopologyDiscoveryService.ConfirmedLink;
import com.netwatch.topology.repository.TopologyRepository;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.web.server.ResponseStatusException;

import java.io.IOException;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class LldpDiscoveryServiceTest {

    private TopologyRepository repository;
    private LldpTopologyDiscoveryService discovery;
    private LldpLinkPersistenceService persistence;
    private LldpDiscoveryService service;

    private ProbeTarget source;
    private ProbeTarget target;
    private ConfirmedLink link;

    @BeforeEach
    void setUp() throws IOException {

        repository = mock(TopologyRepository.class);

        discovery = mock(
                LldpTopologyDiscoveryService.class
        );

        persistence = mock(
                LldpLinkPersistenceService.class
        );

        service = new LldpDiscoveryService(
                repository,
                discovery,
                persistence
        );

        source = new ProbeTarget(
                "127.0.0.1", 1161, null, 5000, 7L
        );

        target = new ProbeTarget(
                "127.0.0.1", 1162, null, 5000, 8L
        );

        link = new ConfirmedLink(
                7L, 8L, 4L, 2L
        );

        when(repository.findLldpTarget(14L))
                .thenReturn(Optional.of(source));

        when(repository.findLldpTarget(15L))
                .thenReturn(Optional.of(target));

        when(discovery.discover(source, target))
                .thenReturn(List.of(link));
    }

    @Test
    void shouldDiscoverWithoutPersistence() {

        var result = service.discover(
                14L, 15L, "ETHERNET", false
        );

        assertEquals(1, result.confirmedCount());
        assertEquals(0, result.createdCount());

        assertFalse(result.persistenceEnabled());

        verifyNoInteractions(persistence);
    }

    @Test
    void shouldPersistConfirmedLinks() {

        when(persistence.persistAll(
                List.of(link), "FIBER"))
                .thenReturn(List.of(100L));

        var result = service.discover(
                14L, 15L, "FIBER", true
        );

        assertEquals(1, result.confirmedCount());
        assertEquals(1, result.createdCount());
        assertEquals(0, result.existingCount());

        assertEquals(
                List.of(100L),
                result.createdLinkIds()
        );

        assertTrue(result.persistenceEnabled());
    }

    @Test
    void shouldReportExistingLinks() {

        when(persistence.persistAll(
                List.of(link), "FIBER"))
                .thenReturn(List.of());

        var result = service.discover(
                14L, 15L, "FIBER", true
        );

        assertEquals(1, result.confirmedCount());
        assertEquals(0, result.createdCount());
        assertEquals(1, result.existingCount());
    }

    @Test
    void shouldRejectMissingSnmpCheck() {

        var exception = assertThrows(
                ResponseStatusException.class,
                () -> service.discover(
                        999L, 15L, "FIBER", true
                )
        );

        assertEquals(
                404,
                exception.getStatusCode().value()
        );

        verifyNoInteractions(discovery, persistence);
    }

    @Test
    void shouldRejectChecksOfSameDevice() {

        when(repository.findLldpTarget(15L))
                .thenReturn(Optional.of(source));

        var exception = assertThrows(
                ResponseStatusException.class,
                () -> service.discover(
                        14L, 15L, "FIBER", true
                )
        );

        assertEquals(
                400,
                exception.getStatusCode().value()
        );

        verifyNoInteractions(discovery, persistence);
    }

    @Test
    void shouldRejectInvalidLinkType() {

        var exception = assertThrows(
                ResponseStatusException.class,
                () -> service.discover(
                        14L, 15L, "INVALID", true
                )
        );

        assertEquals(
                400,
                exception.getStatusCode().value()
        );

        verifyNoInteractions(discovery, persistence);
    }

    @Test
    void shouldHandleSnmpFailure()
            throws IOException {

        when(discovery.discover(source, target))
                .thenThrow(
                        new IOException("SNMP timeout")
                );

        var exception = assertThrows(
                ResponseStatusException.class,
                () -> service.discover(
                        14L, 15L, "FIBER", true
                )
        );

        assertEquals(
                502,
                exception.getStatusCode().value()
        );

        verifyNoInteractions(persistence);
    }
}
