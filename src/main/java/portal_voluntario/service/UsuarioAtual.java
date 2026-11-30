package portal_voluntario.service;

import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Component;
import portal_voluntario.domain.Usuario;
import portal_voluntario.exception.NaoAutenticadoException;
import portal_voluntario.repository.UsuarioRepository;

/** Resolve a entidade do usuário autenticado; ponto único para todos os services. */
@Component
public class UsuarioAtual {
    private final UsuarioRepository usuarios;

    public UsuarioAtual(UsuarioRepository usuarios) {
        this.usuarios = usuarios;
    }

    public Usuario obter(Authentication authentication) {
        return obter(authentication.getName());
    }

    public Usuario obter(String email) {
        return usuarios.findByEmailIgnoreCase(email)
                .orElseThrow(() -> new NaoAutenticadoException("Usuário não encontrado"));
    }
}
