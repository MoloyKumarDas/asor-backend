package com.asor.security;

import com.asor.domain.Role;

/** The authenticated caller, rebuilt from the JWT on every request (stateless). */
public record AuthPrincipal(Long id, String email, Role role) {

    public boolean isAdmin() {
        return role == Role.ADMIN;
    }
}
