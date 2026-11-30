package portal_voluntario;

import jakarta.persistence.EntityManager;
import jakarta.persistence.EntityManagerFactory;
import java.math.BigDecimal;
import java.time.OffsetDateTime;
import org.hibernate.SessionFactory;
import org.hibernate.stat.Statistics;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;
import portal_voluntario.domain.*;
import portal_voluntario.repository.*;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

/** Listagens não fazem uma consulta por item (N+1), e as listagens administrativas têm versão paginada. */
@SpringBootTest(properties = "spring.jpa.properties.hibernate.generate_statistics=true")
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Transactional
class ConsultasEficientesTests {
    @Autowired MockMvc mvc;
    @Autowired EntityManager em;
    @Autowired EntityManagerFactory emf;
    @Autowired UsuarioRepository usuarios;
    @Autowired GrupoRegulamentoRepository grupos;
    @Autowired OportunidadeRepository oportunidades;
    @Autowired InscricaoRepository inscricoes;
    Usuario admin;

    @BeforeEach
    void preparar() {
        GrupoRegulamento ensino = grupos.save(new GrupoRegulamento(CategoriaEixo.ENSINO, new BigDecimal("100")));
        admin = usuarios.save(new Usuario("Admin", "admin@consultas.test", "senha", null, Role.ADMINISTRADOR));
        for (int i = 0; i < 6; i++) {
            Usuario organizador = usuarios.save(new Usuario("Org " + i, "org" + i + "@consultas.test", "senha", null, Role.ORGANIZADOR));
            Usuario estudante = usuarios.save(new Usuario("Est " + i, "est" + i + "@consultas.test", "senha", null, Role.ESTUDANTE));
            OffsetDateTime inicio = OffsetDateTime.now().plusDays(i + 1);
            Oportunidade oportunidade = oportunidades.save(new Oportunidade("Atividade " + i, "Descrição", new BigDecimal("2"), 10,
                    inicio, inicio.plusHours(2), ensino, organizador));
            inscricoes.save(new Inscricao(estudante, oportunidade));
        }
        em.flush();
        em.clear();
    }

    Statistics estatisticas() {
        Statistics statistics = emf.unwrap(SessionFactory.class).getStatistics();
        statistics.clear();
        return statistics;
    }

    @Test
    void catalogoUsaQuantidadeFixaDeConsultas() throws Exception {
        Statistics statistics = estatisticas();
        mvc.perform(get("/api/v1/oportunidades"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(6))
                .andExpect(jsonPath("$[0].totalInscritos").value(1))
                .andExpect(jsonPath("$[0].organizadorNome").value("Org 0"));
        // 1 consulta com organizador e eixo + 1 contagem agrupada, independentemente do número de itens.
        assertThat(statistics.getPrepareStatementCount()).isLessThanOrEqualTo(2);
    }

    @Test
    void catalogoPaginadoTambemNaoFazNMaisUm() throws Exception {
        Statistics statistics = estatisticas();
        mvc.perform(get("/api/v1/oportunidades/paginado").param("size", "4"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content.length()").value(4));
        // página + total + contagem agrupada
        assertThat(statistics.getPrepareStatementCount()).isLessThanOrEqualTo(3);
    }

    @Test
    void listagensAdministrativasPaginadas() throws Exception {
        var autenticado = jwt().jwt(token -> token.subject(admin.getEmail()))
                .authorities(new SimpleGrantedAuthority("ROLE_ADMINISTRADOR"));
        mvc.perform(get("/api/v1/admin/usuarios/paginado").param("size", "5").with(autenticado))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content.length()").value(5))
                .andExpect(jsonPath("$.page.totalElements").value(13))
                .andExpect(jsonPath("$.content[0].nome").value("Admin"));
        mvc.perform(get("/api/v1/admin/submissoes-externas/paginado").with(autenticado))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.page.totalElements").value(0));
    }
}
