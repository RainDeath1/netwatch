
package com.netwatch.snmp.scheduler;

import com.netwatch.snmp.scheduler.InterfaceDiscoveryScheduler;
import com.netwatch.snmp.service.InterfaceDiscoveryService;
import com.netwatch.snmp.service.InterfaceDiscoveryService.DiscoveryResult;
import com.netwatch.snmp.service.SnmpTargetService;
import com.netwatch.snmp.service.SnmpTargetService.ScheduledTarget;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class InterfaceDiscoverySchedulerTest {

    private SnmpTargetService targetService;

    private InterfaceDiscoveryService discoveryService;

    private InterfaceDiscoveryScheduler scheduler;

    @BeforeEach
    void setUp() {

        targetService =
                mock(SnmpTargetService.class);

        discoveryService =
                mock(InterfaceDiscoveryService.class);

        scheduler = new InterfaceDiscoveryScheduler(
                targetService,
                discoveryService
        );
    }

    @AfterEach
    void tearDown() {

        scheduler.shutdown();
    }

    @Test
    void shouldDiscoverInterfacesOnAllDevices() {

        when(targetService.findDiscoveryTargets())
                .thenReturn(
                        List.of(
                                new ScheduledTarget(7L, 14L),
                                new ScheduledTarget(8L, 15L)
                        )
                );

        when(discoveryService.discover(7L, 14L))
                .thenReturn(result(7L, 14L));

        when(discoveryService.discover(8L, 15L))
                .thenReturn(result(8L, 15L));

        scheduler.tick();

        verify(discoveryService, timeout(5000))
                .discover(7L, 14L);

        verify(discoveryService, timeout(5000))
                .discover(8L, 15L);
    }

    @Test
    void shouldContinueAfterDeviceFailure() {

        when(targetService.findDiscoveryTargets())
                .thenReturn(
                        List.of(
                                new ScheduledTarget(7L, 14L),
                                new ScheduledTarget(8L, 15L)
                        )
                );

        when(discoveryService.discover(7L, 14L))
                .thenThrow(
                        new ResponseStatusException(
                                HttpStatus.BAD_GATEWAY,
                                "SNMP interface discovery failed"
                        )
                );

        when(discoveryService.discover(8L, 15L))
                .thenReturn(result(8L, 15L));

        scheduler.tick();

        verify(discoveryService, timeout(5000))
                .discover(7L, 14L);

        verify(discoveryService, timeout(5000))
                .discover(8L, 15L);
    }

    @Test
    void shouldPreventOverlappingDiscoveryCycles()
            throws Exception {

        CountDownLatch started =
                new CountDownLatch(1);

        CountDownLatch release =
                new CountDownLatch(1);

        when(targetService.findDiscoveryTargets())
                .thenReturn(
                        List.of(
                                new ScheduledTarget(7L, 14L)
                        )
                );

        when(discoveryService.discover(7L, 14L))
                .thenAnswer(invocation -> {

                    started.countDown();

                    if (!release.await(
                            5,
                            TimeUnit.SECONDS)) {

                        throw new IllegalStateException(
                                "Test discovery timed out"
                        );
                    }

                    return result(7L, 14L);
                });

        scheduler.tick();

        try {

            assertTrue(
                    started.await(
                            5,
                            TimeUnit.SECONDS
                    )
            );

            scheduler.tick();
            scheduler.tick();

            verify(targetService, times(1))
                    .findDiscoveryTargets();

        } finally {

            release.countDown();
        }

        verify(targetService, after(300).times(1))
                .findDiscoveryTargets();

        verify(discoveryService, times(1))
                .discover(7L, 14L);
    }

    @Test
    void shouldNotDiscoverAfterShutdown() {

        scheduler.shutdown();

        scheduler.tick();

        verifyNoInteractions(targetService);
        verifyNoInteractions(discoveryService);
    }

    private DiscoveryResult result(
            Long deviceId,
            Long checkId) {

        return new DiscoveryResult(
                deviceId,
                checkId,
                2,
                2
        );
    }
}
