package br.com.bws.amigosecreto.application.service;

import br.com.bws.amigosecreto.application.dto.ApiDtos.*;
import br.com.bws.amigosecreto.application.exception.BusinessException;
import br.com.bws.amigosecreto.application.mapper.ApiMapper;
import br.com.bws.amigosecreto.domain.entity.*;
import br.com.bws.amigosecreto.domain.repository.*;
import org.springframework.http.HttpStatus;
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
    private final UserRepository users;
    private final TokenService tokens;
    private final DrawAlgorithm algorithm;
    public GroupService(GroupRepository groups,ParticipantRepository participants,RestrictionRepository restrictions,
                        ResultRepository results,UserRepository users,TokenService tokens,DrawAlgorithm algorithm) {
        this.groups=groups; this.participants=participants; this.restrictions=restrictions;
        this.results=results; this.users=users; this.tokens=tokens; this.algorithm=algorithm;
    }
    @Transactional
    public CreatedGroupResponse create(UUID userId,CreateGroupRequest input) {
        SecretGroup g=new SecretGroup();
        g.setId(tokens.publicId()); g.setName(input.name().strip());
        g.setOrganizer(users.findById(userId).orElseThrow(GroupService::notFound));
        g.setDescription(clean(input.description())); g.setEventDate(input.eventDate()); g.setLocation(clean(input.location()));
        g.setAddress(clean(input.address())); g.setMinGiftAmount(input.minGiftAmount()); g.setMaxGiftAmount(input.maxGiftAmount());
        g.setStatus(GroupStatus.OPEN); g.setCreatedAt(Instant.now()); groups.save(g);
        ParticipantResponse organizer=input.participate()?addParticipant(g,g.getOrganizer(),input.giftSuggestions()):null;
        return new CreatedGroupResponse(view(g),"/api/v1/groups/"+g.getId()+"/participants",organizer);
    }
    public GroupResponse get(UUID id) { return view(group(id)); }
    @Transactional
    public GroupResponse update(UUID userId,UUID id,UpdateGroupRequest input) {
        SecretGroup g=lockedOwned(userId,id);
        g.setName(input.name().strip());
        g.setDescription(clean(input.description())); g.setEventDate(input.eventDate());
        g.setLocation(clean(input.location())); g.setAddress(clean(input.address())); g.setMinGiftAmount(input.minGiftAmount()); g.setMaxGiftAmount(input.maxGiftAmount());
        return view(g);
    }
    @Transactional
    public ParticipantResponse join(UUID userId,UUID id,ParticipantRequest input) {
        return addParticipant(lockedOpen(id),users.findById(userId).orElseThrow(GroupService::notFound),input.giftSuggestions());
    }
    private ParticipantResponse addParticipant(SecretGroup g,AppUser user,String suggestions) {
        if(participants.existsByGroupIdAndUserId(g.getId(),user.getId()))
            throw error("ALREADY_PARTICIPATING","Você já participa deste grupo.");
        if(participants.countByGroupId(g.getId())>=200) throw error("PARTICIPANT_LIMIT","O grupo atingiu o limite de 200 participantes.");
        Participant p=new Participant(); p.setGroup(g); p.setUser(user); p.setGiftSuggestions(clean(suggestions));
        p.setCreatedAt(Instant.now()); participants.save(p); return ApiMapper.participant(p);
    }
    public GroupResponse admin(UUID userId,UUID id) { return view(owned(userId,id)); }
    public MyGroupsResponse mine(UUID userId) {
        return new MyGroupsResponse(groups.findByOrganizerIdOrderByCreatedAtDesc(userId).stream().map(this::view).toList(),
                groups.findParticipating(userId).stream().map(this::view).toList());
    }
    public List<ParticipantResponse> listParticipants(UUID userId,UUID id) {
        owned(userId,id); return participants.findByGroupIdOrderById(id).stream().map(ApiMapper::participant).toList();
    }
    public ParticipantResponse participation(UUID userId,UUID groupId) {
        return ApiMapper.participant(ownParticipant(userId,groupId));
    }
    @Transactional
    public ParticipantResponse updateParticipation(UUID userId,UUID groupId,ParticipantRequest input) {
        locked(groupId); // Mesma coordenação de remoção/sorteio, sem mudar a composição do grupo.
        Participant participant=ownParticipant(userId,groupId);
        participant.setGiftSuggestions(clean(input.giftSuggestions()));
        return ApiMapper.participant(participant);
    }
    @Transactional
    public void removeParticipant(UUID userId,UUID groupId,Long participantId) {
        lockedOwnedOpen(userId,groupId); Participant p=participant(groupId,participantId);
        restrictions.deleteForParticipant(groupId,participantId); participants.delete(p);
    }
    public List<RestrictionResponse> listRestrictions(UUID userId,UUID id) {
        owned(userId,id); return restrictions.findByGroupIdOrderById(id).stream().map(ApiMapper::restriction).toList();
    }
    @Transactional
    public RestrictionResponse addRestriction(UUID userId,UUID id,RestrictionRequest input) {
        SecretGroup g=lockedOwnedOpen(userId,id);
        Participant source=participant(id,input.sourceId()); Participant target=participant(id,input.targetId());
        if(input.sourceId().equals(input.targetId())) throw new BusinessException(HttpStatus.BAD_REQUEST,"SELF_RESTRICTION","Autosorteio já é proibido.");
        if(restrictions.existsByGroupIdAndSourceIdAndTargetId(id,input.sourceId(),input.targetId()))
            throw error("DUPLICATE_RESTRICTION","Restrição já cadastrada.");
        DrawRestriction r=new DrawRestriction(); r.setGroup(g); r.setSource(source); r.setTarget(target);
        return ApiMapper.restriction(restrictions.save(r));
    }
    @Transactional
    public void removeRestriction(UUID userId,UUID id,Long restrictionId) {
        lockedOwnedOpen(userId,id);
        restrictions.delete(restrictions.findByIdAndGroupId(restrictionId,id).orElseThrow(GroupService::notFound));
    }
    @Transactional
    public GroupResponse draw(UUID userId,UUID id) {
        SecretGroup g=lockedOwnedOpen(userId,id);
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
    public IndividualResultResponse individual(UUID userId,UUID groupId) {
        Participant p=ownParticipant(userId,groupId);
        SecretGroup g=p.getGroup(); RecipientResponse recipient=null;
        if(g.getStatus()==GroupStatus.DRAWN) {
            Participant target=results.findByGroupIdAndSourceId(g.getId(),p.getId()).orElseThrow(()->new IllegalStateException("Resultado ausente")).getTarget();
            recipient=new RecipientResponse(target.getUser().getName(),target.getGiftSuggestions());
        }
        return new IndividualResultResponse(g.getStatus(),view(g),recipient);
    }
    private GroupResponse view(SecretGroup g) {
        return ApiMapper.group(g,participants.countByGroupId(g.getId()));
    }
    private SecretGroup group(UUID id) { return groups.findById(id).orElseThrow(GroupService::notFound); }
    private SecretGroup owned(UUID userId,UUID id) { return authorize(userId,group(id)); }
    private SecretGroup lockedOwned(UUID userId,UUID id) { return authorize(userId,locked(id)); }
    private SecretGroup authorize(UUID userId,SecretGroup g) {
        if(!g.getOrganizer().getId().equals(userId)) throw new BusinessException(HttpStatus.FORBIDDEN,"FORBIDDEN","Acesso não autorizado para este grupo.");
        return g;
    }
    private SecretGroup lockedOwnedOpen(UUID userId,UUID id) {
        SecretGroup g=lockedOwned(userId,id); requireOpen(g); return g;
    }
    private void requireOpen(SecretGroup g) {
        if(g.getStatus()!=GroupStatus.OPEN) throw error("GROUP_DRAWN","O sorteio já foi realizado.");
    }
    private SecretGroup locked(UUID id) { return groups.findLockedById(id).orElseThrow(GroupService::notFound); }
    private SecretGroup lockedOpen(UUID id) {
        SecretGroup g=locked(id);
        requireOpen(g);
        return g;
    }
    private Participant participant(UUID groupId,Long id) { return participants.findByIdAndGroupId(id,groupId).orElseThrow(GroupService::notFound); }
    private Participant ownParticipant(UUID userId,UUID groupId) {
        group(groupId);
        return participants.findByGroupIdAndUserId(groupId,userId).orElseThrow(()->new BusinessException(HttpStatus.FORBIDDEN,"NOT_PARTICIPATING","Você não participa deste grupo."));
    }
    private static BusinessException notFound() { return new BusinessException(HttpStatus.NOT_FOUND,"NOT_FOUND","Recurso não encontrado."); }
    private static BusinessException error(String code,String message) { return new BusinessException(HttpStatus.CONFLICT,code,message); }
    private static String clean(String value) { return value==null||value.isBlank()?null:value.strip(); }
}
