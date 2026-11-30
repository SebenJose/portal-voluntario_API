package portal_voluntario.api;

import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import io.swagger.v3.oas.annotations.security.SecurityRequirements;

import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;
import java.time.Duration;
import portal_voluntario.config.properties.JwtProperties;
import org.springframework.http.HttpHeaders;
import org.springframework.http.ResponseCookie;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.CookieValue;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import portal_voluntario.api.dto.AuthResponse;
import portal_voluntario.api.dto.LoginRequest;
import portal_voluntario.api.dto.RegisterRequest;
import portal_voluntario.api.dto.UsuarioResponse;
import portal_voluntario.service.AuthService;
import portal_voluntario.service.AuthService.Sessao;

@Tag(name = "Autenticação", description = "Cadastro público de estudantes, login JWT, renovação por refresh token e logout.")
@RestController
@RequestMapping("/api/v1/auth")
public class AuthController {

    /** Nome do cookie HttpOnly que carrega o refresh token. */
    public static final String REFRESH_COOKIE = "refreshToken";
    private static final String REFRESH_COOKIE_PATH = "/api/v1/auth";

    private final AuthService authService;
    private final boolean cookieSeguro;

    public AuthController(AuthService authService, JwtProperties jwtProperties) {
        this.authService = authService;
        this.cookieSeguro = jwtProperties.refreshCookieSecure();
    }

    @PostMapping("/registrar")
    @ResponseStatus(HttpStatus.CREATED)
    @Operation(summary = "Cadastrar estudante",
            description = "Público. Cria somente o perfil ESTUDANTE; e-mail e matrícula não podem ser repetidos.")
    @SecurityRequirements
    @ApiResponse(responseCode = "409", ref = "#/components/responses/Conflito")
    @ApiResponse(responseCode = "201", description = "Operação concluída")
    public UsuarioResponse registrar(@Valid @RequestBody RegisterRequest request) {
        return authService.registrar(request);
    }

    @PostMapping("/login")
    @Operation(summary = "Entrar na conta",
            description = "Público. Retorna accessToken, validade e perfil para uma conta ativa e grava o refresh token "
                    + "no cookie HttpOnly `refreshToken` (path /api/v1/auth).")
    @SecurityRequirements
    @ApiResponse(responseCode = "401", ref = "#/components/responses/NaoAutenticado")
    @ApiResponse(responseCode = "200", description = "Operação concluída")
    public AuthResponse entrar(@Valid @RequestBody LoginRequest request, HttpServletResponse response) {
        return responder(authService.entrar(request), response);
    }

    @PostMapping("/refresh")
    @Operation(summary = "Renovar access token",
            description = "Público. Lê o refresh token do cookie HttpOnly `refreshToken`, devolve um novo accessToken "
                    + "e substitui o cookie por um novo refresh token (rotação). Reapresentar um refresh token já trocado encerra "
                    + "todas as sessões da conta (proteção contra roubo de token).")
    @SecurityRequirements
    @ApiResponse(responseCode = "401", ref = "#/components/responses/NaoAutenticado")
    @ApiResponse(responseCode = "200", description = "Operação concluída")
    public AuthResponse renovar(
            @CookieValue(name = REFRESH_COOKIE, required = false) String refreshToken,
            HttpServletResponse response) {
        return responder(authService.renovar(refreshToken), response);
    }

    @PostMapping("/logout")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @Operation(summary = "Sair da conta",
            description = "Identifica a conta pelo access token (Bearer) ou pelo cookie `refreshToken`, invalida todos "
                    + "os tokens já emitidos para ela e apaga o cookie. Sempre responde 204.")
    @SecurityRequirements
    @ApiResponse(responseCode = "204", description = "Sessão encerrada")
    public void sair(
            Authentication authentication,
            @CookieValue(name = REFRESH_COOKIE, required = false) String refreshToken,
            HttpServletResponse response) {
        String email = authentication == null || !authentication.isAuthenticated() ? null : authentication.getName();
        authService.sair(email, refreshToken);
        response.addHeader(HttpHeaders.SET_COOKIE, refreshCookie("", Duration.ZERO).toString());
    }

    private AuthResponse responder(Sessao sessao, HttpServletResponse response) {
        Duration validade = Duration.between(java.time.Instant.now(), sessao.refreshToken().expiresAt());
        response.addHeader(HttpHeaders.SET_COOKIE, refreshCookie(sessao.refreshToken().value(), validade).toString());
        return sessao.resposta();
    }

    private ResponseCookie refreshCookie(String valor, Duration validade) {
        return ResponseCookie.from(REFRESH_COOKIE, valor)
                .httpOnly(true)
                .secure(cookieSeguro)
                .sameSite("Strict")
                .path(REFRESH_COOKIE_PATH)
                .maxAge(validade)
                .build();
    }
}
