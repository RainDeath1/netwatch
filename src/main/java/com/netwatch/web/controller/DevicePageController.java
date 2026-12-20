package com.netwatch.web.controller;

import org.springframework.security.core.Authentication;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;

import java.util.List;

@Controller
public class DevicePageController {
    @GetMapping("/devices")
    public String devices(Authentication authentication, Model model) {
        List<String> roles = authentication.getAuthorities().stream()
                .map(GrantedAuthority::getAuthority)
                .filter(role -> role.startsWith("ROLE_"))
                .map(role -> role.substring(5))
                .sorted().toList();
        boolean admin = roles.contains("ADMIN");
        model.addAttribute("username", authentication.getName());
        model.addAttribute("roles", String.join(", ", roles));
        model.addAttribute("isAdmin", admin);
        model.addAttribute("canEdit", admin || roles.contains("OPERATOR"));
        model.addAttribute("activePage", "devices");
        return "devices";
    }
}
