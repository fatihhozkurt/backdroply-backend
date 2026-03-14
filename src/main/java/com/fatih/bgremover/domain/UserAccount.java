package com.fatih.bgremover.domain;

import jakarta.persistence.*;
import java.time.Instant;
import com.fatih.bgremover.util.SensitiveDataCrypto;

@Entity
@Table(name = "users")
public class UserAccount {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "google_sub", unique = true, length = 128)
    private String googleSub;

    @Column(name = "google_sub_hash", unique = true, length = 64)
    private String googleSubHash;

    @Column(nullable = false, columnDefinition = "TEXT")
    private String email;

    @Column(name = "full_name", nullable = false, columnDefinition = "TEXT")
    private String fullName;

    @Column(nullable = false, length = 8)
    private String language = "tr";

    @Column(name = "token_balance", nullable = false)
    private int tokenBalance = 5;

    @Column(name = "token_version", nullable = false)
    private int tokenVersion = 0;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt = Instant.now();

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt = Instant.now();

    @Column(name = "last_login_at")
    private Instant lastLoginAt;

    @Column(name = "pro_until")
    private Instant proUntil;

    @PrePersist
    void onCreate() {
        createdAt = Instant.now();
        updatedAt = Instant.now();
    }

    @PreUpdate
    void onUpdate() {
        updatedAt = Instant.now();
    }

    public Long getId() {
        return id;
    }

    public String getGoogleSub() {
        return googleSub;
    }

    public void setGoogleSub(String googleSub) {
        this.googleSub = googleSub;
    }

    public String getGoogleSubHash() {
        return googleSubHash;
    }

    public void setGoogleSubHash(String googleSubHash) {
        this.googleSubHash = googleSubHash;
    }

    public String getEmail() {
        return SensitiveDataCrypto.decrypt(email);
    }

    public void setEmail(String email) {
        this.email = SensitiveDataCrypto.encrypt(email);
    }

    public String getFullName() {
        return SensitiveDataCrypto.decrypt(fullName);
    }

    public void setFullName(String fullName) {
        this.fullName = SensitiveDataCrypto.encrypt(fullName);
    }

    public String getLanguage() {
        return language;
    }

    public void setLanguage(String language) {
        this.language = language;
    }

    public int getTokenBalance() {
        return tokenBalance;
    }

    public void setTokenBalance(int tokenBalance) {
        this.tokenBalance = tokenBalance;
    }

    public int getTokenVersion() {
        return tokenVersion;
    }

    public void setTokenVersion(int tokenVersion) {
        this.tokenVersion = tokenVersion;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public Instant getUpdatedAt() {
        return updatedAt;
    }

    public Instant getLastLoginAt() {
        return lastLoginAt;
    }

    public void setLastLoginAt(Instant lastLoginAt) {
        this.lastLoginAt = lastLoginAt;
    }

    public Instant getProUntil() {
        return proUntil;
    }

    public void setProUntil(Instant proUntil) {
        this.proUntil = proUntil;
    }
}
