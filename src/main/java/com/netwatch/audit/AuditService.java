package com.netwatch.audit;

import com.netwatch.audit.AuditRepository.Event;
import org.springframework.stereotype.Service;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;
import java.time.Instant;
import java.util.List;
import java.util.Set;

@Service
public class AuditService {
    private final AuditRepository repository;

    public AuditService(AuditRepository repository) {
        this.repository = repository;
    }

    public record Page(List<Event> items, int page, boolean hasNext) {}

    public Page list(String username, String category, String result, Instant from, Instant to, int page, int size) {
        if (size < 1 || size > 100 || page < 0 || page > 1_000_000 || username.length() > 100
                || !Set.of("","AUTH","USER","DEVICE","CHECK","TRIGGER","MAP","LINK","NOTIFICATION","AUDIT").contains(category)
                || !Set.of("","SUCCESS","DENIED","FAILURE").contains(result)
                || (from != null && to != null && !from.isBefore(to)))
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,"Invalid audit filters");
        var events = repository.search(username, category, result, from, to, page, size);
        return new Page(events.subList(0, Math.min(events.size(), size)), page, events.size() > size);
    }
}
