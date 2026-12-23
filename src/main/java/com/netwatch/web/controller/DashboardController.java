package com.netwatch.web.controller;

import com.netwatch.web.service.DashboardService;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;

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
    public String dashboard(Model model) {
        DashboardService.DashboardData data = dashboardService.load();
        model.addAttribute("summary", data.summary());
        model.addAttribute("incidents", data.incidents());
        model.addAttribute("devices", data.devices());
        model.addAttribute("activePage", "dashboard");
        return "dashboard";
    }
}
