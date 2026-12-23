package com.netwatch.web.controller;

import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;

@Controller
public class SlaPageController {
    @GetMapping("/sla")
    public String sla(Model model) {
        model.addAttribute("activePage", "sla");
        return "sla";
    }
}
