package portal_voluntario;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;
import portal_voluntario.domain.Role;
import portal_voluntario.domain.Usuario;
import portal_voluntario.repository.UsuarioRepository;

import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.httpBasic;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

/** Com o profile {@code basic}, a API aceita HTTP Basic e mantém as permissões por perfil. */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles({"test", "basic"})
@Transactional
class SegurancaBasicProfileTests {
    @Autowired MockMvc mvc;
    @Autowired UsuarioRepository usuarios;
    @Autowired PasswordEncoder encoder;

    @BeforeEach
    void preparar() {
        usuarios.save(new Usuario("Estudante", "estudante@basic.test", encoder.encode("senha-basic-123"), null, Role.ESTUDANTE));
    }

    @Test
    void credenciaisBasicDoBancoAutenticam() throws Exception {
        mvc.perform(get("/api/v1/conta").with(httpBasic("estudante@basic.test", "senha-basic-123")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.email").value("estudante@basic.test"));
    }

    @Test
    void semCredencialOuComSenhaErradaRetorna401() throws Exception {
        mvc.perform(get("/api/v1/conta")).andExpect(status().isUnauthorized());
        mvc.perform(get("/api/v1/conta").with(httpBasic("estudante@basic.test", "errada")))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void permissoesPorPerfilContinuamValendo() throws Exception {
        mvc.perform(get("/api/v1/admin/usuarios").with(httpBasic("estudante@basic.test", "senha-basic-123")))
                .andExpect(status().isForbidden());
    }
}
