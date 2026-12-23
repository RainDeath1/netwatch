package com.netwatch.web.controller;

import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.ui.ExtendedModelMap;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PageModelAdviceTest {
    private final PageModelAdvice advice = new PageModelAdvice();

    @Test
    void onlyAdminAndOperatorCanEdit() {
        for (String role : List.of("ADMIN", "OPERATOR", "VIEWER")) {
            var auth = new UsernamePasswordAuthenticationToken("tester", null,
                    List.of(new SimpleGrantedAuthority("ROLE_" + role)));
            var model = new ExtendedModelMap();
            advice.populate(auth, model);
            assertEquals("tester", model.get("username"));
            assertEquals(role, model.get("roles"));
            assertEquals(role.equals("ADMIN"), model.get("isAdmin"));
            assertEquals(!role.equals("VIEWER"), model.get("canEdit"));
        }
    }

    @Test
    void sortsRolesAndIgnoresOtherAuthorities() {
        var auth = new UsernamePasswordAuthenticationToken("tester", null, List.of(
                new SimpleGrantedAuthority("ROLE_VIEWER"),
                new SimpleGrantedAuthority("READ"),
                new SimpleGrantedAuthority("ROLE_OPERATOR")));
        var model = new ExtendedModelMap();
        advice.populate(auth, model);
        assertEquals("OPERATOR, VIEWER", model.get("roles"));
        assertEquals(false, model.get("isAdmin"));
        assertEquals(true, model.get("canEdit"));
    }

    @Test
    void missingAuthenticationDoesNotPopulateModel() {
        var model = new ExtendedModelMap();
        advice.populate(null, model);
        assertTrue(model.isEmpty());
    }
}
