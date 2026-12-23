package com.netwatch.web.controller;

import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;

@Controller
public class MetricsPageController {
    @GetMapping("/metrics")
    public String metrics(Model model) {
        model.addAttribute("activePage", "metrics");
        return "metrics";
    }
}
