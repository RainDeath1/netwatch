package com.netwatch.web.controller;

import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;

@Controller
public class TopologyPageController {
    @GetMapping("/topology")
    public String topology(Model model) {
        model.addAttribute("activePage", "topology");
        return "topology";
    }
}
