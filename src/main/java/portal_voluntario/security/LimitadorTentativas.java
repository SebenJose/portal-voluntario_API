package portal_voluntario.security;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;
import portal_voluntario.config.properties.PortalProperties;
import portal_voluntario.config.properties.PortalProperties.RateLimit;

/**
 * Proteção contra força bruta, em memória (adequada para uma instância; em várias instâncias o
 * ideal é mover os contadores para um armazenamento compartilhado ou para o proxy/API gateway).
 * <ul>
 *   <li><b>Por IP</b>: janela fixa de 1 minuto nas rotas públicas de autenticação.</li>
 *   <li><b>Por conta</b>: após N falhas seguidas de login, a conta fica bloqueada por alguns minutos,
 *   mesmo que as tentativas venham de IPs diferentes. Um login bem-sucedido zera o contador.</li>
 * </ul>
 */
@Component
public class LimitadorTentativas {
    private static final int LIMITE_ENTRADAS = 50_000;

    private final RateLimit config;
    private final Clock clock;
    private final Map<String, Janela> porIp = new ConcurrentHashMap<>();
    private final Map<String, Falhas> porConta = new ConcurrentHashMap<>();

    @Autowired
    public LimitadorTentativas(PortalProperties properties) {
        this(properties.rateLimit(), Clock.systemUTC());
    }

    LimitadorTentativas(RateLimit config, Clock clock) {
        this.config = config;
        this.clock = clock;
    }

    /** Registra uma requisição do IP; devolve quantos segundos esperar quando o limite foi excedido (0 = liberado). */
    public long consumirIp(String ip) {
        if (!config.enabled()) {
            return 0;
        }
        Instant agora = clock.instant();
        limparSeNecessario(agora);
        Janela janela = porIp.compute(ip, (chave, atual) ->
                atual == null || !agora.isBefore(atual.fim()) ? new Janela(agora.plusSeconds(60), 1) : atual.mais());
        return janela.total() > config.authRequestsPerMinute()
                ? Math.max(1, Duration.between(agora, janela.fim()).toSeconds()) : 0;
    }

    /** Segundos restantes de bloqueio da conta (0 = liberada). */
    public long bloqueioConta(String email) {
        if (!config.enabled()) {
            return 0;
        }
        Falhas falhas = porConta.get(chave(email));
        Instant agora = clock.instant();
        return falhas == null || falhas.bloqueadaAte() == null || !agora.isBefore(falhas.bloqueadaAte())
                ? 0 : Math.max(1, Duration.between(agora, falhas.bloqueadaAte()).toSeconds());
    }

    public void registrarFalhaLogin(String email) {
        if (!config.enabled()) {
            return;
        }
        Instant agora = clock.instant();
        limparSeNecessario(agora);
        porConta.compute(chave(email), (chave, atual) -> {
            int total = atual == null || (atual.bloqueadaAte() != null && !agora.isBefore(atual.bloqueadaAte()))
                    ? 1 : atual.total() + 1;
            Instant bloqueio = total >= config.loginMaxFailures()
                    ? agora.plus(Duration.ofMinutes(config.loginLockMinutes())) : null;
            return new Falhas(total, bloqueio, agora);
        });
    }

    public void registrarSucessoLogin(String email) {
        porConta.remove(chave(email));
    }

    private static String chave(String email) {
        return email == null ? "" : email.trim().toLowerCase(Locale.ROOT);
    }

    private void limparSeNecessario(Instant agora) {
        if (porIp.size() > LIMITE_ENTRADAS) {
            porIp.values().removeIf(janela -> !agora.isBefore(janela.fim()));
        }
        if (porConta.size() > LIMITE_ENTRADAS) {
            Instant corte = agora.minus(Duration.ofMinutes(config.loginLockMinutes()));
            porConta.values().removeIf(falhas -> falhas.ultima().isBefore(corte));
        }
    }

    private record Janela(Instant fim, int total) {
        Janela mais() {
            return new Janela(fim, total + 1);
        }
    }

    private record Falhas(int total, Instant bloqueadaAte, Instant ultima) {
    }
}
