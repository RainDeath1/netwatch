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
        var roles = auth.getAuthorities().stream().map(a -> a.getAuthority())
                .filter(r -> r != null && r.startsWith("ROLE_")).map(r -> r.substring(5)).sorted().toList();
        boolean admin = roles.contains("ADMIN");
        if (!admin && !roles.contains("OPERATOR")) throw new ResponseStatusException(HttpStatus.FORBIDDEN);
        model.addAttribute("username",auth.getName());
        model.addAttribute("roles",String.join(", ",roles));
        model.addAttribute("isAdmin",admin);
        model.addAttribute("activePage","notifications");
        model.addAttribute("dispatcher",dispatcher);
        return "notifications";
    }
}
