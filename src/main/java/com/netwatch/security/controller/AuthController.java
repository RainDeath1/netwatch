
package com.netwatch.security.controller;

import org.springframework.security.core.Authentication;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.web.csrf.CsrfToken;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/api/auth")
public class AuthController {

    @GetMapping("/me")
    public UserResponse currentUser(
            Authentication authentication) {

        List<String> roles = authentication
                .getAuthorities()
                .stream()
                .map(GrantedAuthority::getAuthority)
                .filter(role -> role.startsWith("ROLE_"))
                .sorted()
                .toList();

        return new UserResponse(
                authentication.getName(),
                roles
        );
    }

    @GetMapping("/csrf")
    public CsrfResponse csrf(CsrfToken token) {

        return new CsrfResponse(
                token.getHeaderName(),
                token.getParameterName(),
                token.getToken()
        );
    }

    public record UserResponse(
            String username,
            List<String> roles
    ) {
    }

    public record CsrfResponse(
            String headerName,
            String parameterName,
            String token
    ) {
    }
}
