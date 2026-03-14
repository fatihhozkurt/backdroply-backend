package com.fatih.bgremover.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.PrePersist;
import jakarta.persistence.Table;
import java.time.Instant;
import com.fatih.bgremover.util.SensitiveDataCrypto;

@Entity
@Table(name = "support_requests")
public class SupportRequest {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, columnDefinition = "TEXT")
    private String name;

    @Column(nullable = false, columnDefinition = "TEXT")
    private String email;

    @Column(name = "email_hash", length = 64)
    private String emailHash;

    @Column(nullable = false, columnDefinition = "TEXT")
    private String subject;

    @Column(nullable = false, columnDefinition = "TEXT")
    private String message;

    @Column(nullable = false, length = 8)
    private String language = "tr";

    @Column(nullable = false, length = 32)
    private String source = "web";

    @Column(name = "client_ip", columnDefinition = "TEXT")
    private String clientIp;

    @Column(name = "user_agent", columnDefinition = "TEXT")
    private String userAgent;

    @Column(nullable = false, length = 24)
    private String status = "received";

    @Column(name = "created_at", nullable = false)
    private Instant createdAt = Instant.now();

    @PrePersist
    void onCreate() {
        createdAt = Instant.now();
    }

    public Long getId() {
        return id;
    }

    public String getName() {
        return SensitiveDataCrypto.decrypt(name);
    }

    public void setName(String name) {
        this.name = SensitiveDataCrypto.encrypt(name);
    }

    public String getEmail() {
        return SensitiveDataCrypto.decrypt(email);
    }

    public void setEmail(String email) {
        this.email = SensitiveDataCrypto.encrypt(email);
    }

    public String getEmailHash() {
        return emailHash;
    }

    public void setEmailHash(String emailHash) {
        this.emailHash = emailHash;
    }

    public String getSubject() {
        return SensitiveDataCrypto.decrypt(subject);
    }

    public void setSubject(String subject) {
        this.subject = SensitiveDataCrypto.encrypt(subject);
    }

    public String getMessage() {
        return SensitiveDataCrypto.decrypt(message);
    }

    public void setMessage(String message) {
        this.message = SensitiveDataCrypto.encrypt(message);
    }

    public String getLanguage() {
        return language;
    }

    public void setLanguage(String language) {
        this.language = language;
    }

    public String getSource() {
        return source;
    }

    public void setSource(String source) {
        this.source = source;
    }

    public String getClientIp() {
        return SensitiveDataCrypto.decrypt(clientIp);
    }

    public void setClientIp(String clientIp) {
        this.clientIp = SensitiveDataCrypto.encrypt(clientIp);
    }

    public String getUserAgent() {
        return SensitiveDataCrypto.decrypt(userAgent);
    }

    public void setUserAgent(String userAgent) {
        this.userAgent = SensitiveDataCrypto.encrypt(userAgent);
    }

    public String getStatus() {
        return status;
    }

    public void setStatus(String status) {
        this.status = status;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }
}
