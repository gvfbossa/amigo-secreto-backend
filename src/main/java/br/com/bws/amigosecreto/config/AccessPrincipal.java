package br.com.bws.amigosecreto.config;
import java.util.UUID;
public record AccessPrincipal(UUID groupId, Long participantId, String tokenHash) {}
