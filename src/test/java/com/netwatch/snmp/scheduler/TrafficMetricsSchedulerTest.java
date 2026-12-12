
package com.netwatch.snmp.scheduler;

import com.netwatch.snmp.metrics.SnmpTrafficCollector;
import com.netwatch.snmp.scheduler.TrafficMetricsScheduler;
import com.netwatch.snmp.service.SnmpTargetService;
import com.netwatch.snmp.service.SnmpTargetService.ScheduledTarget;
import com.netwatch.snmp.service.TrafficCollectionService;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

import java.time.Instant;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class TrafficMetricsSchedulerTest {

    private SnmpTargetService targetService;

    private TrafficCollectionService collectionService;

    private TrafficMetricsScheduler scheduler;

    @BeforeEach
    void setUp() {

        targetService = mock(SnmpTargetService.class);

        collectionService =
                mock(TrafficCollectionService.class);

        scheduler = new TrafficMetricsScheduler(
                targetService,
                collectionService
        );
    }

    @AfterEach
    void tearDown() {

        scheduler.shutdown();
    }

    @Test
    void shouldCollectMetricsFromAllDevices() {

        when(targetService.findScheduledTargets())
                .thenReturn(
                        List.of(
                                new ScheduledTarget(7L, 14L),
                                new ScheduledTarget(8L, 15L)
                        )
                );

        when(collectionService.collect(7L, 14L))
                .thenReturn(result(7L));

        when(collectionService.collect(8L, 15L))
                .thenReturn(result(8L));

        scheduler.tick();

        verify(collectionService, timeout(5000))
                .collect(7L, 14L);

        verify(collectionService, timeout(5000))
                .collect(8L, 15L);
    }

    @Test
    void shouldContinueAfterDeviceFailure() {

        when(targetService.findScheduledTargets())
                .thenReturn(
                        List.of(
                                new ScheduledTarget(7L, 14L),
                                new ScheduledTarget(8L, 15L)
                        )
                );

        when(collectionService.collect(7L, 14L))
                .thenThrow(
                        new ResponseStatusException(
                                HttpStatus.BAD_GATEWAY,
                                "SNMP traffic collection failed"
                        )
                );

        when(collectionService.collect(8L, 15L))
                .thenReturn(result(8L));

        scheduler.tick();

        verify(collectionService, timeout(5000))
                .collect(7L, 14L);

        verify(collectionService, timeout(5000))
                .collect(8L, 15L);
    }

    @Test
    void shouldPreventOverlappingCollectionCycles()
            throws Exception {

        CountDownLatch started =
                new CountDownLatch(1);

        CountDownLatch release =
                new CountDownLatch(1);

        when(targetService.findScheduledTargets())
                .thenReturn(
                        List.of(
                                new ScheduledTarget(7L, 14L)
                        )
                );

        when(collectionService.collect(7L, 14L))
                .thenAnswer(invocation -> {

                    started.countDown();

                    if (!release.await(
                            5,
                            TimeUnit.SECONDS)) {

                        throw new IllegalStateException(
                                "Test collection timed out"
                        );
                    }

                    return result(7L);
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
                    .findScheduledTargets();

        } finally {

            release.countDown();
        }

        verify(targetService, after(300).times(1))
                .findScheduledTargets();

        verify(collectionService, times(1))
                .collect(7L, 14L);
    }

    @Test
    void shouldNotCollectAfterShutdown() {

        scheduler.shutdown();

        scheduler.tick();

        verifyNoInteractions(targetService);
        verifyNoInteractions(collectionService);
    }

    private SnmpTrafficCollector.CollectionResult result(
            Long deviceId) {

        return new SnmpTrafficCollector.CollectionResult(
                deviceId,
                2,
                12,
                Instant.now()
        );
    }
}
