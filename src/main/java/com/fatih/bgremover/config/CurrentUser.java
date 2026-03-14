package com.fatih.bgremover.config;

import java.security.Principal;

public class CurrentUser implements Principal {
    private final Long userId;
    private final String email;
    private final String name;
    private final int tokenVersion;

    public CurrentUser(Long userId, String email, String name) {
        this(userId, email, name, 0);
    }

    public CurrentUser(Long userId, String email, String name, int tokenVersion) {
        this.userId = userId;
        this.email = email;
        this.name = name;
        this.tokenVersion = tokenVersion;
    }

    public Long getUserId() {
        return userId;
    }

    public String getEmail() {
        return email;
    }

    public int getTokenVersion() {
        return tokenVersion;
    }

    @Override
    public String getName() {
        return name;
    }
}
