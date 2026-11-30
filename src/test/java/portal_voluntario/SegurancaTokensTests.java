package portal_voluntario;

import com.jayway.jsonpath.JsonPath;
import jakarta.servlet.http.Cookie;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;
import portal_voluntario.api.AuthController;
import portal_voluntario.domain.Role;
import portal_voluntario.domain.Usuario;
import portal_voluntario.repository.UsuarioRepository;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

/** Access token, refresh token em cookie HttpOnly, rotação e logout. */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Transactional
class SegurancaTokensTests {
    @Autowired MockMvc mvc;
    @Autowired UsuarioRepository usuarios;
    @Autowired PasswordEncoder encoder;

    @BeforeEach
    void preparar() {
        usuarios.save(new Usuario("Pessoa", "pessoa@tokens.test", encoder.encode("senha-segura-123"), null, Role.ESTUDANTE));
    }

    MockHttpServletResponse login() throws Exception {
        return mvc.perform(post("/api/v1/auth/login").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"pessoa@tokens.test\",\"senha\":\"senha-segura-123\"}"))
                .andExpect(status().isOk())
                .andReturn().getResponse();
    }

    static String accessToken(MockHttpServletResponse response) throws Exception {
        return JsonPath.read(response.getContentAsString(), "$.accessToken");
    }

    @Test
    void loginGravaRefreshTokenEmCookieHttpOnlyEForaDoCorpo() throws Exception {
        MockHttpServletResponse response = login();
        Cookie cookie = response.getCookie(AuthController.REFRESH_COOKIE);
        assertThat(cookie).isNotNull();
        assertThat(cookie.isHttpOnly()).isTrue();
        assertThat(cookie.getPath()).isEqualTo("/api/v1/auth");
        assertThat(cookie.getMaxAge()).isPositive();
        assertThat(response.getHeader("Set-Cookie")).contains("SameSite=Strict");
        assertThat(response.getContentAsString()).doesNotContain(cookie.getValue());
    }

    @Test
    void refreshTrocaCookieValidoPorNovoParDeTokens() throws Exception {
        MockHttpServletResponse sessao = login();
        Cookie refresh = sessao.getCookie(AuthController.REFRESH_COOKIE);

        MockHttpServletResponse renovado = mvc.perform(post("/api/v1/auth/refresh").cookie(refresh))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.tokenType").value("Bearer"))
                .andExpect(jsonPath("$.usuario.email").value("pessoa@tokens.test"))
                .andExpect(cookie().httpOnly(AuthController.REFRESH_COOKIE, true))
                .andReturn().getResponse();

        assertThat(accessToken(renovado)).isNotEqualTo(accessToken(sessao));
        assertThat(renovado.getCookie(AuthController.REFRESH_COOKIE).getValue()).isNotEqualTo(refresh.getValue());
        mvc.perform(get("/api/v1/conta").header("Authorization", "Bearer " + accessToken(renovado)))
                .andExpect(status().isOk());
    }

    @Test
    void refreshJaUsadoEhReusoEEncerraTodasAsSessoes() throws Exception {
        MockHttpServletResponse sessao = login();
        Cookie primeiro = sessao.getCookie(AuthController.REFRESH_COOKIE);
        MockHttpServletResponse renovado = mvc.perform(post("/api/v1/auth/refresh").cookie(primeiro))
                .andExpect(status().isOk()).andReturn().getResponse();
        Cookie segundo = renovado.getCookie(AuthController.REFRESH_COOKIE);

        // Reapresentar o token já trocado indica roubo: 401 e todas as sessões caem.
        mvc.perform(post("/api/v1/auth/refresh").cookie(primeiro))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.detail").value("Sessão encerrada por segurança. Entre novamente."));
        mvc.perform(post("/api/v1/auth/refresh").cookie(segundo)).andExpect(status().isUnauthorized());
        mvc.perform(get("/api/v1/conta").header("Authorization", "Bearer " + accessToken(renovado)))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void loginsEmDispositivosDiferentesTemSessoesIndependentes() throws Exception {
        Cookie celular = login().getCookie(AuthController.REFRESH_COOKIE);
        Cookie notebook = login().getCookie(AuthController.REFRESH_COOKIE);
        mvc.perform(post("/api/v1/auth/refresh").cookie(celular)).andExpect(status().isOk());
        mvc.perform(post("/api/v1/auth/refresh").cookie(notebook)).andExpect(status().isOk());
    }

    @Test
    void tokenNaoCarregaEmailEUsaIdComoSubject() throws Exception {
        String access = accessToken(login());
        String payload = new String(java.util.Base64.getUrlDecoder().decode(access.split("\\.")[1]),
                java.nio.charset.StandardCharsets.UTF_8);
        Usuario pessoa = usuarios.findByEmailIgnoreCase("pessoa@tokens.test").orElseThrow();
        assertThat(payload).doesNotContain("pessoa@tokens.test").contains("\"sub\":\"" + pessoa.getId() + "\"");
        mvc.perform(get("/api/v1/conta").header("Authorization", "Bearer " + access))
                .andExpect(status().isOk()).andExpect(jsonPath("$.email").value("pessoa@tokens.test"));
    }

    @Test
    void refreshSemCookieOuComAccessTokenEhRecusado() throws Exception {
        String access = accessToken(login());
        mvc.perform(post("/api/v1/auth/refresh")).andExpect(status().isUnauthorized());
        mvc.perform(post("/api/v1/auth/refresh").cookie(new Cookie(AuthController.REFRESH_COOKIE, access)))
                .andExpect(status().isUnauthorized());
        mvc.perform(post("/api/v1/auth/refresh").cookie(new Cookie(AuthController.REFRESH_COOKIE, "lixo")))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void refreshTokenNaoServeComoAccessToken() throws Exception {
        Cookie refresh = login().getCookie(AuthController.REFRESH_COOKIE);
        mvc.perform(get("/api/v1/conta").header("Authorization", "Bearer " + refresh.getValue()))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void logoutComCookieInvalidaTokensEApagaCookie() throws Exception {
        MockHttpServletResponse sessao = login();
        String access = accessToken(sessao);
        Cookie refresh = sessao.getCookie(AuthController.REFRESH_COOKIE);

        mvc.perform(post("/api/v1/auth/logout").cookie(refresh))
                .andExpect(status().isNoContent())
                .andExpect(cookie().maxAge(AuthController.REFRESH_COOKIE, 0));

        mvc.perform(get("/api/v1/conta").header("Authorization", "Bearer " + access))
                .andExpect(status().isUnauthorized());
        mvc.perform(post("/api/v1/auth/refresh").cookie(refresh)).andExpect(status().isUnauthorized());
    }

    @Test
    void logoutComBearerTambemEncerraSessao() throws Exception {
        String access = accessToken(login());
        mvc.perform(post("/api/v1/auth/logout").header("Authorization", "Bearer " + access))
                .andExpect(status().isNoContent());
        mvc.perform(get("/api/v1/conta").header("Authorization", "Bearer " + access))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void logoutAnonimoEhIdempotente() throws Exception {
        mvc.perform(post("/api/v1/auth/logout")).andExpect(status().isNoContent());
    }
}
