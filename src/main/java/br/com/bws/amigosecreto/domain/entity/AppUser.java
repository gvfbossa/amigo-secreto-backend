package br.com.bws.amigosecreto.domain.entity;

import jakarta.persistence.*;
import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name="app_user")
public class AppUser {
    @Id
    private UUID id;
    @Column(nullable=false,length=100)
    private String name;
    @Column(nullable=false,unique=true,length=254)
    private String email;
    @Column(nullable=false,length=60)
    private String passwordHash;
    @Column(nullable=false)
    private Instant createdAt;
    public UUID getId() { return id; }
    public void setId(UUID id) { this.id=id; }
    public String getName() { return name; }
    public void setName(String name) { this.name=name; }
    public String getEmail() { return email; }
    public void setEmail(String email) { this.email=email; }
    public String getPasswordHash() { return passwordHash; }
    public void setPasswordHash(String passwordHash) { this.passwordHash=passwordHash; }
    public Instant getCreatedAt() { return createdAt; }
    public void setCreatedAt(Instant createdAt) { this.createdAt=createdAt; }
}
