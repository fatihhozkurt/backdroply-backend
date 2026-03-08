package com.fatih.bgremover.domain;

import jakarta.persistence.*;
import java.time.Instant;

@Entity
@Table(name = "deleted_identities")
public class DeletedIdentity {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "google_sub_hash", nullable = false, unique = true, length = 128)
    private String googleSubHash;

    @Column(name = "deleted_at", nullable = false)
    private Instant deletedAt = Instant.now();

    @PrePersist
    void onCreate() {
        deletedAt = Instant.now();
    }

    public Long getId() {
        return id;
    }

    public String getGoogleSubHash() {
        return googleSubHash;
    }

    public void setGoogleSubHash(String googleSubHash) {
        this.googleSubHash = googleSubHash;
    }

    public Instant getDeletedAt() {
        return deletedAt;
    }
}
