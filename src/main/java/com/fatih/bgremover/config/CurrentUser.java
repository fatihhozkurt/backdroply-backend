package com.fatih.bgremover.config;

import java.security.Principal;

public class CurrentUser implements Principal {
    private final Long userId;
    private final String email;
    private final String name;

    public CurrentUser(Long userId, String email, String name) {
        this.userId = userId;
        this.email = email;
        this.name = name;
    }

    public Long getUserId() {
        return userId;
    }

    public String getEmail() {
        return email;
    }

    @Override
    public String getName() {
        return name;
    }
}
