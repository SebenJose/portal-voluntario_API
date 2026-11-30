package portal_voluntario.service;

import portal_voluntario.repository.projection.TotalPorOportunidade;

import org.springframework.data.domain.PageImpl;

import java.util.stream.Collectors;

import java.util.Map;

import org.springframework.security.access.prepost.PreAuthorize;

import portal_voluntario.exception.AcessoNegadoException;
import portal_voluntario.exception.NaoAutenticadoException;
import portal_voluntario.exception.RecursoNaoEncontradoException;
import portal_voluntario.exception.RegraNegocioException;
import portal_voluntario.exception.RequisicaoInvalidaException;

import portal_voluntario.repository.InscricaoRepository;
import java.util.List;
import java.util.Locale;
import java.util.ArrayList;
import jakarta.persistence.criteria.Predicate;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import portal_voluntario.domain.CategoriaEixo;
import portal_voluntario.domain.Modalidade;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import portal_voluntario.api.dto.OportunidadeRequest;
import portal_voluntario.api.dto.OportunidadeResponse;
import portal_voluntario.domain.GrupoRegulamento;
import portal_voluntario.domain.Oportunidade;
import portal_voluntario.domain.Role;
import portal_voluntario.domain.Usuario;
import portal_voluntario.repository.GrupoRegulamentoRepository;
import portal_voluntario.repository.OportunidadeRepository;

@Service
public class OportunidadeService {

    private final InscricaoRepository inscricaoRepository;
    private final OportunidadeRepository oportunidadeRepository;
    private final GrupoRegulamentoRepository grupoRepository;
    private final UsuarioAtual usuarioAtual;

    public OportunidadeService(
            OportunidadeRepository oportunidadeRepository,
            GrupoRegulamentoRepository grupoRepository,
            UsuarioAtual usuarioAtual, InscricaoRepository inscricaoRepository) {
        this.inscricaoRepository = inscricaoRepository;
        this.oportunidadeRepository = oportunidadeRepository;
        this.grupoRepository = grupoRepository;
        this.usuarioAtual = usuarioAtual;
    }

    @Transactional(readOnly = true)
    public List<OportunidadeResponse> listar(String busca, CategoriaEixo categoriaEixo, Long organizadorId) {
        return respostas(oportunidadeRepository.findAll(filtros(busca, categoriaEixo, organizadorId), Sort.by("dataInicio", "id")));
    }

    /** Mesma consulta do catálogo, paginada. Ordenação só por campos simples conhecidos; tamanho máximo 100. */
    @Transactional(readOnly = true)
    public Page<OportunidadeResponse> listar(String busca, CategoriaEixo categoriaEixo, Long organizadorId,
            Pageable pageable) {
        for (Sort.Order ordem : pageable.getSort()) {
            if (!CAMPOS_ORDENAVEIS.contains(ordem.getProperty())) {
                throw new RequisicaoInvalidaException("Ordenação inválida: " + ordem.getProperty() + ". Use " + String.join(", ", CAMPOS_ORDENAVEIS));
            }
        }
        Pageable limitado = PageRequest.of(pageable.getPageNumber(), Math.min(pageable.getPageSize(), 100),
                pageable.getSort().getOrderFor("id") == null ? pageable.getSort().and(Sort.by("id")) : pageable.getSort());
        Page<Oportunidade> pagina = oportunidadeRepository.findAll(filtros(busca, categoriaEixo, organizadorId), limitado);
        return new PageImpl<>(respostas(pagina.getContent()), pagina.getPageable(), pagina.getTotalElements());
    }

    private static final List<String> CAMPOS_ORDENAVEIS = List.of("id", "titulo", "dataInicio", "dataFim", "vagas");

    private Specification<Oportunidade> filtros(String busca, CategoriaEixo categoriaEixo, Long organizadorId) {
        return (root, query, cb) -> {
            List<Predicate> filtros = new ArrayList<>();
            if (busca != null && !busca.isBlank()) {
                String termo = busca.trim().toLowerCase(Locale.ROOT)
                        .replace("!", "!!").replace("%", "!%").replace("_", "!_");
                String padrao = "%" + termo + "%";
                filtros.add(cb.or(
                        cb.like(cb.lower(root.get("titulo")), padrao, '!'),
                        cb.like(cb.lower(root.get("descricao")), padrao, '!')));
            }
            if (categoriaEixo != null) {
                filtros.add(cb.equal(root.get("grupoHoras").get("categoriaEixo"), categoriaEixo));
            }
            if (organizadorId != null) {
                filtros.add(cb.equal(root.get("organizador").get("id"), organizadorId));
            }
            return cb.and(filtros.toArray(Predicate[]::new));
        };
    }

    @Transactional(readOnly = true)
    public OportunidadeResponse buscar(Long id) {
        return resposta(obterOportunidade(id));
    }

