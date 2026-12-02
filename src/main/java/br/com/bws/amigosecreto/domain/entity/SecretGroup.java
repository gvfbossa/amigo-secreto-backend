package br.com.bws.amigosecreto.domain.entity;

import jakarta.persistence.*;
import java.util.UUID;
import java.time.Instant;
import java.time.LocalDate;
import java.math.BigDecimal;

@Entity
@Table(name = "secret_group")
public class SecretGroup {
    @Id
    private UUID id;
    @Column(length = 100)
    private String name;
    @Column(length = 100)
    private String organizerName;
    @Column(length = 2000)
    private String description;
    private LocalDate eventDate;
    @Column(length = 250)
    private String location;
    @Column(length = 1000)
    private String address;
    @Column(precision = 12, scale = 2)
    private BigDecimal minGiftAmount;
    @Column(precision = 12, scale = 2)
    private BigDecimal maxGiftAmount;
    @Column(length = 60)
    private String passwordHash;
    @Enumerated(EnumType.STRING)
    private GroupStatus status;
    private Instant createdAt;
    private Instant drawnAt;

    public SecretGroup() {}
    public UUID getId() { return id; }
    public void setId(UUID id) { this.id = id; }
    public String getName() { return name; }
    public void setName(String name) { this.name = name; }
    public String getOrganizerName() { return organizerName; }
    public void setOrganizerName(String organizerName) { this.organizerName = organizerName; }
    public String getDescription() { return description; }
    public void setDescription(String description) { this.description = description; }
    public LocalDate getEventDate() { return eventDate; }
    public void setEventDate(LocalDate eventDate) { this.eventDate = eventDate; }
    public String getLocation() { return location; }
    public void setLocation(String location) { this.location = location; }
    public String getAddress() { return address; }
    public void setAddress(String address) { this.address = address; }
    public BigDecimal getMinGiftAmount() { return minGiftAmount; }
    public void setMinGiftAmount(BigDecimal minGiftAmount) { this.minGiftAmount = minGiftAmount; }
    public BigDecimal getMaxGiftAmount() { return maxGiftAmount; }
    public void setMaxGiftAmount(BigDecimal maxGiftAmount) { this.maxGiftAmount = maxGiftAmount; }
    public String getPasswordHash() { return passwordHash; }
    public void setPasswordHash(String passwordHash) { this.passwordHash = passwordHash; }
    public GroupStatus getStatus() { return status; }
    public void setStatus(GroupStatus status) { this.status = status; }
    public Instant getCreatedAt() { return createdAt; }
    public void setCreatedAt(Instant createdAt) { this.createdAt = createdAt; }
    public Instant getDrawnAt() { return drawnAt; }
    public void setDrawnAt(Instant drawnAt) { this.drawnAt = drawnAt; }
}
