package com.netwatch.security.user;

import java.util.List;

public record UserResponse(
        Long id,
        String username,
        String email,
        String fullName,
        boolean enabled,
        List<String> roles
) {
}