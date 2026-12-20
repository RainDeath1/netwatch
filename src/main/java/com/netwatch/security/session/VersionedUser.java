package com.netwatch.security.session;

import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.userdetails.User;

import java.io.Serial;
import java.util.Collection;

/** The revision comes from the same database snapshot as credentials and roles. */
public final class VersionedUser extends User {
    @Serial
    private static final long serialVersionUID = 1L;

    private final long userId;
    private final long securityVersion;

    public VersionedUser(long userId, long securityVersion, String username,
                         String passwordHash, boolean enabled,
                         Collection<? extends GrantedAuthority> authorities) {
        super(username, passwordHash, enabled, true, true, true, authorities);
        this.userId = userId;
        this.securityVersion = securityVersion;
    }

    public long getUserId() {
        return userId;
    }

    public long getSecurityVersion() {
        return securityVersion;
    }
}
