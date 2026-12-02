package br.com.bws.amigosecreto.domain.entity;

import jakarta.persistence.*;
import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name="user_session")
public class UserSession {
    @Id @GeneratedValue(strategy=GenerationType.IDENTITY)
    private Long id;
    @ManyToOne(fetch=FetchType.LAZY,optional=false) @JoinColumn(name="user_id")
    private AppUser user;
    @Column(nullable=false,unique=true,length=64)
    private String tokenHash;
    @Column(nullable=false)
    private Instant createdAt;
    @Column(nullable=false)
    private Instant expiresAt;
    public Long getId() { return id; }
    public void setId(Long id) { this.id=id; }
    public AppUser getUser() { return user; }
    public void setUser(AppUser user) { this.user=user; }
    public String getTokenHash() { return tokenHash; }
    public void setTokenHash(String tokenHash) { this.tokenHash=tokenHash; }
    public Instant getCreatedAt() { return createdAt; }
    public void setCreatedAt(Instant createdAt) { this.createdAt=createdAt; }
    public Instant getExpiresAt() { return expiresAt; }
    public void setExpiresAt(Instant expiresAt) { this.expiresAt=expiresAt; }
}
