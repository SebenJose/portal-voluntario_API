package portal_voluntario.service;

import portal_voluntario.exception.NaoAutenticadoException;
import portal_voluntario.exception.RegraNegocioException;

import java.time.Instant;
import java.util.Locale;
import java.util.Optional;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import portal_voluntario.api.dto.AuthResponse;
import portal_voluntario.api.dto.AdminUserRequest;
import portal_voluntario.api.dto.LoginRequest;
import portal_voluntario.api.dto.RegisterRequest;
import portal_voluntario.api.dto.UsuarioResponse;
import portal_voluntario.domain.Role;
import portal_voluntario.domain.Usuario;
import portal_voluntario.repository.UsuarioRepository;
import portal_voluntario.security.JwtService;
import portal_voluntario.security.JwtService.IssuedToken;
import portal_voluntario.security.JwtService.RefreshValido;
import portal_voluntario.security.LimitadorTentativas;
import portal_voluntario.domain.SessaoRefresh;
import portal_voluntario.repository.SessaoRefreshRepository;
import portal_voluntario.exception.MuitasTentativasException;
import org.springframework.security.core.AuthenticationException;

@Service
public class AuthService {

    private final UsuarioRepository usuarioRepository;
    private final PasswordEncoder passwordEncoder;
    private final AuthenticationManager authenticationManager;
    private final JwtService jwtService;
    private final SessaoRefreshRepository sessoes;
    private final LimitadorTentativas limitador;

    public AuthService(
            UsuarioRepository usuarioRepository,
            PasswordEncoder passwordEncoder,
            AuthenticationManager authenticationManager,
            JwtService jwtService,
            SessaoRefreshRepository sessoes,
            LimitadorTentativas limitador) {
        this.sessoes = sessoes;
        this.limitador = limitador;
        this.usuarioRepository = usuarioRepository;
        this.passwordEncoder = passwordEncoder;
        this.authenticationManager = authenticationManager;
        this.jwtService = jwtService;
    }

    @Transactional
    public UsuarioResponse registrar(RegisterRequest request) {
        String email = normalizarEmail(request.email());
        if (usuarioRepository.existsByEmailIgnoreCase(email)) {
            throw new RegraNegocioException("E-mail já cadastrado");
        }

        String matriculaRa = normalizarMatricula(request.matriculaRa());
        if (matriculaRa != null && usuarioRepository.existsByMatriculaRa(matriculaRa)) {
            throw new RegraNegocioException("Matrícula/RA já cadastrado");
        }

        Usuario usuario = new Usuario(
                request.nome().trim(), email, passwordEncoder.encode(request.senha()),
                matriculaRa, Role.ESTUDANTE);
        return UsuarioResponse.from(usuarioRepository.save(usuario));
    }

    @Transactional
    public UsuarioResponse criarUsuario(AdminUserRequest request) {
        String email = normalizarEmail(request.email());
        if (usuarioRepository.existsByEmailIgnoreCase(email)) {
            throw new RegraNegocioException("E-mail já cadastrado");
        }
        String matriculaRa = normalizarMatricula(request.matriculaRa());
        if (matriculaRa != null && usuarioRepository.existsByMatriculaRa(matriculaRa)) {
            throw new RegraNegocioException("Matrícula/RA já cadastrado");
        }
        Usuario usuario = new Usuario(
                request.nome().trim(), email, passwordEncoder.encode(request.senha()),
                matriculaRa, request.role());
        return UsuarioResponse.from(usuarioRepository.save(usuario));
    }

    /**
     * Autentica e abre uma sessão (um refresh token ativo por login/dispositivo).
     * Após {@code app.rate-limit.login-max-failures} falhas seguidas a conta fica bloqueada
     * temporariamente (429), mesmo com tentativas vindas de IPs diferentes.
     */
    @Transactional
    public Sessao entrar(LoginRequest request) {
        String email = normalizarEmail(request.email());
        long bloqueio = limitador.bloqueioConta(email);
        if (bloqueio > 0) {
            throw new MuitasTentativasException(
                    "Muitas tentativas de login. Aguarde " + bloqueio + " segundos e tente novamente");
        }
        try {
            authenticationManager.authenticate(new UsernamePasswordAuthenticationToken(email, request.senha()));
        } catch (AuthenticationException exception) {
            limitador.registrarFalhaLogin(email);
            throw exception;
        }
        limitador.registrarSucessoLogin(email);
        Usuario usuario = usuarioRepository.findByEmailIgnoreCase(email)
                .orElseThrow(() -> new NaoAutenticadoException("Credenciais inválidas"));
        sessoes.deleteExpiradas(usuario.getId(), Instant.now());
        return emitirSessao(usuario);
    }

    /**
     * Rotação do refresh token: a sessão apresentada é apagada e outra é criada.
     * Um refresh token com assinatura válida cuja sessão já não existe foi <b>reutilizado</b>
     * (provável roubo): todas as sessões e access tokens da conta são invalidados.
     */
    @Transactional(noRollbackFor = NaoAutenticadoException.class)
    public Sessao renovar(String refreshToken) {
        RefreshValido refresh = jwtService.validarRefresh(refreshToken)
                .orElseThrow(() -> new NaoAutenticadoException("Sessão expirada. Entre novamente."));
        Usuario usuario = usuarioRepository.findByIdForUpdate(refresh.usuarioId())
                .orElseThrow(() -> new NaoAutenticadoException("Sessão expirada. Entre novamente."));
        SessaoRefresh sessao = sessoes.findById(refresh.sessaoId())
                .filter(atual -> atual.getUsuario().getId().equals(usuario.getId()))
                .orElse(null);
        if (sessao == null) {
            encerrarTodas(usuario);
            throw new NaoAutenticadoException("Sessão encerrada por segurança. Entre novamente.");
        }
        sessoes.delete(sessao);
        return emitirSessao(usuario);
    }

    /**
     * Encerra as sessões do titular identificado pelo access token ou pelo refresh token:
     * apaga os refresh tokens e incrementa a versão da credencial, invalidando os access tokens.
     */
    @Transactional
    public void sair(String emailAutenticado, String refreshToken) {
        Optional.ofNullable(emailAutenticado)
                .flatMap(usuarioRepository::findByEmailIgnoreCase)
                .or(() -> jwtService.validarRefresh(refreshToken)
                        .flatMap(refresh -> usuarioRepository.findById(refresh.usuarioId())))
                .ifPresent(this::encerrarTodas);
    }

    private void encerrarTodas(Usuario usuario) {
        sessoes.deleteAllByUsuarioId(usuario.getId());
        usuario.encerrarSessoes();
    }

    private Sessao emitirSessao(Usuario usuario) {
        IssuedToken access = jwtService.issue(usuario);
        IssuedToken refresh = jwtService.issueRefresh(usuario);
        sessoes.save(new SessaoRefresh(refresh.id(), usuario, refresh.expiresAt()));
        return new Sessao(
                new AuthResponse(access.value(), "Bearer", access.expiresAt(), UsuarioResponse.from(usuario)),
                refresh);
    }

    public record Sessao(AuthResponse resposta, IssuedToken refreshToken) {
    }

    private String normalizarEmail(String email) {
        return email.trim().toLowerCase(Locale.ROOT);
    }

    private String normalizarMatricula(String matriculaRa) {
        if (matriculaRa == null || matriculaRa.isBlank()) {
            return null;
        }
        return matriculaRa.trim();
    }
}
