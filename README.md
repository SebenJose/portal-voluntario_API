# Portal Voluntário

Sistema web que centraliza as oportunidades de voluntariado e de atividades
complementares da UTFPR nos eixos Ensino, Pesquisa e Extensão. Organizadores
publicam atividades, registram a presença e emitem certificados em PDF com
código de verificação; estudantes se inscrevem, acompanham a agenda e o banco de
horas por eixo e enviam comprovantes de atividades externas; a administração
gerencia contas, define o limite de horas de cada eixo e avalia os comprovantes.

O repositório contém a **API REST** em Java/Spring Boot (raiz) e o **frontend**
em Next.js (pasta `frontend/`), que consome a API.

## Tecnologias

- **API**: Java 21, Spring Boot 4.1 (Web MVC, Data JPA, Validation, Mail, Actuator),
  Spring Security com OAuth2 Resource Server (JWT HS256) e segurança de método
  (`@PreAuthorize`), PostgreSQL 16, Flyway, springdoc OpenAPI/Swagger UI e Apache
  PDFBox (certificados em PDF).
- **Testes**: JUnit 5, MockMvc, Spring Security Test, H2, Testcontainers (PostgreSQL
  real para as migrações) e coleção Postman/Newman.
- **Frontend** (pasta `frontend/`): Next.js 16, React 19, TypeScript, Tailwind CSS 4 e Zod.

## Documentação

A documentação do projeto final (PDF) e os guias de cada funcionalidade ficam
em [`docs/`](docs/README.md).

## Requisitos

- Java 21
- Docker e Docker Compose
- Node.js 22.12 ou superior e pnpm (`corepack enable pnpm`), para o frontend

## Executar localmente

