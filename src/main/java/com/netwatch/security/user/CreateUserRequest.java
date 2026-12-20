package com.netwatch.security.user;

public record CreateUserRequest(
        String username,
        String email,
        String password,
        String fullName,
        String role
) {
    @Override
    public String toString() {
        return "CreateUserRequest[username=" + username
                + ", password=PROTECTED]";
    }
}