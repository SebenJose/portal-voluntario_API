package portal_voluntario.service;

import org.springframework.data.domain.Pageable;

import org.springframework.data.domain.PageRequest;

import org.springframework.data.domain.Page;

import portal_voluntario.exception.RecursoNaoEncontradoException;
import portal_voluntario.exception.RegraNegocioException;

import java.util.List;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import portal_voluntario.api.dto.UsuarioResponse;
import portal_voluntario.domain.Role;
import portal_voluntario.domain.Usuario;
import portal_voluntario.repository.UsuarioRepository;

@Service
public class AdminUsuarioService {
    private final UsuarioRepository usuarios;
    public AdminUsuarioService(UsuarioRepository usuarios) { this.usuarios = usuarios; }

    @Transactional(readOnly = true)
    public List<UsuarioResponse> listar() {
        return usuarios.findAll(Sort.by("nome", "id")).stream().map(UsuarioResponse::from).toList();
    }

    @Transactional(readOnly = true)
    public Page<UsuarioResponse> listar(Pageable pageable) {
        return usuarios.findAll(PageRequest.of(pageable.getPageNumber(), Math.min(pageable.getPageSize(), 100),
                Sort.by("nome", "id"))).map(UsuarioResponse::from);
    }

    @Transactional
    public UsuarioResponse definirAtivo(Long id, boolean ativo, String emailAtual) {
        List<Usuario> administradores = usuarios.findAdministradoresForUpdate();
        Usuario usuario = usuarios.findByIdForUpdate(id)
                .orElseThrow(() -> new RecursoNaoEncontradoException("Usuário não encontrado"));
        if (!ativo && usuario.getEmail().equalsIgnoreCase(emailAtual)) {
            throw new RegraNegocioException("Você não pode desativar sua própria conta");
        }
        if (!ativo && usuario.isAtivo() && usuario.getRole() == Role.ADMINISTRADOR
                && administradores.stream().filter(Usuario::isAtivo).count() <= 1) {
            throw new RegraNegocioException("É necessário manter um administrador ativo");
        }
        usuario.definirAtivo(ativo);
        return UsuarioResponse.from(usuario);
    }
}
