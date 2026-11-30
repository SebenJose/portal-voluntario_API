package portal_voluntario;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import portal_voluntario.api.ApiExceptionHandler;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

/** Todos os erros seguem Problem Details, inclusive os gerados pelo Spring MVC e pelo Spring Security. */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class ErrosPadronizadosTests {
    @Autowired MockMvc mvc;

    @Test
    void parametroComTipoInvalidoRetornaProblemDetail() throws Exception {
        mvc.perform(get("/api/v1/oportunidades/abc"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status").value(400))
                .andExpect(jsonPath("$.detail").value("Valor inválido para id"));
        mvc.perform(get("/api/v1/oportunidades").param("categoriaEixo", "XYZ"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.erros[0].campo").value("categoriaEixo"));
    }

    @Test
    void tipoDeConteudoNaoSuportadoRetornaProblemDetail() throws Exception {
        mvc.perform(post("/api/v1/auth/login").contentType("text/plain").content("x"))
                .andExpect(status().isUnsupportedMediaType())
                .andExpect(jsonPath("$.detail").value("Tipo de conteúdo não suportado; envie application/json"));
    }

    @Test
    void naoAutenticadoNoFiltroDeSegurancaRetornaProblemDetailEMantemWwwAuthenticate() throws Exception {
        mvc.perform(get("/api/v1/conta"))
                .andExpect(status().isUnauthorized())
                .andExpect(header().exists("WWW-Authenticate"))
                .andExpect(jsonPath("$.status").value(401))
                .andExpect(jsonPath("$.detail").value("Autenticação necessária ou sessão expirada"));
    }

    @Test
    void violacaoDeIntegridadeViraConflito() {
        var resposta = new ApiExceptionHandler().integridade(new DataIntegrityViolationException("duplicado"));
        assertThat(resposta.getStatusCode()).isEqualTo(HttpStatus.CONFLICT);
        assertThat(resposta.getBody().getDetail()).contains("conflita com dados já existentes");
    }

    @Test
    void healthCheckEhPublico() throws Exception {
        mvc.perform(get("/actuator/health"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("UP"));
    }
}
