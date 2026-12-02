package br.com.bws.amigosecreto.config;
import java.util.UUID;
public record AccessPrincipal(UUID userId,String sessionHash) {
    @Override public String toString() { return "AccessPrincipal[userId="+userId+"]"; }
}
