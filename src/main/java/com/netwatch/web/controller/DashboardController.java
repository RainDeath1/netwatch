package com.netwatch.web.controller;

import com.netwatch.web.service.DashboardService;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;

import java.util.List;

@Controller
public class DashboardController {

    private final DashboardService dashboardService;

    public DashboardController(DashboardService dashboardService) {
        this.dashboardService = dashboardService;
    }

    @GetMapping("/")
    public String home() {
        return "redirect:/dashboard";
    }

    @GetMapping("/dashboard")
    public String dashboard(Authentication authentication, Model model) {
        DashboardService.DashboardData data = dashboardService.load();
        List<String> roles = authentication.getAuthorities().stream()
                .map(GrantedAuthority::getAuthority)
                .filter(role -> role.startsWith("ROLE_"))
                .map(role -> role.substring(5))
                .sorted()
                .toList();

        model.addAttribute("summary", data.summary());
        model.addAttribute("incidents", data.incidents());
        model.addAttribute("devices", data.devices());
        model.addAttribute("username", authentication.getName());
        model.addAttribute("roles", String.join(", ", roles));
        model.addAttribute("isAdmin", roles.contains("ADMIN"));
        model.addAttribute("activePage", "dashboard");
        return "dashboard";
    }
}