    @Transactional
    public OportunidadeResponse criar(OportunidadeRequest request, Authentication authentication) {
        validarPeriodo(request);
        validarInicioFuturo(request);
        validarLocal(request);
        Usuario organizador = usuarioAtual.obter(authentication);
        GrupoRegulamento grupo = obterGrupo(request.grupoHorasId());
        Oportunidade oportunidade = new Oportunidade(
                request.titulo().trim(), request.descricao().trim(), request.cargaHoraria(),
                request.vagas(), request.dataInicio(), request.dataFim(), grupo, organizador);
        oportunidade.definirLocal(request.modalidade(), normalizar(request.localAtividade()), normalizar(request.linkParticipacao()));
        return resposta(oportunidadeRepository.save(oportunidade));
    }

    @PreAuthorize("@autorizacao.gereOportunidade(#id, authentication)")
    @Transactional
    public OportunidadeResponse atualizar(
            Long id, OportunidadeRequest request, Authentication authentication) {
        validarPeriodo(request);
        validarLocal(request);
        Oportunidade oportunidade = oportunidadeRepository.findByIdForUpdate(id)
                .orElseThrow(() -> new RecursoNaoEncontradoException("Oportunidade não encontrada"));

        if (oportunidade.isCancelada()) {
            throw new RegraNegocioException("Não é possível editar uma atividade cancelada");
        }
        if (!oportunidade.getDataInicio().isAfter(java.time.OffsetDateTime.now())) {
            throw new RegraNegocioException("Não é possível editar uma oportunidade já iniciada");
        }
        validarInicioFuturo(request);
        if (request.vagas() < inscricaoRepository.countByOportunidadeId(id)) {
            throw new RegraNegocioException("O número de vagas não pode ser menor que o de inscritos");
        }
        oportunidade.atualizar(
                request.titulo().trim(), request.descricao().trim(), request.cargaHoraria(),
                request.vagas(), request.dataInicio(), request.dataFim(), obterGrupo(request.grupoHorasId()));
        oportunidade.definirLocal(request.modalidade(), normalizar(request.localAtividade()), normalizar(request.linkParticipacao()));
        return resposta(oportunidade);
    }

    /** Converte uma lista contando os inscritos de todas as oportunidades em uma única consulta. */
    private List<OportunidadeResponse> respostas(List<Oportunidade> oportunidades) {
        if (oportunidades.isEmpty()) {
            return List.of();
        }
        Map<Long, Long> totais = inscricaoRepository.contarPorOportunidades(
                        oportunidades.stream().map(Oportunidade::getId).toList()).stream()
                .collect(Collectors.toMap(TotalPorOportunidade::getOportunidadeId, TotalPorOportunidade::getTotal));
        return oportunidades.stream()
                .map(oportunidade -> OportunidadeResponse.from(oportunidade, totais.getOrDefault(oportunidade.getId(), 0L)))
                .toList();
    }

    private OportunidadeResponse resposta(Oportunidade oportunidade) {
        return OportunidadeResponse.from(oportunidade, inscricaoRepository.countByOportunidadeId(oportunidade.getId()));
    }

    private void validarPeriodo(OportunidadeRequest request) {
        if (request.dataInicio() != null && request.dataFim() != null
                && !request.dataFim().isAfter(request.dataInicio())) {
            throw new RequisicaoInvalidaException("A data final deve ser posterior à inicial");
        }
    }

    private void validarInicioFuturo(OportunidadeRequest request) {
        if (!request.dataInicio().isAfter(java.time.OffsetDateTime.now())) {
            throw new RequisicaoInvalidaException("A oportunidade deve começar no futuro");
        }
    }

    private void validarLocal(OportunidadeRequest request) {
        boolean presencial = request.modalidade() == Modalidade.PRESENCIAL || request.modalidade() == Modalidade.HIBRIDO;
        boolean remoto = request.modalidade() == Modalidade.REMOTO || request.modalidade() == Modalidade.HIBRIDO;
        if (presencial && normalizar(request.localAtividade()) == null) {
            throw new RequisicaoInvalidaException("Informe o local da atividade presencial ou híbrida");
        }
        if (remoto && normalizar(request.linkParticipacao()) == null) {
            throw new RequisicaoInvalidaException("Informe o link de participação da atividade remota ou híbrida");
        }
        if (request.modalidade() == null && (normalizar(request.localAtividade()) != null || normalizar(request.linkParticipacao()) != null)) {
            throw new RequisicaoInvalidaException("Informe a modalidade da atividade");
        }
    }

    private String normalizar(String valor) { return valor == null || valor.isBlank() ? null : valor.trim(); }

    private Oportunidade obterOportunidade(Long id) {
        return oportunidadeRepository.findById(id)
                .orElseThrow(() -> new RecursoNaoEncontradoException("Oportunidade não encontrada"));
    }

    private GrupoRegulamento obterGrupo(Long id) {
        return grupoRepository.findById(id)
                .orElseThrow(() -> new RecursoNaoEncontradoException("Grupo de horas não encontrado"));
    }
}
