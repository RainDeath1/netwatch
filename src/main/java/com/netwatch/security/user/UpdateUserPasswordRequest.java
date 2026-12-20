package com.netwatch.security.user;

public record UpdateUserPasswordRequest(String password) {
    @Override
    public String toString() {
        return "UpdateUserPasswordRequest[password=PROTECTED]";
    }
}
