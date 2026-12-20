package com.netwatch.audit;

import com.netwatch.security.user.UserResponse;
import com.netwatch.notification.entity.NotificationSetting;
import org.springframework.core.MethodParameter;
import org.springframework.http.MediaType;
import org.springframework.http.converter.HttpMessageConverter;
import org.springframework.http.server.*;
import org.springframework.web.bind.annotation.ControllerAdvice;
import org.springframework.web.servlet.mvc.method.annotation.ResponseBodyAdvice;

/** Capture only numeric record identifiers and predefined account states. */
@ControllerAdvice(basePackages="com.netwatch")
public class AuditResponse implements ResponseBodyAdvice<Object> {
    @Override public boolean supports(MethodParameter method, Class<? extends HttpMessageConverter<?>> converter) {
        return true;
    }
    @Override public Object beforeBodyWrite(Object body, MethodParameter method, MediaType type,
            Class<? extends HttpMessageConverter<?>> converter, ServerHttpRequest request, ServerHttpResponse response) {
        if (body == null || !(request instanceof ServletServerHttpRequest servlet)) return body;
        var req = servlet.getServletRequest();
        if (!req.getMethod().equals("POST") && !req.getMethod().equals("PUT")) return body;
        if (body instanceof NotificationSetting setting) {
            req.setAttribute(AuditFilter.TARGET, new AuditFilter.Target(setting.id(),
                    setting.enabled() ? "RULE_ON" : "RULE_OFF"));
        } else if (body instanceof UserResponse user) {
            String change = req.getRequestURI().endsWith("/enabled") ? (user.enabled() ? "ENABLED" : "BLOCKED")
                : user.roles().stream().filter(r -> r.matches("ROLE_(ADMIN|OPERATOR|VIEWER)")).findFirst().orElse(null);
            req.setAttribute(AuditFilter.TARGET,new AuditFilter.Target(user.id(),change));
        } else if (req.getMethod().equals("POST") && body.getClass().isRecord()) {
            try {
                var getter = body.getClass().getMethod("id");
                if (getter.invoke(body) instanceof Long id)
                    req.setAttribute(AuditFilter.TARGET,new AuditFilter.Target(id,null));
            } catch (ReflectiveOperationException ignored) { /* Bulk operations may have no single ID. */ }
        }
        return body;
    }
}
