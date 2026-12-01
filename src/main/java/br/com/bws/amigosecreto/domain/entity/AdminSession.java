package br.com.bws.amigosecreto.domain.entity;

import jakarta.persistence.*;
import java.util.UUID;
import java.time.Instant;
import java.time.LocalDate;
import java.math.BigDecimal;

@Entity
@Table(name = "admin_session")
public class AdminSession {
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    @ManyToOne(fetch = FetchType.LAZY, optional = false) @JoinColumn(name = "group_id")
    private SecretGroup group;
    @Column(length = 64)
    private String tokenHash;
    private Instant expiresAt;

    public AdminSession() {}
    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }
    public SecretGroup getGroup() { return group; }
    public void setGroup(SecretGroup group) { this.group = group; }
    public String getTokenHash() { return tokenHash; }
    public void setTokenHash(String tokenHash) { this.tokenHash = tokenHash; }
    public Instant getExpiresAt() { return expiresAt; }
    public void setExpiresAt(Instant expiresAt) { this.expiresAt = expiresAt; }
}
