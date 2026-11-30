package portal_voluntario;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.transaction.annotation.Transactional;
import portal_voluntario.domain.Role;
import portal_voluntario.domain.Usuario;
import portal_voluntario.repository.UsuarioRepository;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

/** Proteção contra força bruta: bloqueio por conta e limite por IP nas rotas públicas de autenticação. */
@SpringBootTest(properties = {
        "app.rate-limit.auth-requests-per-minute=8",
        "app.rate-limit.login-max-failures=3",
        "app.rate-limit.login-lock-minutes=15"})
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Transactional
class LimiteTentativasTests {
    @Autowired MockMvc mvc;
    @Autowired UsuarioRepository usuarios;
    @Autowired PasswordEncoder encoder;

    // Os contadores ficam no bean (contexto compartilhado): cada teste usa e-mail e IPs próprios.
    @BeforeEach
    void preparar() {
        for (String nome : new String[] {"bloqueio", "reinicio", "ip"}) {
            usuarios.save(new Usuario(nome, nome + "@limite.test", encoder.encode("senha-correta-123"), null, Role.ESTUDANTE));
        }
    }

    MockHttpServletRequestBuilder login(String conta, String senha, String ip) {
        return post("/api/v1/auth/login").contentType(MediaType.APPLICATION_JSON)
                .content("{\"email\":\"" + conta + "@limite.test\",\"senha\":\"" + senha + "\"}")
                .with(request -> { request.setRemoteAddr(ip); return request; });
    }

    @Test
    void falhasSeguidasBloqueiamAContaMesmoComSenhaCorretaEDeOutroIp() throws Exception {
        for (int i = 0; i < 3; i++) {
            mvc.perform(login("bloqueio", "errada", "10.0.0." + i)).andExpect(status().isUnauthorized());
        }
        mvc.perform(login("bloqueio", "senha-correta-123", "10.0.0.99"))
                .andExpect(status().isTooManyRequests())
                .andExpect(jsonPath("$.detail").value(org.hamcrest.Matchers.startsWith("Muitas tentativas de login")));
    }

    @Test
    void loginCorretoZeraAsFalhas() throws Exception {
        mvc.perform(login("reinicio", "errada", "10.0.1.1")).andExpect(status().isUnauthorized());
        mvc.perform(login("reinicio", "errada", "10.0.1.1")).andExpect(status().isUnauthorized());
        mvc.perform(login("reinicio", "senha-correta-123", "10.0.1.1")).andExpect(status().isOk());
        mvc.perform(login("reinicio", "errada", "10.0.1.1")).andExpect(status().isUnauthorized());
        mvc.perform(login("reinicio", "senha-correta-123", "10.0.1.1")).andExpect(status().isOk());
    }

    @Test
    void ipQueExcedeOLimiteRecebe429ComRetryAfter() throws Exception {
        for (int i = 0; i < 8; i++) {
            mvc.perform(post("/api/v1/auth/recuperar-senha").contentType(MediaType.APPLICATION_JSON)
                            .content("{\"email\":\"x" + i + "@limite.test\"}")
                            .with(request -> { request.setRemoteAddr("10.9.9.9"); return request; }))
                    .andExpect(status().isAccepted());
        }
        mvc.perform(post("/api/v1/auth/recuperar-senha").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"y@limite.test\"}")
                        .with(request -> { request.setRemoteAddr("10.9.9.9"); return request; }))
                .andExpect(status().isTooManyRequests())
                .andExpect(header().exists("Retry-After"))
                .andExpect(jsonPath("$.status").value(429));
        // Outro IP continua liberado.
        mvc.perform(login("ip", "senha-correta-123", "10.9.9.10")).andExpect(status().isOk());
    }
}
