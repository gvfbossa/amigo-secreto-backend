package br.com.bws.amigosecreto.config;
import br.com.bws.amigosecreto.application.service.AuthService;
import jakarta.servlet.*;
import jakarta.servlet.http.*;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.filter.OncePerRequestFilter;
import java.io.IOException;
import java.util.List;
public class SessionAuthenticationFilter extends OncePerRequestFilter {
    private final AuthService auth;
    private final SessionCookies cookies;
    public SessionAuthenticationFilter(AuthService auth,SessionCookies cookies) { this.auth=auth; this.cookies=cookies; }
    @Override protected void doFilterInternal(HttpServletRequest request,HttpServletResponse response,FilterChain chain) throws IOException,ServletException {
        String secret=cookies.read(request);
        if(secret!=null) {
            var principal=auth.authenticate(secret);
            if(principal.isPresent()) SecurityContextHolder.getContext().setAuthentication(
                    new UsernamePasswordAuthenticationToken(principal.get(),null,List.of(new SimpleGrantedAuthority("ROLE_USER"))));
            else cookies.clear(response);
        }
        chain.doFilter(request,response);
    }
}
