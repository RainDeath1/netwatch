package com.netwatch.security.user;

import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

@RestController
public class AccountPasswordController {
    private final UserManagementService service;

    public AccountPasswordController(UserManagementService service) {
        this.service = service;
    }

    public record PasswordChange(String currentPassword, String newPassword) {
        @Override public String toString() { return "PasswordChange[PROTECTED]"; }
    }

    @PutMapping("/api/auth/password")
    public ResponseEntity<Void> change(Authentication authentication, @RequestBody PasswordChange request) {
        service.changeOwnPassword(authentication.getName(), request.currentPassword(), request.newPassword());
        return ResponseEntity.noContent().build();
    }

    @ExceptionHandler(ResponseStatusException.class)
    public ResponseEntity<ProblemDetail> problem(ResponseStatusException ex) {
        return ResponseEntity.status(ex.getStatusCode())
                .body(ProblemDetail.forStatusAndDetail(ex.getStatusCode(), ex.getReason()));
    }
}
