package portal_voluntario.event;

import java.net.URI;
import org.springframework.context.event.EventListener;
import org.springframework.http.HttpHeaders;
import org.springframework.stereotype.Component;
import org.springframework.web.servlet.support.ServletUriComponentsBuilder;

/** Adiciona {@code Location: <uri-da-requisição>/{id}} à resposta de criação. */
@Component
public class RecursoCriadoListener {

    @EventListener
    public void adicionarLocation(RecursoCriadoEvent evento) {
        URI uri = ServletUriComponentsBuilder.fromCurrentRequestUri()
                .path("/{id}")
                .buildAndExpand(evento.id())
                .toUri();
        evento.response().setHeader(HttpHeaders.LOCATION, uri.toASCIIString());
    }
}
