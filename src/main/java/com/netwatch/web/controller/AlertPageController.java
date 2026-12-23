package com.netwatch.web.controller;

import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;

@Controller
public class AlertPageController {
    @GetMapping("/incidents")
    public String incidents(Model model) {
        model.addAttribute("activePage", "incidents");
        return "incidents";
    }

    @GetMapping("/triggers")
    public String triggers(Model model) {
        model.addAttribute("activePage", "triggers");
        return "triggers";
    }
}
