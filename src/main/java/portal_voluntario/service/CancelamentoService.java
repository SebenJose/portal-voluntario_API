package portal_voluntario.service;

import org.springframework.security.access.prepost.PreAuthorize;

import portal_voluntario.exception.AcessoNegadoException;
import portal_voluntario.exception.ApiException;
import portal_voluntario.exception.RecursoNaoEncontradoException;
import portal_voluntario.exception.RegraNegocioException;

import java.time.OffsetDateTime;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import portal_voluntario.api.dto.AvisosCancelamentoResponse;
import portal_voluntario.api.dto.OportunidadeResponse;
import portal_voluntario.domain.*;
import portal_voluntario.repository.*;

@Service
public class CancelamentoService {
    private final OportunidadeRepository oportunidades;
    private final InscricaoRepository inscricoes;
    private final UsuarioAtual usuarioAtual;

    public CancelamentoService(OportunidadeRepository oportunidades, InscricaoRepository inscricoes, UsuarioAtual usuarioAtual) {
        this.oportunidades = oportunidades;
        this.inscricoes = inscricoes;
        this.usuarioAtual = usuarioAtual;
    }

    @PreAuthorize("@autorizacao.gereOportunidade(#id, authentication)")
    @Transactional
    public OportunidadeResponse cancelar(Long id, String motivo, String email) {
        Oportunidade oportunidade = oportunidades.findByIdForUpdate(id).orElseThrow(this::naoEncontrada);
        Usuario responsavel = usuarioAtual.obter(email);
        if (oportunidade.isCancelada()) throw conflito("Esta atividade já foi cancelada");
        if (!oportunidade.getDataInicio().isAfter(OffsetDateTime.now())) {
            throw conflito("Só é possível cancelar atividades que ainda não começaram");
        }
        oportunidade.cancelar(motivo.trim(), responsavel);
        inscricoes.findAllByOportunidadeIdOrderByDataInscricaoAsc(id)
                .forEach(inscricao -> inscricao.marcarAvisoCancelamento(StatusEnvioEmail.PENDENTE));
        return OportunidadeResponse.from(oportunidade, inscricoes.countByOportunidadeId(id));
    }

    @PreAuthorize("@autorizacao.gereOportunidade(#id, authentication)")
    @Transactional(readOnly = true)
    public AvisosCancelamentoResponse avisos(Long id, String email) {
        Oportunidade oportunidade = oportunidades.findById(id).orElseThrow(this::naoEncontrada);
        return resumo(id);
    }

    @PreAuthorize("@autorizacao.gereOportunidade(#id, authentication)")
    @Transactional
    public AvisosCancelamentoResponse reenviarFalhos(Long id, String email) {
        Oportunidade oportunidade = oportunidades.findByIdForUpdate(id).orElseThrow(this::naoEncontrada);
        if (!oportunidade.isCancelada()) throw conflito("Esta atividade não está cancelada");
        inscricoes.findAllByOportunidadeIdOrderByDataInscricaoAsc(id).stream()
                .filter(inscricao -> inscricao.getStatusAvisoCancelamento() == StatusEnvioEmail.FALHOU)
                .forEach(inscricao -> inscricao.marcarAvisoCancelamento(StatusEnvioEmail.PENDENTE));
        return resumo(id);
    }

    private AvisosCancelamentoResponse resumo(Long id) {
        return new AvisosCancelamentoResponse(
                inscricoes.countByOportunidadeIdAndStatusAvisoCancelamento(id, StatusEnvioEmail.PENDENTE),
                inscricoes.countByOportunidadeIdAndStatusAvisoCancelamento(id, StatusEnvioEmail.ENVIADO),
                inscricoes.countByOportunidadeIdAndStatusAvisoCancelamento(id, StatusEnvioEmail.FALHOU));
    }
    private ApiException naoEncontrada() { return new RecursoNaoEncontradoException("Oportunidade não encontrada"); }
    private ApiException conflito(String motivo) { return new RegraNegocioException(motivo); }
}
