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
public class BearerTokenFilter extends OncePerRequestFilter {
    private final AuthService auth;
    public BearerTokenFilter(AuthService auth) { this.auth=auth; }
    @Override
    protected void doFilterInternal(HttpServletRequest request,HttpServletResponse response,FilterChain chain) throws ServletException,IOException {
        String header=request.getHeader("Authorization");
        if(header!=null && header.startsWith("Bearer ")) {
            boolean individual=request.getRequestURI().substring(request.getContextPath().length()).equals("/api/v1/me/result");
            auth.authenticate(header.substring(7),individual).ifPresent(principal-> {
                var authentication=new UsernamePasswordAuthenticationToken(principal,null,
                        List.of(new SimpleGrantedAuthority(individual?"ROLE_PARTICIPANT":"ROLE_ADMIN")));
                SecurityContextHolder.getContext().setAuthentication(authentication);
            });
        }
        chain.doFilter(request,response);
    }
}
