package com.netwatch.web.controller;

import com.netwatch.audit.AuditController;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.ControllerAdvice;
import org.springframework.web.bind.annotation.ModelAttribute;

@ControllerAdvice(assignableTypes = {
        DashboardController.class, AlertPageController.class, CheckPageController.class,
        DevicePageController.class, MetricsPageController.class, NotificationsPageController.class,
        ReportsPageController.class, SlaPageController.class, TopologyPageController.class,
        UsersPageController.class, AuditController.class
})
public class PageModelAdvice {
    @ModelAttribute
    public void populate(Authentication authentication, Model model) {
        if (authentication == null || !authentication.isAuthenticated()) return;
        var roles = authentication.getAuthorities().stream()
                .map(GrantedAuthority::getAuthority)
                .filter(role -> role != null && role.startsWith("ROLE_"))
                .map(role -> role.substring(5))
                .sorted().toList();
        boolean admin = roles.contains("ADMIN");
        model.addAttribute("username", authentication.getName());
        model.addAttribute("roles", String.join(", ", roles));
        model.addAttribute("isAdmin", admin);
        model.addAttribute("canEdit", admin || roles.contains("OPERATOR"));
    }
}
