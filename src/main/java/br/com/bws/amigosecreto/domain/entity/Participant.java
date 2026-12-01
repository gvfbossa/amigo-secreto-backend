package br.com.bws.amigosecreto.domain.entity;

import jakarta.persistence.*;
import java.util.UUID;
import java.time.Instant;
import java.time.LocalDate;
import java.math.BigDecimal;

@Entity
@Table(name = "participant")
public class Participant {
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    @ManyToOne(fetch = FetchType.LAZY, optional = false) @JoinColumn(name = "group_id")
    private SecretGroup group;
    @Column(length = 100)
    private String name;
    @Column(length = 2000)
    private String giftSuggestions;
    @Column(length = 64)
    private String tokenHash;
    private Instant createdAt;

    public Participant() {}
    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }
    public SecretGroup getGroup() { return group; }
    public void setGroup(SecretGroup group) { this.group = group; }
    public String getName() { return name; }
    public void setName(String name) { this.name = name; }
    public String getGiftSuggestions() { return giftSuggestions; }
    public void setGiftSuggestions(String giftSuggestions) { this.giftSuggestions = giftSuggestions; }
    public String getTokenHash() { return tokenHash; }
    public void setTokenHash(String tokenHash) { this.tokenHash = tokenHash; }
    public Instant getCreatedAt() { return createdAt; }
    public void setCreatedAt(Instant createdAt) { this.createdAt = createdAt; }
}
