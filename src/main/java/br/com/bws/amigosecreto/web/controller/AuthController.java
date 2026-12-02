package br.com.bws.amigosecreto.web.controller;

import br.com.bws.amigosecreto.application.dto.ApiDtos.*;
import br.com.bws.amigosecreto.application.service.*;
import br.com.bws.amigosecreto.config.*;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import jakarta.servlet.http.*;
import jakarta.validation.Valid;
import org.springframework.http.*;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.web.csrf.*;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/auth")
public class AuthController {
    private final AuthService auth;
    private final SessionCookies cookies;
    private final CookieCsrfTokenRepository csrf;
    private final LoginRateLimiter limiter;
    private final TokenService tokens;
    public AuthController(AuthService auth,SessionCookies cookies,CookieCsrfTokenRepository csrf,LoginRateLimiter limiter,TokenService tokens) {
        this.auth=auth; this.cookies=cookies; this.csrf=csrf; this.limiter=limiter; this.tokens=tokens;
    }
    @GetMapping("/csrf")
    @Operation(summary="Obter proteção CSRF",description="Cookie HttpOnly e token mascarado em JSON; enviar token somente no header X-CSRF-TOKEN de mutações. withCredentials obrigatório.")
    public CsrfResponse csrf(@Parameter(hidden=true) CsrfToken token) { return new CsrfResponse(token.getHeaderName(),token.getToken()); }
    @PostMapping("/register") @ResponseStatus(HttpStatus.CREATED)
    @Operation(summary="Cadastrar conta e iniciar sessão",description="E-mail não verificado. Cookie persistente HttpOnly; nenhuma credencial no JSON. Exige CSRF inclusive antes do login.")
    public AuthResponse register(@Valid @RequestBody RegisterRequest input,HttpServletRequest request,HttpServletResponse response) {
        return establish(auth.register(input,cookies.read(request)),request,response);
    }
    @PostMapping("/login")
    @Operation(summary="Autenticar e iniciar nova sessão",description="Rotaciona sessão e CSRF. Erro genérico para e-mail/senha incorretos.")
    public AuthResponse login(@Valid @RequestBody LoginRequest input,HttpServletRequest request,HttpServletResponse response) {
        limiter.check(tokens.hash(input.email()),request.getRemoteAddr());
        return establish(auth.login(input,cookies.read(request)),request,response);
    }
    private AuthResponse establish(AuthService.IssuedSession issued,HttpServletRequest request,HttpServletResponse response) {
        cookies.set(response,issued.secret(),issued.response().expiresAt()); csrf.saveToken(null,request,response); return issued.response();
    }
    @GetMapping("/me") @SecurityRequirement(name="sessionCookie")
    @Operation(summary="Consultar usuário e validar sessão",description="401 para sessão ausente, expirada ou revogada.")
    public AuthResponse me(@AuthenticationPrincipal AccessPrincipal principal) { return auth.me(principal); }
    @PutMapping("/me") @SecurityRequirement(name="sessionCookie")
    @Operation(summary="Atualizar meu nome e e-mail",description="Dados globais da própria conta; ambos obrigatórios. Mantém sessão, expiração absoluta e CSRF. E-mail normalizado, único e não verificado.")
    public AuthResponse updateMe(@AuthenticationPrincipal AccessPrincipal principal,@Valid @RequestBody UpdateProfileRequest input) {
        return auth.updateMe(principal,input);
    }
    @PostMapping("/logout") @ResponseStatus(HttpStatus.NO_CONTENT) @SecurityRequirement(name="sessionCookie")
    @Operation(summary="Revogar a sessão atual",description="Exige CSRF; revoga no servidor e remove cookies. Não altera outras sessões/dispositivos.")
    public void logout(@AuthenticationPrincipal AccessPrincipal principal,HttpServletRequest request,HttpServletResponse response) {
        auth.logout(principal); cookies.clear(response); csrf.saveToken(null,request,response);
    }
}
