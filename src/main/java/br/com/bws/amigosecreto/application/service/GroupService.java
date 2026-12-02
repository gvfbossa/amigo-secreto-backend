package br.com.bws.amigosecreto.application.service;

import br.com.bws.amigosecreto.application.dto.ApiDtos.*;
import br.com.bws.amigosecreto.application.exception.BusinessException;
import br.com.bws.amigosecreto.application.mapper.ApiMapper;
import br.com.bws.amigosecreto.domain.entity.*;
import br.com.bws.amigosecreto.domain.repository.*;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import java.time.Instant;
import java.util.*;

@Service
@Transactional(readOnly=true)
public class GroupService {
    private final GroupRepository groups;
    private final ParticipantRepository participants;
    private final RestrictionRepository restrictions;
    private final ResultRepository results;
    private final PasswordEncoder encoder;
    private final TokenService tokens;
    private final DrawAlgorithm algorithm;
    public GroupService(GroupRepository groups,ParticipantRepository participants,RestrictionRepository restrictions,
                        ResultRepository results,PasswordEncoder encoder,TokenService tokens,DrawAlgorithm algorithm) {
        this.groups=groups; this.participants=participants; this.restrictions=restrictions;
        this.results=results; this.encoder=encoder; this.tokens=tokens; this.algorithm=algorithm;
    }
    @Transactional
    public CreatedGroupResponse create(CreateGroupRequest input) {
        SecretGroup g=new SecretGroup();
        g.setId(tokens.publicId()); g.setName(input.name().strip()); g.setOrganizerName(input.organizerName().strip());
        g.setDescription(clean(input.description())); g.setEventDate(input.eventDate()); g.setLocation(clean(input.location()));
        g.setAddress(clean(input.address())); g.setMinGiftAmount(input.minGiftAmount()); g.setMaxGiftAmount(input.maxGiftAmount()); g.setPasswordHash(encoder.encode(input.adminPassword()));
        g.setStatus(GroupStatus.OPEN); g.setCreatedAt(Instant.now()); groups.save(g);
        ParticipantAccessResponse organizer=input.organizerParticipant()==null?null:addParticipant(g,input.organizerParticipant());
        return new CreatedGroupResponse(view(g),"/api/v1/groups/"+g.getId()+"/participants","/api/v1/groups/"+g.getId()+"/admin/sessions",organizer);
    }
    public GroupResponse get(UUID id) { return view(group(id)); }
    @Transactional
    public GroupResponse update(UUID id,UpdateGroupRequest input) {
        SecretGroup g=locked(id);
        g.setName(input.name().strip()); g.setOrganizerName(input.organizerName().strip());
        g.setDescription(clean(input.description())); g.setEventDate(input.eventDate());
        g.setLocation(clean(input.location())); g.setAddress(clean(input.address())); g.setMinGiftAmount(input.minGiftAmount()); g.setMaxGiftAmount(input.maxGiftAmount());
        return view(g);
    }
    @Transactional
    public ParticipantAccessResponse join(UUID id,ParticipantRequest input) {
        return addParticipant(lockedOpen(id),input);
    }
    private ParticipantAccessResponse addParticipant(SecretGroup g,ParticipantRequest input) {
        if(participants.countByGroupId(g.getId())>=200) throw error("PARTICIPANT_LIMIT","O grupo atingiu o limite de 200 participantes.");
        String token=tokens.generate(); Participant p=new Participant();
        p.setGroup(g); p.setName(input.name().strip()); p.setGiftSuggestions(clean(input.giftSuggestions()));
        p.setCreatedAt(Instant.now()); p.setTokenHash(tokens.hash(token)); participants.save(p);
        return new ParticipantAccessResponse(ApiMapper.participant(p),token);
    }
    public List<ParticipantResponse> listParticipants(UUID id) {
        group(id); return participants.findByGroupIdOrderById(id).stream().map(ApiMapper::participant).toList();
    }
    @Transactional
    public void removeParticipant(UUID groupId,Long participantId) {
        lockedOpen(groupId); Participant p=participant(groupId,participantId);
        restrictions.deleteForParticipant(groupId,participantId); participants.delete(p);
    }
    @Transactional
    public TokenResponse rotateToken(UUID groupId,Long participantId) {
        lockedOpen(groupId); Participant p=participant(groupId,participantId);
        String token=tokens.generate(); p.setTokenHash(tokens.hash(token)); return new TokenResponse(token);
    }
    public List<RestrictionResponse> listRestrictions(UUID id) {
        group(id); return restrictions.findByGroupIdOrderById(id).stream().map(ApiMapper::restriction).toList();
    }
    @Transactional
    public RestrictionResponse addRestriction(UUID id,RestrictionRequest input) {
        SecretGroup g=lockedOpen(id);
        Participant source=participant(id,input.sourceId()); Participant target=participant(id,input.targetId());
        if(input.sourceId().equals(input.targetId())) throw new BusinessException(HttpStatus.BAD_REQUEST,"SELF_RESTRICTION","Autosorteio já é proibido.");
        if(restrictions.existsByGroupIdAndSourceIdAndTargetId(id,input.sourceId(),input.targetId()))
            throw error("DUPLICATE_RESTRICTION","Restrição já cadastrada.");
        DrawRestriction r=new DrawRestriction(); r.setGroup(g); r.setSource(source); r.setTarget(target);
        return ApiMapper.restriction(restrictions.save(r));
    }
    @Transactional
    public void removeRestriction(UUID id,Long restrictionId) {
        lockedOpen(id);
        restrictions.delete(restrictions.findByIdAndGroupId(restrictionId,id).orElseThrow(GroupService::notFound));
    }
    @Transactional
    public GroupResponse draw(UUID id) {
        SecretGroup g=lockedOpen(id);
        List<Participant> all=participants.findByGroupIdOrderById(id);
        Map<Long,Participant> byId=new HashMap<>(); all.forEach(p->byId.put(p.getId(),p));
        Map<Long,Set<Long>> forbidden=new HashMap<>();
        restrictions.findByGroupIdOrderById(id).forEach(r->forbidden.computeIfAbsent(r.getSource().getId(),key->new HashSet<>()).add(r.getTarget().getId()));
        Map<Long,Long> matching=algorithm.draw(all.stream().map(Participant::getId).toList(),forbidden);
        List<DrawResult> assignments=new ArrayList<>();
        matching.forEach((source,target)-> {
            DrawResult result=new DrawResult(); result.setGroup(g); result.setSource(byId.get(source)); result.setTarget(byId.get(target)); assignments.add(result);
        });
        results.saveAll(assignments); g.setStatus(GroupStatus.DRAWN); g.setDrawnAt(Instant.now());
        return view(g);
    }
    public IndividualResultResponse individual(Long participantId) {
        Participant p=participants.findById(participantId).orElseThrow(()->new BusinessException(HttpStatus.UNAUTHORIZED,"UNAUTHORIZED","Credencial inválida ou expirada."));
        SecretGroup g=p.getGroup(); RecipientResponse recipient=null;
        if(g.getStatus()==GroupStatus.DRAWN) {
            Participant target=results.findByGroupIdAndSourceId(g.getId(),p.getId()).orElseThrow(()->new IllegalStateException("Resultado ausente")).getTarget();
            recipient=new RecipientResponse(target.getName(),target.getGiftSuggestions());
        }
        return new IndividualResultResponse(g.getStatus(),view(g),recipient);
    }
    private GroupResponse view(SecretGroup g) {
        return ApiMapper.group(g,participants.countByGroupId(g.getId()));
    }
    private SecretGroup group(UUID id) { return groups.findById(id).orElseThrow(GroupService::notFound); }
    private SecretGroup locked(UUID id) { return groups.findLockedById(id).orElseThrow(GroupService::notFound); }
    private SecretGroup lockedOpen(UUID id) {
        SecretGroup g=locked(id);
        if(g.getStatus()!=GroupStatus.OPEN) throw error("GROUP_DRAWN","O sorteio já foi realizado.");
        return g;
    }
    private Participant participant(UUID groupId,Long id) { return participants.findByIdAndGroupId(id,groupId).orElseThrow(GroupService::notFound); }
    private static BusinessException notFound() { return new BusinessException(HttpStatus.NOT_FOUND,"NOT_FOUND","Recurso não encontrado."); }
    private static BusinessException error(String code,String message) { return new BusinessException(HttpStatus.CONFLICT,code,message); }
    private static String clean(String value) { return value==null||value.isBlank()?null:value.strip(); }
}
