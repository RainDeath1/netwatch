package com.netwatch.audit;

import com.netwatch.audit.AuditService.Page;
import java.time.Instant;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

@Controller
public class AuditController {
    private final AuditService service;

    public AuditController(AuditService service) {
        this.service = service;
    }

    private void requireAdmin(Authentication auth) {
        if (auth == null || !auth.isAuthenticated() || auth.getAuthorities().stream()
                .noneMatch(a -> "ROLE_ADMIN".equals(a.getAuthority())))
            throw new ResponseStatusException(HttpStatus.FORBIDDEN);
    }

    @GetMapping("/audit")
    public String page(Authentication auth, Model model) {
        requireAdmin(auth);
        model.addAttribute("activePage","audit");
        return "audit";
    }

    @GetMapping("/api/audit")
    @ResponseBody
    public Page list(Authentication auth,
            @RequestParam(defaultValue="") String username,
            @RequestParam(defaultValue="") String category,
            @RequestParam(defaultValue="") String result,
            @RequestParam(required=false) Instant from,
            @RequestParam(required=false) Instant to,
            @RequestParam(defaultValue="0") int page,
            @RequestParam(defaultValue="25") int size) {
        requireAdmin(auth);
        return service.list(username, category, result, from, to, page, size);
    }
}
