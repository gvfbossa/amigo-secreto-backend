package br.com.bws.amigosecreto.application.service;
import org.springframework.stereotype.Component;
import java.nio.charset.StandardCharsets;
import java.security.*;
import java.util.*;
@Component
public class TokenService {
    private final SecureRandom random;
    public TokenService(SecureRandom random) { this.random=random; }
    public String generate() {
        byte[] bytes=new byte[32]; random.nextBytes(bytes);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }
    public UUID publicId() {
        return new UUID(random.nextLong(),random.nextLong());
    }
    public String hash(String token) {
        try { return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(token.getBytes(StandardCharsets.UTF_8))); }
        catch(NoSuchAlgorithmException e) { throw new IllegalStateException("SHA-256 indisponível",e); }
    }
}
