package com.netwatch.web.controller;

import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;

@Controller
public class UsersPageController {
    @GetMapping("/users")
    public String users(Model model) {
        model.addAttribute("activePage", "users");
        return "users";
    }

    @GetMapping("/account")
    public String account(Model model) {
        model.addAttribute("activePage", "account");
        return "account";
    }
}
