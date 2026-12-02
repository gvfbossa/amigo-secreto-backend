package br.com.bws.amigosecreto.config;

import br.com.bws.amigosecreto.application.exception.ApiError;
import br.com.bws.amigosecreto.application.service.PublicRateLimiter;
import br.com.bws.amigosecreto.application.service.PublicRateLimiter.Operation;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.servlet.*;
import jakarta.servlet.http.*;
import org.springframework.web.filter.OncePerRequestFilter;
import org.springframework.web.util.UrlPathHelper;
import java.io.IOException;

/** Executado antes de ler JSON e autenticar tokens, depois do CORS. */
public class PublicRateLimitFilter extends OncePerRequestFilter {
    private final PublicRateLimiter limiter;
    private final ObjectMapper mapper;
    public PublicRateLimitFilter(PublicRateLimiter limiter,ObjectMapper mapper) { this.limiter=limiter; this.mapper=mapper; }
    @Override
    protected void doFilterInternal(HttpServletRequest request,HttpServletResponse response,FilterChain chain)
            throws IOException,ServletException {
        String path=UrlPathHelper.defaultInstance.getPathWithinApplication(request);
        Operation operation=null;
        if("POST".equals(request.getMethod())) {
            if(path.equals("/api/v1/auth/register")) operation=Operation.REGISTER;
            else if(path.equals("/api/v1/groups")) operation=Operation.CREATE;
            else if(path.matches("/api/v1/groups/[^/]+/participants")) operation=Operation.JOIN;
        } else if("GET".equals(request.getMethod()) && path.matches("/api/v1/groups/[^/]+/result")) operation=Operation.RESULT;
        if(operation!=null && !limiter.allow(operation,request.getRemoteAddr())) {
            response.setStatus(429); response.setContentType("application/json");
            response.setHeader("Retry-After",Long.toString(limiter.retrySeconds()));
            mapper.writeValue(response.getOutputStream(),ApiError.of(429,"RATE_LIMITED","Muitas requisições. Aguarde antes de tentar novamente."));
            return;
        }
        chain.doFilter(request,response);
    }
}
