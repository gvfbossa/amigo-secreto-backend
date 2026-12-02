package br.com.bws.amigosecreto.domain.entity;

import jakarta.persistence.*;
import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name="participant")
public class Participant {
    @Id @GeneratedValue(strategy=GenerationType.IDENTITY)
    private Long id;
    @ManyToOne(fetch=FetchType.LAZY,optional=false) @JoinColumn(name="group_id")
    private SecretGroup group;
    @ManyToOne(fetch=FetchType.LAZY,optional=false) @JoinColumn(name="user_id")
    private AppUser user;
    @Column(length=2000)
    private String giftSuggestions;
    @Column(nullable=false)
    private Instant createdAt;
    public Long getId() { return id; }
    public void setId(Long id) { this.id=id; }
    public SecretGroup getGroup() { return group; }
    public void setGroup(SecretGroup group) { this.group=group; }
    public AppUser getUser() { return user; }
    public void setUser(AppUser user) { this.user=user; }
    public String getGiftSuggestions() { return giftSuggestions; }
    public void setGiftSuggestions(String giftSuggestions) { this.giftSuggestions=giftSuggestions; }
    public Instant getCreatedAt() { return createdAt; }
    public void setCreatedAt(Instant createdAt) { this.createdAt=createdAt; }
}
