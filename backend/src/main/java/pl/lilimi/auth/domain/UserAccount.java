package pl.lilimi.auth.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.PrePersist;
import jakarta.persistence.Table;

import java.time.Instant;
import java.util.Locale;
import java.util.Objects;
import java.util.UUID;

@Entity
@Table(name = "user_accounts")
public class UserAccount {

  @Id
  @GeneratedValue(strategy = GenerationType.UUID)
  private UUID id;

  @Column(name = "email", length = 254, nullable = false, unique = true)
  private String email;

  @Column(name = "email_verified", nullable = false)
  private boolean emailVerified;

  @Column(name = "email_verification_required", nullable = false)
  private boolean emailVerificationRequired;

  @Column(name = "password_hash", length = 255, nullable = false)
  private String passwordHash;

  @Column(name = "credentials_version", nullable = false)
  private long credentialsVersion;

  @Enumerated(EnumType.STRING)
  @Column(name = "role", length = 16, nullable = false)
  private UserRole role;

  @Column(name = "enabled", nullable = false)
  private boolean enabled;

  @Column(name = "created_at", nullable = false, updatable = false)
  private Instant createdAt;

  protected UserAccount() {
    // Required by JPA.
  }

  public UserAccount(
    String email,
    String passwordHash,
    UserRole role
  ) {
    Objects.requireNonNull(email, "Email is required");
    Objects.requireNonNull(passwordHash, "Password hash is required");
    Objects.requireNonNull(role, "Role is required");

    String normalizedEmail = email.trim().toLowerCase(Locale.ROOT);

    if (normalizedEmail.isBlank() || normalizedEmail.length() > 254) {
      throw new IllegalArgumentException("Invalid email");
    }

    if (passwordHash.isBlank() || passwordHash.length() > 255) {
      throw new IllegalArgumentException("Invalid password hash");
    }

    this.email = normalizedEmail;
    this.passwordHash = passwordHash;
    this.role = role;
    this.enabled = true;
  }

  @PrePersist
  private void initializeCreatedAt() {
    if (createdAt == null) {
      createdAt = Instant.now();
    }
  }

  public UUID getId() {
    return id;
  }

  public String getEmail() {
    return email;
  }

  public String getPasswordHash() {
    return passwordHash;
  }

  public UserRole getRole() {
    return role;
  }

  public boolean isEnabled() {
    return enabled;
  }

  public Instant getCreatedAt() {
    return createdAt;
  }

  public void disable() {
    this.enabled = false;
  }


  public boolean isEmailVerified() {
    return emailVerified;
  }

  public boolean isEmailVerificationRequired() {
    return emailVerificationRequired;
  }

  public boolean canResetPassword() {
    return enabled
      && role == UserRole.CUSTOMER
      && (!emailVerificationRequired || emailVerified);
  }

  public boolean canReceiveEmailVerification() {
    return enabled
      && role == UserRole.CUSTOMER
      && emailVerificationRequired
      && !emailVerified;
  }

  public void requireEmailVerification() {
    if (role != UserRole.CUSTOMER) {
      throw new IllegalStateException(
        "Email verification is required only for customer registration"
      );
    }

    this.emailVerificationRequired = true;
    this.emailVerified = false;
  }

  public void verifyEmail() {
    this.emailVerified = true;
  }

  public long getCredentialsVersion() {
    return credentialsVersion;
  }

  public void changePasswordHash(String encodedPassword) {
    Objects.requireNonNull(encodedPassword, "Password hash is required");

    if (encodedPassword.isBlank() || encodedPassword.length() > 255) {
      throw new IllegalArgumentException("Invalid password hash");
    }

    long nextVersion = Math.addExact(credentialsVersion, 1);

    this.passwordHash = encodedPassword;
    this.credentialsVersion = nextVersion;
  }
}
