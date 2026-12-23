package com.netwatch.web.controller;

import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;

@Controller
public class DevicePageController {
    @GetMapping("/devices")
    public String devices(Model model) {
        model.addAttribute("activePage", "devices");
        return "devices";
    }
}
