package com.cun.ecommerce.identity.internal.domain;

import com.cun.ecommerce.common.Role;
import jakarta.persistence.CollectionTable;
import jakarta.persistence.Column;
import jakarta.persistence.ElementCollection;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.EnumSet;
import java.util.Set;
import java.util.UUID;
import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.Formula;
import org.hibernate.annotations.Immutable;
import org.hibernate.annotations.SourceType;
import org.hibernate.annotations.UpdateTimestamp;
import org.hibernate.annotations.UuidGenerator;

/**
 * Somebody who can log in. The rules for each value are constraints of the table (V2).
 *
 * <p>Hibernate writes the hash, status, security version and roles only once, when the account is created. Saving any other
 * change writes back every updatable column as it was read earlier. That would undo a new password, a lock or a
 * revocation that was committed in between. These values change only through SQL statements made for that purpose
 * (V1 and V2 in M2_PLAN.md). Do not add setters for them: Hibernate would ignore the new value without an error.
 */
@Entity
@Table(name = "user_account")
public class UserAccount {

    @Id
    @UuidGenerator(style = UuidGenerator.Style.VERSION_7)
    @Column(name = "id")
    private UUID id;

    /** In its normal form. The database refuses any other. */
    @Column(name = "email", nullable = false, updatable = false)
    private String email;

    @Column(name = "password_hash", nullable = false, updatable = false)
    private String passwordHash;

    @Column(name = "display_name", nullable = false)
    private String displayName;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, updatable = false)
    private AccountStatus status = AccountStatus.ACTIVE;

    @Column(name = "security_version", nullable = false, updatable = false)
    private int securityVersion;

    /**
     * A role is a value without an identity of its own, so it is not an entity. Immutable: Hibernate refuses to save a
     * changed set, which could bring back a role that was removed in between.
     */
    @ElementCollection
    @Immutable
    @CollectionTable(name = "user_role", joinColumns = @JoinColumn(name = "user_id"))
    @Enumerated(EnumType.STRING)
    @Column(name = "role", nullable = false)
    private Set<Role> roles = EnumSet.noneOf(Role.class);

    /**
     * The identity of the granted role SELLER, or null without that role. Part of the query that loads the account, so it always
     * belongs to the same moment as the roles. Hibernate never writes it: PostgreSQL makes it.
     */
    @Formula("(SELECT r.grant_id FROM user_role r WHERE r.user_id = id AND r.role = 'SELLER')")
    private UUID sellerGrant;

    /** Both times come from the clock of the database, also when several backends run. */
    @CreationTimestamp(source = SourceType.DB)
    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @UpdateTimestamp(source = SourceType.DB)
    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    /** For Hibernate. */
    protected UserAccount() {}

    public UserAccount(String normalizedEmail, String passwordHash, String displayName, Role firstRole) {
        this.email = normalizedEmail;
        this.passwordHash = passwordHash;
        this.displayName = displayName;
        this.roles.add(firstRole);
    }

    /** Null until the account is saved. */
    public UUID getId() {
        return id;
    }

    public String getEmail() {
        return email;
    }

    public String getPasswordHash() {
        return passwordHash;
    }

    public String getDisplayName() {
        return displayName;
    }

    public AccountStatus getStatus() {
        return status;
    }

    public int getSecurityVersion() {
        return securityVersion;
    }

    public Set<Role> getRoles() {
        return Set.copyOf(roles);
    }

    /** A secret of the server: never in an answer or a log. */
    public UUID getSellerGrant() {
        return sellerGrant;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public Instant getUpdatedAt() {
        return updatedAt;
    }

    /** Same row, not same content. Two accounts that are not saved yet are never equal. */
    @Override
    public final boolean equals(Object other) {
        return this == other || other instanceof UserAccount account && id != null && id.equals(account.getId());
    }

    /** Constant, because the ID appears only when the account is saved, and it may already be in a HashSet then. */
    @Override
    public final int hashCode() {
        return UserAccount.class.hashCode();
    }

    /** Only the ID: this text ends up in logs. */
    @Override
    public String toString() {
        return "UserAccount[" + id + "]";
    }
}
