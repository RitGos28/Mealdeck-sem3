package com.mealdeck.model;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;
import java.time.Instant;

/** A stall saying "no more pre-orders from this person" (for example after
 * repeated no-shows). It covers that one stall only; other stalls and the
 * counter are unaffected. Kept as a one-way email code (EmailKeys), like
 * the admin's flags, so it follows the person across a deleted and
 * re-created account without storing a name or an email. It ends by
 * itself at blockedUntil, and the stall can lift it sooner. Plain stall id,
 * not a foreign key: AdminAccountService removes a stall's blocks when the
 * stall is deleted. */
@Entity
@Table(uniqueConstraints = @UniqueConstraint(columnNames = {"stall_id", "email_key"}))
public class StallBlock {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "stall_id", nullable = false)
    private Long stallId;

    @Column(name = "email_key", nullable = false, length = 64)
    private String emailKey;

    @Column(nullable = false)
    private Instant createdAt = Instant.now();

    @Column(nullable = false)
    private Instant blockedUntil;

    protected StallBlock() {
    }

    public StallBlock(Long stallId, String emailKey, Instant blockedUntil) {
        this.stallId = stallId;
        this.emailKey = emailKey;
        this.blockedUntil = blockedUntil;
    }

    public Long getId() { return id; }
    public Long getStallId() { return stallId; }
    public String getEmailKey() { return emailKey; }
    public Instant getCreatedAt() { return createdAt; }
    public Instant getBlockedUntil() { return blockedUntil; }
    public void setBlockedUntil(Instant blockedUntil) { this.blockedUntil = blockedUntil; }
}
