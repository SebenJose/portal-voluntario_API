package portal_voluntario;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Sobe um PostgreSQL 16 real (Testcontainers + {@code @ServiceConnection}), aplica todas as migrações
 * Flyway e deixa o Hibernate validar o mapeamento ({@code ddl-auto=validate}), como em produção.
 * Os demais testes usam H2 por velocidade; este garante que o SQL das migrações e as entidades batem.
 * É ignorado automaticamente quando não há Docker disponível.
 */
@Testcontainers(disabledWithoutDocker = true)
@SpringBootTest(properties = {
        "spring.flyway.enabled=true",
        "spring.jpa.hibernate.ddl-auto=validate",
        "spring.datasource.driver-class-name=org.postgresql.Driver"})
@ActiveProfiles("test")
class MigracoesPostgresTests {

    @Container
    @ServiceConnection
    static PostgreSQLContainer postgres = new PostgreSQLContainer("postgres:16-alpine");

    @Autowired JdbcTemplate jdbc;

    @Test
    void todasAsMigracoesSaoAplicadasEOMapeamentoJpaEhValido() {
        Integer pendentesOuFalhas = jdbc.queryForObject(
                "select count(*) from flyway_schema_history where success = false", Integer.class);
        String ultima = jdbc.queryForObject(
                "select version from flyway_schema_history where version is not null order by installed_rank desc limit 1",
                String.class);
        assertThat(pendentesOuFalhas).isZero();
        assertThat(ultima).isEqualTo("10");
        assertThat(jdbc.queryForObject("select count(*) from sessoes_refresh", Integer.class)).isZero();
    }
}
