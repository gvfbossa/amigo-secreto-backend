package br.com.bws.amigosecreto.config;

import jakarta.servlet.http.*;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.env.Environment;
import org.springframework.http.*;
import org.springframework.stereotype.Component;
import java.time.*;

/** Cookies host-only: nunca ampliar Domain para os demais subdomínios. */
@Component
public class SessionCookies {
    private final boolean secure;
    private final Clock clock;
    public SessionCookies(@Value("${app.cookie-secure:false}") boolean secure,Clock clock,Environment environment) {
        if(environment.matchesProfiles("container") && !secure) throw new IllegalArgumentException("Container exige cookies Secure");
        this.secure=secure; this.clock=clock;
    }
    public String sessionName() { return secure?"__Host-noel-session":"noel-session"; }
    public String csrfName() { return secure?"__Host-noel-csrf":"noel-csrf"; }
    public boolean secure() { return secure; }
    public String read(HttpServletRequest request) {
        String value=null;
        if(request.getCookies()!=null) for(Cookie cookie:request.getCookies()) if(sessionName().equals(cookie.getName())) {
            if(value!=null) return null; // Cookies duplicados/ambíguos não autenticam.
            value=cookie.getValue();
        }
        return value;
    }
    public void set(HttpServletResponse response,String secret,Instant expiry) {
        response.addHeader(HttpHeaders.SET_COOKIE,base(secret).maxAge(Duration.between(clock.instant(),expiry)).build().toString());
    }
    public void clear(HttpServletResponse response) { response.addHeader(HttpHeaders.SET_COOKIE,base("").maxAge(Duration.ZERO).build().toString()); }
    private ResponseCookie.ResponseCookieBuilder base(String value) {
        return ResponseCookie.from(sessionName(),value).httpOnly(true).secure(secure).sameSite("Lax").path("/");
    }
}
