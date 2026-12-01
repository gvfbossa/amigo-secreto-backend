package br.com.bws.amigosecreto.domain.entity;

import jakarta.persistence.*;
import java.util.UUID;
import java.time.Instant;
import java.time.LocalDate;
import java.math.BigDecimal;

@Entity
@Table(name = "draw_restriction")
public class DrawRestriction {
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    @ManyToOne(fetch = FetchType.LAZY, optional = false) @JoinColumn(name = "group_id")
    private SecretGroup group;
    @ManyToOne(fetch = FetchType.LAZY, optional = false) @JoinColumn(name = "source_id")
    private Participant source;
    @ManyToOne(fetch = FetchType.LAZY, optional = false) @JoinColumn(name = "target_id")
    private Participant target;

    public DrawRestriction() {}
    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }
    public SecretGroup getGroup() { return group; }
    public void setGroup(SecretGroup group) { this.group = group; }
    public Participant getSource() { return source; }
    public void setSource(Participant source) { this.source = source; }
    public Participant getTarget() { return target; }
    public void setTarget(Participant target) { this.target = target; }
}
