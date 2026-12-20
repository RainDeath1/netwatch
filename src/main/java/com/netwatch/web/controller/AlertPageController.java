package com.netwatch.web.controller;

import org.springframework.security.core.Authentication;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import java.util.List;

@Controller
public class AlertPageController {
    @GetMapping("/incidents")
    public String incidents(Authentication authentication, Model model) {
        return page(authentication, model, "incidents");
    }
    @GetMapping("/triggers")
    public String triggers(Authentication authentication, Model model) {
        return page(authentication, model, "triggers");
    }
    private String page(Authentication authentication, Model model, String page) {
        List<String> roles = authentication.getAuthorities().stream()
                .map(GrantedAuthority::getAuthority).filter(r -> r.startsWith("ROLE_"))
                .map(r -> r.substring(5)).sorted().toList();
        boolean admin = roles.contains("ADMIN");
        model.addAttribute("username", authentication.getName());
        model.addAttribute("roles", String.join(", ", roles));
        model.addAttribute("isAdmin", admin);
        model.addAttribute("canEdit", admin || roles.contains("OPERATOR"));
        model.addAttribute("activePage", page);
        return page;
    }
}
