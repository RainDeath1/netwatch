package com.netwatch.web.controller;

import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;

@Controller
public class CheckPageController {
    @GetMapping("/checks")
    public String checks(Model model) {
        model.addAttribute("activePage", "checks");
        return "checks";
    }
}
