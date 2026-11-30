package portal_voluntario;

import java.math.BigDecimal;
import java.time.OffsetDateTime;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.RequestPostProcessor;
import org.springframework.transaction.annotation.Transactional;
import portal_voluntario.domain.*;
import portal_voluntario.repository.*;

import static org.hamcrest.Matchers.matchesPattern;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

/** Atributos desconhecidos, erros por campo, header Location (evento) e paginação. */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Transactional
class FuncionalidadesApiTests {
    @Autowired MockMvc mvc;
    @Autowired UsuarioRepository usuarios;
    @Autowired GrupoRegulamentoRepository grupos;
    @Autowired OportunidadeRepository oportunidades;
    Usuario organizador;
    GrupoRegulamento ensino;

    @BeforeEach
    void preparar() {
        ensino = grupos.save(new GrupoRegulamento(CategoriaEixo.ENSINO, new BigDecimal("100")));
        organizador = usuarios.save(new Usuario("Organizador", "organizador@func.test", "senha", null, Role.ORGANIZADOR));
    }

    RequestPostProcessor organizador() {
        return jwt().jwt(token -> token.subject(organizador.getEmail()))
                .authorities(new SimpleGrantedAuthority("ROLE_ORGANIZADOR"));
    }

    String dados(String extra) {
        OffsetDateTime inicio = OffsetDateTime.now().plusDays(1);
        return """
                {"titulo":"Curso","descricao":"Descrição","cargaHoraria":2,
                 "vagas":5,"grupoHorasId":%d,"dataInicio":"%s","dataFim":"%s"%s}
                """.formatted(ensino.getId(), inicio, inicio.plusHours(2), extra);
    }

    void criar(String titulo, int dias) {
        OffsetDateTime inicio = OffsetDateTime.now().plusDays(dias);
        oportunidades.save(new Oportunidade(titulo, "Descrição", new BigDecimal("2"), 5,
                inicio, inicio.plusHours(2), ensino, organizador));
    }

    @Test
    void atributoDesconhecidoRetorna400ComNomeDoCampo() throws Exception {
        mvc.perform(post("/api/v1/auth/login").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"a@b.test\",\"senha\":\"12345678\",\"admin\":true}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.detail").value("Atributo desconhecido: admin"))
                .andExpect(jsonPath("$.erros[0].campo").value("admin"));
    }

    @Test
    void jsonMalFormadoRetorna400() throws Exception {
        mvc.perform(post("/api/v1/auth/login").contentType(MediaType.APPLICATION_JSON).content("{\"email\":"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.detail").value("Corpo da requisição inválido ou mal formatado"));
    }

    @Test
    void beanValidationListaErrosPorCampo() throws Exception {
        mvc.perform(post("/api/v1/auth/registrar").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"nome\":\"\",\"email\":\"invalido\",\"senha\":\"x\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.detail").value("Confira os campos informados"))
                .andExpect(jsonPath("$.erros[?(@.campo == 'email')]").exists())
                .andExpect(jsonPath("$.erros[?(@.campo == 'nome')]").exists());
    }

    @Test
    void criacaoPublicaEventoQuePreencheLocation() throws Exception {
        mvc.perform(post("/api/v1/oportunidades").with(organizador())
                        .contentType(MediaType.APPLICATION_JSON).content(dados("")))
                .andExpect(status().isCreated())
                .andExpect(header().string("Location", matchesPattern(".*/api/v1/oportunidades/\\d+$")));
    }

    @Test
    void catalogoPaginadoRespeitaFiltrosTamanhoEOrdenacao() throws Exception {
        criar("Alfa", 3);
        criar("Beta", 1);
        criar("Gama", 2);

        mvc.perform(get("/api/v1/oportunidades/paginado").param("page", "0").param("size", "2"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content.length()").value(2))
                .andExpect(jsonPath("$.content[0].titulo").value("Beta"))
                .andExpect(jsonPath("$.page.totalElements").value(3))
                .andExpect(jsonPath("$.page.totalPages").value(2));

        mvc.perform(get("/api/v1/oportunidades/paginado").param("page", "1").param("size", "2"))
                .andExpect(jsonPath("$.content.length()").value(1))
                .andExpect(jsonPath("$.content[0].titulo").value("Alfa"));

        mvc.perform(get("/api/v1/oportunidades/paginado").param("page", "0").param("sort", "titulo,desc"))
                .andExpect(jsonPath("$.content[0].titulo").value("Gama"));

        mvc.perform(get("/api/v1/oportunidades/paginado").param("page", "0").param("busca", "bet"))
                .andExpect(jsonPath("$.page.totalElements").value(1));
    }

    @Test
    void ordenacaoPorCampoDesconhecidoRetorna400() throws Exception {
        mvc.perform(get("/api/v1/oportunidades/paginado").param("page", "0").param("sort", "organizador.senha"))
                .andExpect(status().isBadRequest());
    }

    @Test
    void catalogoSemPaginacaoContinuaRetornandoLista() throws Exception {
        criar("Alfa", 1);
        mvc.perform(get("/api/v1/oportunidades"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].titulo").value("Alfa"));
    }
}
