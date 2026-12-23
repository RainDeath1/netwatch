package com.netwatch.web.controller;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

@Controller
public class NotificationsPageController {
    @GetMapping("/notifications")
    public String notifications(Authentication auth, Model model,
            @Value("${netwatch.notification.scheduler.enabled:false}") boolean dispatcher) {
        if (auth == null || !auth.isAuthenticated()) throw new ResponseStatusException(HttpStatus.FORBIDDEN);
        if (auth.getAuthorities().stream().noneMatch(a ->
                "ROLE_ADMIN".equals(a.getAuthority()) || "ROLE_OPERATOR".equals(a.getAuthority()))) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN);
        }
        model.addAttribute("activePage","notifications");
        model.addAttribute("dispatcher",dispatcher);
        return "notifications";
    }
}