1. Inicie o PostgreSQL (detalhes em [Banco de dados](#banco-de-dados)):

   ```bash
   docker compose up -d postgres
   ```

2. Inicie a API com os dados fictícios de desenvolvimento. Ela fica em
   http://localhost:8080 e o Swagger em http://localhost:8080/swagger-ui.html:

   ```bash
   ./mvnw spring-boot:run -Dspring-boot.run.profiles=dev
   ```

3. Em outro terminal, configure e inicie o frontend:

   ```bash
   cd frontend
   cp .env.example .env.local
   openssl rand -base64 48   # cole o valor em SESSION_SECRET no .env.local
   pnpm install
   pnpm dev
   ```

4. Acesse http://localhost:3000 e entre com um dos
   [usuários iniciais](#usuários-iniciais-perfil-dev).

O perfil `dev` usa dados de demonstração e a senha compartilhada `password`.
Para rodar sem dados fictícios, veja
[Execução integrada sem dados fictícios](#execução-integrada-sem-dados-fictícios).

### Usuários iniciais (perfil `dev`)

Todos usam a senha `password`:

| Perfil | E-mail |
|---|---|
| ADMINISTRADOR | `admin@example.invalid` |
| ORGANIZADOR | `marina.organizadora@example.invalid`, `rafael.organizador@example.invalid` |
| ESTUDANTE | `ana.souza@example.invalid`, `bruno.lima@example.invalid`, `carla.mendes@example.invalid` |

Fora do perfil `dev`, o primeiro administrador é criado pelas variáveis
`BOOTSTRAP_ADMIN_*` (veja [Primeiro administrador](#primeiro-administrador)).

Em outros ambientes, configure pelo menos `JWT_SECRET` com 32 bytes ou mais,
as variáveis `DB_URL`, `DB_USERNAME` e `DB_PASSWORD`, e, quando necessário, as
variáveis `MAIL_*` e `FRONTEND_URL`. Fora do perfil `dev` não há senha padrão de
banco: sem `DB_PASSWORD` a API não inicia. As configurações são lidas por
`@ConfigurationProperties` validados (`JwtProperties`, `PortalProperties`), então
valores ausentes ou inválidos impedem a inicialização com uma mensagem clara.

O health check fica em `GET /actuator/health` (público, sem detalhes), com probes
`/actuator/health/liveness` e `/actuator/health/readiness`.

## Segurança e autenticação

A API é **stateless** e funciona como **OAuth2 Resource Server** com **JWT**
assinado em HS256 (`JWT_SECRET`). Senhas são armazenadas com **BCrypt**. O `sub`
do token é o **id** do usuário: o e-mail não circula dentro do JWT (cujo payload
é apenas Base64).

### Fluxo de tokens

| Etapa | Rota | O que acontece |
|---|---|---|
| Login | `POST /auth/login` | Retorna `accessToken` no corpo (válido por `JWT_EXPIRATION_MINUTES`, padrão 60) e grava o **refresh token** no cookie `refreshToken` |
| Uso | qualquer rota protegida | Envie `Authorization: Bearer <accessToken>` |
| Renovação | `POST /auth/refresh` | Lê o cookie `refreshToken` e devolve um novo `accessToken`; o refresh token é trocado a cada uso (rotação) |
| Logout | `POST /auth/logout` | Identifica a conta pelo Bearer **ou** pelo cookie, invalida todos os tokens emitidos e apaga o cookie (sempre 204) |

Cada login cria uma **sessão** (tabela `sessoes_refresh`, que guarda só o `jti` do
refresh token, nunca o token). Na renovação a sessão é apagada e outra é criada.
Se um refresh token **já trocado** for apresentado de novo, isso indica roubo:
a API encerra **todas** as sessões e access tokens da conta e responde 401.
Logins em dispositivos diferentes têm sessões independentes.

O **logout encerra a conta em todos os dispositivos** (decisão de projeto): apaga
todas as sessões e incrementa a versão da credencial.

**No frontend**, o servidor do Next.js guarda o refresh token da API junto da sessão
(o navegador recebe apenas o cookie `portal_session`, sem nenhum JWT). Quando faltar
menos de 60 s para o access token expirar, a sessão é renovada automaticamente via
`/auth/refresh` antes da chamada à API; requisições simultâneas compartilham uma única
renovação, evitando que a detecção de reuso derrube a sessão. Assim a sessão do
navegador dura até 8 h, mesmo com access tokens de 60 min. Se a API recusar o refresh,
a sessão local é encerrada e a pessoa volta para o login.

O cookie `refreshToken` é `HttpOnly` (inacessível ao JavaScript), `SameSite=Strict`,
restrito ao caminho `/api/v1/auth` e `Secure` fora do perfil `dev`
(`REFRESH_COOKIE_SECURE`). A validade padrão é de 7 dias (`JWT_REFRESH_EXPIRATION_DAYS`).
Cada token carrega a claim `tipo` (`access`/`refresh`): um refresh token não é
aceito como Bearer e um access token não é aceito em `/auth/refresh`.

Os tokens também carregam a `versao` da credencial da conta. Logout, troca ou
redefinição de senha e desativação da conta incrementam essa versão, o que invalida
imediatamente todos os access e refresh tokens anteriores.

### Perfis de acesso

O papel vem da claim `roles` do JWT e é convertido em `ROLE_<PERFIL>`:

| Perfil | Permissões principais |
|---|---|
| Público | Cadastro, login, refresh, logout, recuperação de senha, catálogo de oportunidades, grupos de regulamento e verificação de certificados |
| `ESTUDANTE` | Inscrever-se e cancelar inscrição, enviar comprovantes e submissões externas, painel de horas, certificados próprios |
| `ORGANIZADOR` | Publicar/editar/cancelar oportunidades próprias, listar inscritos, registrar presença, emitir, revogar e retificar certificados |
| `ADMINISTRADOR` | Tudo do organizador para qualquer atividade, gestão de usuários, regulamento, homologação de submissões e relatórios |

Sem token, rotas protegidas retornam **401**; com perfil insuficiente, **403**.
As regras **por perfil e rota** ficam em `security/SecurityConfig.java`. As regras
**por dono do recurso** usam segurança de método nos services:

```java
@PreAuthorize("@autorizacao.gereOportunidade(#oportunidadeId, authentication)")
public List<CertificadoGestaoResponse> emitir(Long oportunidadeId, ...)
```

O bean `Autorizacao` libera o ADMINISTRADOR e o ORGANIZADOR responsável pela
atividade (edição, inscritos, presença, certificados, cancelamento e exportação).

### Proteção contra força bruta

| Proteção | Padrão | Variável |
|---|---|---|
| Requisições por minuto, por IP, em `POST /auth/login`, `/registrar`, `/refresh`, `/recuperar-senha` e `/redefinir-senha` | 60 | `RATE_LIMIT_AUTH_PER_MINUTE` |
| Falhas seguidas de login que bloqueiam a conta (mesmo vindas de IPs diferentes) | 5 | `RATE_LIMIT_LOGIN_MAX_FAILURES` |
| Duração do bloqueio da conta (minutos) | 15 | `RATE_LIMIT_LOGIN_LOCK_MINUTES` |

Ao exceder, a API responde **429** com `Retry-After`. Os contadores ficam em memória
(uma instância). Como o frontend Next.js chama a API pelo servidor, todas as pessoas
usuárias compartilham o IP dele: ajuste o limite por IP ao volume esperado ou aplique-o
no proxy reverso (com `server.forward-headers-strategy=native` a API usa o IP real).

### Alternando para HTTP Basic (profile `basic`)

Para testes manuais rápidos, a autenticação pode ser trocada por **HTTP Basic**,
mantendo os mesmos usuários do banco e as mesmas permissões (uso em desenvolvimento):

```bash
./mvnw spring-boot:run -Dspring-boot.run.profiles=dev,basic
curl -u admin@example.invalid:password http://localhost:8080/api/v1/conta
```

### CORS

Somente a origem `FRONTEND_URL` (padrão `http://localhost:3000`) é aceita em
`/api/**`, com credenciais habilitadas para o envio do cookie de refresh e o header
`Location` exposto.

## Principais rotas

A API usa o prefixo `/api/v1`.

- `POST /auth/registrar` e `POST /auth/login`
- `POST /auth/refresh` e `POST /auth/logout`
- `POST /auth/recuperar-senha` e `POST /auth/redefinir-senha`
- `GET /conta` e `PATCH /conta/senha`
- `GET /admin/usuarios`, `POST /admin/usuarios` e `PATCH /admin/usuarios/{id}/ativacao`
- `GET /oportunidades`, `GET /oportunidades/paginado` e `POST /oportunidades`
- `POST /oportunidades/{id}/cancelamento`
- `GET /oportunidades/{id}/cancelamento/avisos` e `POST /oportunidades/{id}/cancelamento/avisos`
- `POST /oportunidades/{id}/inscricoes`
- `GET /inscricoes/minhas`
- `POST /submissoes-externas`
- `GET /dashboard/horas`
- `GET /grupos-regulamento`
- `PUT /admin/grupos-regulamento/{categoria}`
- `GET /admin/submissoes-externas` e `PATCH /admin/submissoes-externas/{id}`
- `GET /admin/submissoes-externas/{id}/revisoes` e `GET /submissoes-externas/{id}/revisoes`
- `POST /documentos`, `GET /documentos/{id}` e `DELETE /documentos/{id}`
- `GET /certificados/meus` e `GET /certificados/{codigo}/pdf`
- `GET /certificados/verificar/{codigo}` (público)
- `POST /oportunidades/{id}/certificados/emitir`
- `POST /oportunidades/{id}/certificados/{registroId}/revogar`
- `POST /oportunidades/{id}/certificados/{registroId}/retificar`
- `GET /certificados/{codigo}/historico`
- `GET /oportunidades/{id}/inscricoes/exportacao`
- `GET /admin/relatorios/banco-horas` e `GET /admin/relatorios/banco-horas/exportacao`

As rotas protegidas usam `Authorization: Bearer <token>`.

## Documentação interativa

Com a API iniciada, abra http://localhost:8080/swagger-ui.html para consultar e
testar as operações. Faça login em `POST /api/v1/auth/login`, copie o `accessToken`
e cole em **Authorize**, sem o prefixo `Bearer`. A interface informa permissões,
regras, corpos JSON e formatos dos arquivos; o token não é persistido ao recarregar.

A especificação fica em `/v3/api-docs` (JSON) e `/v3/api-docs.yaml` (YAML).
A documentação vem habilitada no perfil `dev` e **desabilitada nos demais** (para não
expor o mapa da API em produção); use `API_DOCS_ENABLED=true` para habilitá-la.
Consulte o [guia OpenAPI e Swagger](docs/api/openapi-e-swagger.md) para mais detalhes.

## Banco de dados

O sistema usa **PostgreSQL 16**. Para desenvolvimento, o `compose.yaml` sobe um
contêiner com volume persistente na porta 5432:

```bash
docker compose up -d postgres
```

| Configuração | Valor padrão (local) | Variável para trocar |
|---|---|---|
| URL | `jdbc:postgresql://localhost:5432/portal_voluntario` | `DB_URL` |
| Usuário | `portal_voluntario` | `DB_USERNAME` |
| Senha | `portal_voluntario_dev` (somente no perfil `dev`) | `DB_PASSWORD` |

O contêiner usa os mesmos valores, que podem ser alterados com `POSTGRES_DB`,
`POSTGRES_USER` e `POSTGRES_PASSWORD`. Fora do perfil `dev` não há senha
padrão: sem `DB_PASSWORD` a API não inicia. Para usar outro PostgreSQL, crie o
banco e o usuário e informe as três variáveis `DB_*`.

Não é preciso criar tabelas manualmente. Ao iniciar, o **Flyway** aplica as
migrações de `src/main/resources/db/migration` (V1 a V10) e o Hibernate apenas
valida o mapeamento (`ddl-auto=validate`). O perfil `dev` também carrega os dados
de demonstração de `src/main/resources/db/mockdata` (V900 a V902); os demais
perfis começam com o banco vazio.

## Filtros de consulta

`GET /api/v1/oportunidades` aceita parâmetros opcionais combináveis:

- `busca`: trecho do título ou descrição, sem diferenciar maiúsculas/minúsculas;
- `categoriaEixo`: `ENSINO`, `PESQUISA` ou `EXTENSAO`;
- `organizadorId`: identificador do organizador.

Exemplo: `/api/v1/oportunidades?busca=curso&categoriaEixo=ENSINO`.
Sem filtros, retorna todas as oportunidades, ordenadas por início e ID.

### Paginação

As listagens administrativas também têm versão paginada:
`GET /api/v1/admin/usuarios/paginado` e `GET /api/v1/admin/submissoes-externas/paginado`.

`GET /api/v1/oportunidades/paginado` aceita os mesmos filtros e mais `page`
(a partir de 0), `size` (padrão 10, máximo 100) e `sort` (`id`, `titulo`,
`dataInicio`, `dataFim` ou `vagas`, com `,asc`/`,desc`). Exemplo:
`/api/v1/oportunidades/paginado?page=0&size=5&sort=titulo,asc&categoriaEixo=ENSINO`.

```json
{ "content": [ ... ], "page": { "size": 5, "number": 0, "totalElements": 12, "totalPages": 3 } }
```

### Criação de recursos

`POST /oportunidades` e `POST /documentos` respondem **201** com o header
`Location` apontando para o recurso criado. O header é preenchido por um evento
de aplicação (`RecursoCriadoEvent` + `RecursoCriadoListener`).

### Tratamento de erros

Os erros seguem o formato **Problem Details** (RFC 9457). O campo `detail` traz a
mensagem para o usuário e, em erros de validação, `erros` lista o problema de cada
campo para quem desenvolve:

```json
{ "status": 400, "detail": "Confira os campos informados",
  "erros": [ { "campo": "email", "mensagem": "deve ser um endereço de e-mail bem formado" } ] }
```

Atributos que não existem no recurso são recusados com **400**
(`"detail": "Atributo desconhecido: <nome>"`), assim como JSON malformado.
O mesmo formato vale para os erros do próprio Spring (parâmetro com tipo inválido,
405, 415, rota inexistente), para os 401/403 do Spring Security, para o 429 do
limite de tentativas e para conflitos de unicidade no banco (409).

Os services lançam **exceções de domínio** (`RecursoNaoEncontradoException`,
`RegraNegocioException`, `RequisicaoInvalidaException`, `AcessoNegadoException`...)
sem conhecer HTTP; o `ApiExceptionHandler` (que estende
`ResponseEntityExceptionHandler`) converte cada uma no status adequado.

`GET /api/v1/oportunidades/{id}/inscricoes?status=PRESENTE` filtra participantes
por `INSCRITO`, `PRESENTE` ou `AUSENTE`. A consulta continua restrita ao
organizador responsável ou administrador. Sem `status`, retorna todos os inscritos.
Valores de enum inválidos retornam HTTP 400.

## Publicação e administração

Organizadores publicam e editam oportunidades em `/organizacao` no frontend.
A API exige início futuro, término posterior ao início e carga horária com até
duas casas decimais. A edição usa o mesmo bloqueio das inscrições, não permite
reduzir vagas abaixo do número de inscritos e recusa atividades já iniciadas.
Somente o responsável ou um administrador pode editar uma oportunidade.

O [cancelamento de atividades](docs/funcionalidades/cancelamento-de-atividades.md) exige motivo
e início futuro, preserva as inscrições e enfileira avisos por e-mail. Atividades
canceladas ficam identificadas no catálogo e no histórico e saem da agenda.
O gestor acompanha os envios e pode reenviar apenas as falhas em `/organizacao`.

O contrato inclui `modalidade` (`PRESENCIAL`, `REMOTO`, `HIBRIDO`),
`localAtividade` e `linkParticipacao`. Presenciais exigem local; remotas exigem
link HTTP/HTTPS; híbridas exigem ambos. O link é público no catálogo.
As migrações preservam oportunidades antigas sem essas informações; a interface
solicita o preenchimento ao editar, sem inventar dados para os registros antigos.

Administradores acessam `/administracao` para configurar os tetos por eixo e
avaliar certificados externos. `PUT /api/v1/admin/grupos-regulamento/ENSINO`
recebe, por exemplo, `{"limiteMaximoHoras": 100}`. As categorias também incluem
`PESQUISA` e `EXTENSAO`. A operação cria o eixo ausente ou atualiza o limite
preservando seu ID e as referências de atividades existentes. O limite deve
ser positivo, ter até cinco dígitos inteiros e duas casas decimais.

A [revisão de comprovantes](docs/funcionalidades/revisao-de-comprovantes.md) recebe, por exemplo,
`{"statusValidacao":"APROVADA","justificativa":"Comprovante conferido","versaoEsperada":0}`.
Todos os campos são obrigatórios; a situação também aceita `REJEITADA`.
Cada mudança preserva decisão anterior, responsável, data e justificativa no
histórico consultável pelo estudante titular e pela administração. Versões
desatualizadas e repetição da decisão atual retornam HTTP 409.
A aprovação altera o banco de horas do estudante; a rejeição retira as horas
do cálculo. Submissões antigas sem eixo não podem ser aprovadas. Links de
documentos e certificados devem usar HTTP/HTTPS sem credenciais na URL.
Erros de negócio incluem a explicação no campo `detail` da resposta.

## Contas e recuperação de acesso

A área `/administracao` lista e cria usuários e permite ativar/desativar contas.
O histórico é preservado. Um administrador não pode desativar a própria conta,
e a API mantém pelo menos um administrador ativo. O perfil de uma conta existente
não é alterado por essa operação. O cadastro público continua criando estudantes.

`POST /auth/recuperar-senha` recebe `{"email":"pessoa@example.org"}` e retorna
HTTP 202 com o mesmo corpo vazio para contas existentes, inativas e desconhecidas.
Uma conta ativa recebe por e-mail um token aleatório válido por 30 minutos,
armazenado somente como hash e limitado a um envio por minuto por conta.
O link utiliza `/redefinir-senha#token=...`, mantendo o segredo fora dos logs de
acesso HTTP. Configure `FRONTEND_URL` e SMTP para entregar as mensagens; falhas de
envio geram aviso no log sem expor conta ou token na resposta. Se o SMTP falhar,
a transação é desfeita: o link anterior continua válido até expirar e uma nova
tentativa pode ser feita imediatamente, sem consumir o intervalo de um minuto.

`POST /auth/redefinir-senha` recebe `token` e `novaSenha`. O token tem uso único.
`PATCH /conta/senha` recebe `senhaAtual` e `novaSenha` e exige autenticação.
Novas senhas precisam ter de 8 a 72 caracteres e no máximo 72 bytes UTF-8.
Desativar uma conta ou alterar/redefinir sua senha invalida os JWTs anteriores,
mesmo após reativação. A consulta `GET /conta` verifica a conta da sessão atual.
JWTs antigos, emitidos antes da inclusão do campo `versao`, exigem novo login.

## Banco de horas

O [fluxo de certificados e documentos](docs/funcionalidades/certificados-e-documentos.md) inclui
upload privado, emissão de PDF, consulta pública por código e revogação.
Comprovantes aceitam PDF/PNG/JPEG de até 5 MB. Emissões internas exigem atividade
encerrada e presença; reemissões preservam o código e não duplicam as horas.
Avisos por e-mail são processados em uma fila persistida, com status consultável
na gestão. Certificados revogados são preservados no histórico e excluídos do saldo.

A [retificação de certificados](docs/funcionalidades/retificacao-de-certificados.md) em
`/organizacao` exige motivo e gera um código vinculado à emissão anterior. Permite
corrigir dados, horas e eixo, atualizando o saldo sem duplicar a participação.
O código anterior fica consultável como retificado; a gestão e o estudante
podem consultar o histórico privado das emissões.

Em `GET /api/v1/dashboard/horas`, `horasComputadas` é o valor aproveitado por
eixo, limitado a `limiteMaximoHoras`. `horasTotais` soma os valores aproveitados.
Cada eixo também informa `horasAcumuladas` (antes do teto), `horasExcedentes`,
`percentualAtingido` (até 100%) e `limiteAtingido`.
Somente registros internos de atividade e submissões externas aprovadas com
eixo definido entram no cálculo. Exemplo: 110 horas acumuladas com teto de 100
resultam em 100 computadas e 10 excedentes, preservando o histórico original.

## Testes

```bash
./mvnw test
```

Os 116 testes usam o perfil `test` com H2 em memória e não precisam de SMTP ou
`JWT_SECRET`. A exceção é `MigracoesPostgresTests`, que sobe um PostgreSQL 16 com
**Testcontainers** (`@ServiceConnection`), aplica todas as migrações Flyway e valida o
mapeamento JPA; sem Docker ele é ignorado automaticamente. A compilação tem alvo Java 21; esta etapa foi
validada em JDK 26. O Mockito usa o gerador de subclasses nos testes, dispensando
instrumentação dinâmica da JVM.

Para executar a suíte inteira em PostgreSQL 16 temporário, aplicando as
migrações Flyway e validando o esquema com Hibernate:

```bash
bash scripts/test-postgres.sh
```

Requer Docker e OpenSSL. O script cria um contêiner sem volumes compartilhados,
com porta local e senha temporárias, e o descarta ao terminar. Os testes
passaram também nesse modo; as entregas SMTP ainda são simuladas nos testes.

### Postman

A coleção em `postman/` cobre os fluxos da proposta com 85 requisições e 154 verificações
automáticas. Para executá-la com Newman em PostgreSQL e Mailpit temporários:

```bash
scripts/test-postman.sh
```

Consulte o [guia da coleção](postman/README.md) para importá-la no Postman.

## Frontend e próximos passos

Os [relatórios e exportações](docs/funcionalidades/relatorios-e-exportacao.md) estão disponíveis
na gestão de participantes e na administração do banco de horas. Os arquivos CSV
respeitam as permissões, os filtros de participantes e os tetos do regulamento.

O frontend Next.js fica em `frontend/`, no mesmo repositório da API, e utiliza a
API Java. O [estado da implementação e mapa de integração](docs/validacao/estado-e-integracao.md)
detalha o que está pronto, as diferenças de contratos e as próximas etapas.

### Execução integrada sem dados fictícios

O frontend em `frontend/` já está integrado; consulte o [README do frontend](frontend/README.md) para detalhes.
Crie `application-local.properties` (ignorado pelo Git) na raiz da API:

```properties
security.jwt.secret=SUBSTITUA_POR_UMA_CHAVE_ALEATORIA_COM_32_BYTES_OU_MAIS
spring.docker.compose.enabled=false
spring.datasource.password=portal_voluntario_dev
```

Gere a chave com `openssl rand -base64 48`, inicie o PostgreSQL com
`docker compose up -d postgres` e execute:

```bash
./mvnw spring-boot:run -Dspring-boot.run.profiles=local
```

Em outro terminal, configure `frontend/.env.local` a partir de `.env.example` e
execute `pnpm dev` dentro de `frontend/`. A interface fica em
http://localhost:3000 e a API em http://localhost:8080.
Este perfil não carrega as migrações de dados fictícios. O administrador cria
contas de organizadores e configura o regulamento pela interface; o organizador
publica as oportunidades. O cadastro público cria somente estudantes.

### Primeiro administrador

Na primeira inicialização de um banco sem administrador, configure pelo ambiente
ou no arquivo local ignorado pelo Git:

```text
BOOTSTRAP_ADMIN_ENABLED=true
BOOTSTRAP_ADMIN_NAME=Administrador
BOOTSTRAP_ADMIN_EMAIL=seu-email@example.org
BOOTSTRAP_ADMIN_PASSWORD=<senha forte definida por você>
```

As variáveis de ambiente devem ser exportadas no terminal que inicia a API.
Se usar `application-local.properties`, utilize as chaves
`app.bootstrap-admin.enabled`, `.nome`, `.email` e `.senha` em vez dos nomes de
ambiente acima. Remova as configurações de bootstrap após a criação.
O bootstrap não altera administradores existentes e não promove contas já
cadastradas com o mesmo e-mail. Não existe endpoint público de bootstrap.

## Validação integrada no navegador e SMTP

O [roteiro E2E](docs/validacao/validacao-navegador-smtp.md) passou com 11 cenários no Chrome,
PostgreSQL temporário e Mailpit, incluindo recuperação de senha, inscrição,
relatórios, entrega SMTP local e emissão/retificação de certificados.
O executor `scripts/validate-browser-smtp.sh` preserva o ambiente de desenvolvimento
e gera screenshots, CSV, PDF e um relatório JSON em uma pasta temporária.
