
package com.netwatch.topology.service;

import com.netwatch.topology.engine.RcaEngine;
import com.netwatch.topology.engine.RcaEngine.CorrelationGroup;
import com.netwatch.topology.repository.TopologyRepository;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.time.Duration;
import java.time.Instant;
import java.util.List;

@Service
public class RcaService {

    private final TopologyRepository repository;
    private final RcaEngine engine;

    public RcaService(
            TopologyRepository repository,
            RcaEngine engine) {

        this.repository = repository;
        this.engine = engine;
    }

    @Transactional(
            readOnly = true,
            isolation = Isolation.REPEATABLE_READ
    )
    public AnalysisResponse analyze(long windowSeconds) {

        if (windowSeconds < 1 || windowSeconds > 3600) {

            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Correlation window must be between 1 and 3600 seconds"
            );
        }

        var failures = repository.findRcaFailures();

        var connections = repository.findRcaConnections();

        List<CorrelationGroup> groups = engine.analyze(
                failures,
                connections,
                Duration.ofSeconds(windowSeconds)
        );

        long correlatedCount = groups.stream()
                .filter(CorrelationGroup::correlated)
                .count();

        return new AnalysisResponse(
                Instant.now(),
                windowSeconds,
                failures.size(),
                groups.size(),
                correlatedCount,
                groups
        );
    }

    public record AnalysisResponse(
            Instant analyzedAt,
            long windowSeconds,
            int incidentCount,
            int groupCount,
            long correlatedGroupCount,
            List<CorrelationGroup> groups
    ) { }
}
