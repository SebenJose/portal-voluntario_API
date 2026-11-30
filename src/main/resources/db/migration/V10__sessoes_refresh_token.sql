-- Uma linha por refresh token ativo (um por dispositivo/login).
-- Na renovação a linha é trocada por outra (rotação); reapresentar um token já trocado
-- é tratado como roubo e encerra todas as sessões da conta.
CREATE TABLE sessoes_refresh (
    id VARCHAR(36) PRIMARY KEY,
    usuario_id BIGINT NOT NULL REFERENCES usuarios(id) ON DELETE CASCADE,
    criada_em TIMESTAMPTZ NOT NULL,
    expira_em TIMESTAMPTZ NOT NULL
);

CREATE INDEX ix_sessoes_refresh_usuario ON sessoes_refresh (usuario_id);
