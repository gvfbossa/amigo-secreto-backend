# Handoff frontend — contas e sessão única (contrato v2)

Este documento e `openapi.json` descrevem a implementação atual. Relatórios MEL e checkpoint anteriores são históricos: não manter Bearer, chaves individuais ou senha administrativa. Nenhum arquivo do frontend foi modificado nesta tarefa.

## Publicação e desenvolvimento

API: `https://api.amigosecreto.bossawebsolutions.com.br`. O frontend atual `https://amigo-secreto-fde61.web.app` pertence a outro site e **não funciona com os cookies SameSite=Lax implementados**. Antes da publicação, configurar/aprovar domínio HTTPS de frontend sob `bossawebsolutions.com.br`; nome ainda não definido. CORS não supera bloqueio de cookies de terceiros. SameSite=None não oferece compatibilidade confiável em Safari/outros navegadores e não é usado como contorno. Não persistir credenciais em localStorage. DNS/Firebase/Nginx não foram alterados.

Desenvolvimento: API `http://127.0.0.1:8080/api/v1`; usar proxy Angular `/api/v1` ou origem `http://127.0.0.1:4200` autorizada. Manter hostname consistente (não misturar localhost e 127.0.0.1). Cookies HTTP locais: `noel-session` e `noel-csrf`. Container: `__Host-noel-session` e `__Host-noel-csrf`, ambos Secure.

## Sessão e CSRF

1. Iniciar com GET `/auth/csrf`, `withCredentials: true`. Resposta `{"headerName":"X-CSRF-TOKEN","token":"<VALOR_MASCARADO>"}` e cookie CSRF HttpOnly. Não ler cookie via JavaScript.
2. Guardar token JSON somente em memória. Em **todo POST/PUT/DELETE**, inclusive cadastro/login/logout, enviar `X-CSRF-TOKEN` com esse valor e `withCredentials: true`.
3. Cadastro/login bem-sucedidos estabelecem sessão e apagam cookie CSRF anterior. Descartar token em memória e refazer GET `/auth/csrf` antes da próxima mutação. Após logout, renovar também quando houver nova interação anônima.
4. GET `/auth/me` valida sessão e retorna usuário/expiração; usar na inicialização/restauração da interface. 401 significa não autenticado.
5. POST `/auth/logout`, sem corpo e com CSRF, revoga no servidor e remove cookies. Após 204 limpar estado privado. Fechar aba/navegador não revoga a sessão.

GET `/auth/csrf` não exige parâmetros de query ou corpo. O parâmetro técnico `CsrfToken` do controller é resolvido pelo Spring, não enviado pelo cliente; sua anotação está oculta na origem do OpenAPI.

Leituras autenticadas (inclusive `/auth/me`) e mutações comuns **preservam o cookie CSRF existente**. O mesmo token mascarado pode ser reutilizado em operações consecutivas enquanto o cookie subjacente permanecer válido; novos mascaramentos do mesmo valor também continuam válidos. Renovar o bootstrap após cadastro/login/logout bem-sucedidos, não após cada leitura/escrita. Login inválido não rotaciona sessão ou CSRF. Não repetir automaticamente uma mutação recusada.

Restaurar a identidade a partir da sessão revogável não é uma nova autenticação. A política de `HttpSession` do Spring permanece STATELESS e as transições são explícitas no AuthController. A correção do ciclo CSRF é documentada em `RELATORIO_CORRECAO_CSRF_BACKEND.md`; não exige alteração de payload, header ou cookie no frontend.

Cookie de autenticação: host-only (sem Domain), HttpOnly, Path=/, SameSite=Lax, Secure no container e Max-Age de até 30 dias. Expiração absoluta no servidor, sem renovação a cada acesso. Sessão única para todos os grupos daquele navegador; outros dispositivos podem manter sessões independentes da mesma conta. Cada login/cadastro substitui e revoga a sessão anterior daquele navegador, inclusive na troca de conta. Sem refresh token/JWT/JSESSIONID ou API Bearer. Apenas hash SHA-256 da sessão persistido em H2.

CSRF usa CookieCsrfTokenRepository e máscara XOR do Spring, sem sessão HTTP adicional. O token CSRF não autentica. Enviar somente por header, nunca query/formulário; não copiar o valor cru do cookie. O interceptor XSRF padrão do Angular não resolve automaticamente esse contrato com cookies HttpOnly e URL absoluta: adaptar o interceptor restrito à origem e aos caminhos da API para `withCredentials` e header mascarado. Não enviar dados de autenticação a Maps/WhatsApp/outros domínios. Não repetir mutações automaticamente em falha de rede ou CSRF: atualizar token e conferir estado antes de oferecer nova tentativa.

CORS: origens exatas explícitas, `Access-Control-Allow-Credentials: true`; GET/POST/PUT/DELETE/OPTIONS; headers Content-Type/Accept/X-CSRF-TOKEN; expõe Location/Retry-After. Authorization não é header permitido para integração. Bloqueios CORS podem aparecer como falha de comunicação sem ApiError.

## Convenções

Todos os caminhos abaixo começam por `/api/v1`; nenhum define query parameters. JSON; Content-Type application/json somente quando houver corpo. GET/DELETE/logout/sorteio não têm corpo. Resposta 204 não tem JSON. Corpo máximo 32 KiB; propriedades desconhecidas são rejeitadas com 400.

Grupos/usuários: UUID opaco. Participantes/restrições: Long positivo. Data civil ISO YYYY-MM-DD hoje/futuro no servidor; não converter para instante mudando o dia. Instantes ISO UTC. Status OPEN ou DRAWN.

Textos opcionais omitidos/null/brancos tornam-se null; demais textos são aparados nas extremidades. Nomes 100, descrição/sugestões 2000, local 250, endereço 1000 unidades UTF-16. Endereço/local opcionais independentes, públicos para quem conhece UUID do convite. Maps continua exclusivamente frontend.

minGiftAmount/maxGiftAmount independentes e opcionais: positivos até 9999999999.99, duas casas, máximo ≥ mínimo, igualdade permitida. Não arredondar inválidos/transformar vazio em zero. Preservar formatação BR centralizada. giftAmount não existe.

## Conta

| Método | Caminho | Corpo | Sucesso |
| --- | --- | --- | --- |
| GET | `/auth/csrf` | Nenhum | 200 CsrfResponse, público |
| POST | `/auth/register` | RegisterRequest | 201 AuthResponse + cookie |
| POST | `/auth/login` | LoginRequest | 200 AuthResponse + cookie |
| GET | `/auth/me` | Nenhum | 200 AuthResponse, sessão válida |
| POST | `/auth/logout` | Nenhum | 204, sessão + CSRF |

Cadastro:

```json
{"name":"Ana","email":"ana@example.test","password":"Exemplo!2026","passwordConfirmation":"Exemplo!2026"}
```

Nome/e-mail/senha/confirmação obrigatórios. E-mail válido até 254 unidades UTF-16 após strip/minúsculas com Locale.ROOT. Não remover pontos ou sufixos +. Unicidade por constraint, inclusive concorrência; duplicidade 409 EMAIL_UNAVAILABLE, sem gravação parcial. E-mail **não verificado**: não exibir comprovação de titularidade. Sem recuperação/troca de senha ou confirmação de e-mail.

### Meu perfil e minhas sugestões

GET `/auth/me` continua consultando a conta/sessão. PUT `/auth/me` recebe `{"name":"Ana Silva","email":"ana@example.test"}` e retorna o mesmo AuthResponse de GET (user/expiresAt), com status 200. Ambos os campos são obrigatórios: nome não branco até 100 unidades UTF-16; e-mail normalizado/validado até 254, único inclusive entre atualizações concorrentes. O mesmo e-mail da própria conta é permitido. Colisão retorna 409 EMAIL_UNAVAILABLE e não altera nenhum campo. Não enviar userId, id, senha ou outros atributos.

A edição é global: nomes do organizador/participante/destinatário são derivados da conta, inclusive nos grupos existentes. Sessões permanecem vinculadas ao UUID; não há rotação ou renovação do cookie, da expiração ou do CSRF nessa edição. O login posterior usa o e-mail novo e a mesma senha. Atualizar a identidade em memória com a resposta; outros dispositivos recebem os dados atuais ao consultar /auth/me. O e-mail continua não verificado.

GET/PUT `/groups/{groupId}/participants/me` consultam/editam exclusivamente a participação da conta autenticada naquele grupo, retornando ParticipantResponse (id/name/giftSuggestions/createdAt), status 200. PUT reutiliza ParticipantRequest: `{"giftSuggestions":"Livros e chocolate"}`; até 2000 unidades UTF-16, texto aparado, null/omitido/branco limpa. Não aceita nome, e-mail, participante ou usuário arbitrário. Organizador sem vínculo e demais não participantes recebem 403 NOT_PARTICIPATING; grupo inexistente 404. Disponível em OPEN e DRAWN: editar sugestões não modifica composição, restrições ou pares. Sugestões atualizadas são visíveis nas consultas administrativas e à pessoa que o tirou, pela consulta individual autorizada.

Essas mutações exigem a sessão e o X-CSRF-TOKEN mascarado já existentes, sem bootstrap adicional após sucesso. Campos inválidos 400 VALIDATION_ERROR; atributos desconhecidos 400 INVALID_REQUEST; sessão inválida 401 UNAUTHORIZED; CSRF ausente/inválido 403 CSRF_INVALID. Nenhuma mudança de autenticação no frontend é necessária. Relatório local: RELATORIO_PERFIL_E_SUGESTOES_BACKEND.md.

Senha: oito pontos de código Unicode, maiúscula, minúscula, dígito decimal Unicode e pontuação/símbolo (P/S); Unicode bem formado, até 72 bytes UTF-8. Espaços/marcas combinantes não satisfazem especial. Não aparar/normalizar/truncar. Confirmação exatamente igual. Reutilizar validadores/checklist anteriores no cadastro da conta. Login exige senha não vazia/bem formada/até 72 bytes, sem reaplicar complexidade.

Login:

```json
{"email":"ana@example.test","password":"Exemplo!2026"}
```

Cadastro/login/me retornam todos os campos:

```json
{"user":{"id":"11111111-1111-4111-8111-111111111111","name":"Ana","email":"ana@example.test","createdAt":"2026-12-02T12:00:00Z"},"expiresAt":"2027-01-01T12:00:00Z"}
```

Nenhuma senha/hash/credencial no JSON. E-mail inexistente/senha incorreta produzem o mesmo 401 INVALID_CREDENTIALS, “E-mail ou senha inválidos.”. Nos demais endpoints, 401 UNAUTHORIZED indica sessão ausente/expirada/revogada. Cookie inválido é removido. Cadastro/login não reutilizam identificador de sessão recebido.

## Grupos e participação

| Método | Caminho | Acesso | Sucesso |
| --- | --- | --- | --- |
| GET | `/groups/{groupId}` | Convite público | 200 GroupResponse |
| POST | `/groups` | Conta + CSRF | 201 CreatedGroupResponse, Location da API |
| POST | `/groups/{groupId}/participants` | Conta + CSRF | 201 ParticipantResponse |
| GET | `/me/groups` | Conta | 200 MyGroupsResponse |

Criação:

```json
{"name":"Natal da família","description":"Nosso encontro","eventDate":"2100-12-20","location":"Salão","address":"Rua Exemplo, 10","minGiftAmount":50,"maxGiftAmount":100,"participate":true,"giftSuggestions":"Livros"}
```

Obrigatórios somente name/eventDate. participate omitido é false; true inscreve organizador na mesma transação. giftSuggestions opcional só pode conter texto quando participate=true (senão 400 em participate). Organizador/nome vêm da conta; não enviar organizerName/organizerId/adminPassword nem antigo objeto organizerParticipant de entrada. Não fazer segunda inscrição/gerar credenciais adicionais.

GroupResponse, usado no GET público/admin/listas e event individual:

```json
{"id":"22222222-2222-4222-8222-222222222222","name":"Natal da família","organizerName":"Ana","description":"Nosso encontro","eventDate":"2100-12-20","location":"Salão","address":"Rua Exemplo, 10","minGiftAmount":50,"maxGiftAmount":100,"status":"OPEN","createdAt":"2026-12-02T12:00:00Z","drawnAt":null,"participantCount":1}
```

Todos os campos enviados; description/location/address/limites/drawnAt anuláveis. organizerName continua somente na **saída**, derivado do usuário. Não há e-mail/ID do organizador, nomes de participantes ou resultados no convite.

CreatedGroupResponse: group (GroupResponse), participationPath (string `/api/v1/groups/UUID/participants`) e organizerParticipant (ParticipantResponse ou null), sempre enviados. organizerParticipant já não tem wrapper `{participant,token}`; é participante sem credencial. adminLoginPath eliminado. participationPath é endpoint de API, **não página HTML**. Frontend define suas rotas e monta convite público pelo UUID; backend não define URL HTML.

Inscrição recebe apenas sugestões opcionais, ou `{}`:

```json
{"giftSuggestions":"Livros e chocolate"}
```

Não enviar nome/userId/participantId/telefone/senha/token. Identidade exclusivamente da sessão. ParticipantResponse, com todos os campos:

```json
{"id":1,"name":"Ana","giftSuggestions":"Livros e chocolate","createdAt":"2026-12-02T12:00:00Z"}
```

Sugestões podem ser null; nome vem da conta. Homônimos continuam possíveis em contas distintas. Uma participação por conta/grupo; 409 ALREADY_PARTICIPATING, inclusive concorrência. OPEN e limite 200. Organizador pode ingressar depois normalmente. Após falha ambígua, não repetir automaticamente: consultar vínculos em `/me/groups`.

MyGroupsResponse: `{"administered":[],"participating":[]}`. Cada item GroupResponse, ordenado por createdAt decrescente. Somente propriedade/vínculos reais do usuário. Organizador participante aparece nas duas categorias. Arrays vazios normais; sem paginação nesta versão. Não há listagem pública. Histórico local antigo deixa de ser fonte de identidade/autorização; servidor é fonte dos grupos. Sem endpoint para excluir grupo ou “remover do histórico” remoto.

## Administração

Todas as operações exigem sessão; mutações também CSRF. Propriedade validada no serviço em cada operação. Participante comum/externo recebe 403 FORBIDDEN; IDs de participante/restrição de outro grupo recebem 404 dentro da administração legítima.

| Método | Caminho após `/groups/{groupId}/admin` | Corpo | Sucesso |
| --- | --- | --- | --- |
| GET | base | Nenhum | 200 GroupResponse |
| PUT | base | UpdateGroupRequest | 200 GroupResponse |
| GET | `/participants` | Nenhum | 200 array ParticipantResponse |
| DELETE | `/participants/{participantId}` | Nenhum | 204 |
| GET | `/restrictions` | Nenhum | 200 array RestrictionResponse |
| POST | `/restrictions` | RestrictionRequest | 201 RestrictionResponse |
| DELETE | `/restrictions/{restrictionId}` | Nenhum | 204 |
| POST | `/draw` | Nenhum | 200 GroupResponse DRAWN |

UpdateGroupRequest exige name/eventDate; recebe description/location/address/minGiftAmount/maxGiftAmount opcionais. **PUT substitutivo**: reenviar opcionais a preservar; omitido/null limpa. Não enviar organizerName/participate/giftSuggestions/status/id/auditoria. Detalhes podem mudar após DRAWN sem alterar pares.

RestrictionRequest `{"sourceId":1,"targetId":2}`, RestrictionResponse `{"id":10,"sourceId":1,"targetId":2}`. Direcional, reciprocidade exige duas operações independentes. Usar IDs de participante da lista, não userId. Listas ordenadas por ID contêm sugestões, nunca e-mails/hashes/sessão/destinatários. Remoção antes do sorteio também remove restrições relacionadas, preservando conta e sessões do usuário.

Sorteio único/atômico, mínimo 3 e máximo 200; ninguém tira a si mesmo, destinatários únicos, respeita restrições. Algoritmo preservado, sem promessa de uniformidade/ciclo único. Impossível retorna 409, continua OPEN e sem resultados parciais. Após DRAWN: composição/restrições/novo sorteio bloqueados, detalhes editáveis. Concorrência serializada por lock do grupo. Sem desfazer/reabrir. Resposta perdida: consultar status antes de oferecer nova tentativa.

Sem adição manual sem conta, alteração de perfil/senha alheia, gerenciamento de credenciais ou consulta global dos resultados pelo organizador.

## Resultado próprio

GET `/groups/{groupId}/result`, sessão obrigatória; sem corpo/CSRF/query/ID de participante. Cruza conta autenticada com participação naquele grupo.

IndividualResultResponse: status, event (GroupResponse) e recipient sempre enviados. OPEN → recipient null; DRAWN → `{"name":"Bruna","giftSuggestions":"Chocolate"}` (sugestões anuláveis), sem ID/e-mail. Resultado estável; evento reflete edições. Organizador participante só vê o próprio resultado. Sem participação → 403 NOT_PARTICIPATING, inclusive organizador; grupo inexistente 404. Não existe endpoint para selecionar arbitrariamente outro participante; query IDs não alteram identidade.

## Erros

ApiError preservado:

```json
{"timestamp":"2026-12-02T12:00:00Z","status":400,"code":"VALIDATION_ERROR","message":"Verifique os campos informados.","errors":[{"field":"passwordConfirmation","message":"A confirmação de senha deve ser igual à senha."}]}
```

| HTTP / code | Tratamento |
| --- | --- |
| 400 VALIDATION_ERROR | Marcar campos; cruzadas em passwordConfirmation/participate/maxGiftAmount |
| 400 INVALID_REQUEST / SELF_RESTRICTION | JSON/tipos/ID inválidos ou autosorteio |
| 401 INVALID_CREDENTIALS | Mensagem genérica no login |
| 401 UNAUTHORIZED | Limpar estado autenticado, pedir login e preservar destino público válido |
| 403 CSRF_INVALID | Reobter CSRF sem repetir mutação automaticamente |
| 403 FORBIDDEN / NOT_PARTICIPATING | Sessão válida mas sem permissão/participação |
| 404 NOT_FOUND | Recurso não existe no grupo |
| 409 EMAIL_UNAVAILABLE / ALREADY_PARTICIPATING | E-mail indisponível / conta já inscrita |
| 409 GROUP_DRAWN / PARTICIPANT_LIMIT | Congelamento / limite 200 |
| 409 DUPLICATE_RESTRICTION / INSUFFICIENT_PARTICIPANTS / IMPOSSIBLE_DRAW | Rever composição/restrições |
| 409 GROUP_BUSY / CONFLICT | Reconsultar estado concorrente/integridade |
| 405 / 406 / 413 / 415 | Método, Accept, corpo >32KiB, Content-Type |
| 429 RATE_LIMITED | Respeitar Retry-After em segundos |
| 500 INTERNAL_ERROR | Mensagem genérica; conferir estado após mutação ambígua |

CSRF vem antes da autenticação: mutação anônima sem CSRF pode receber 403, com CSRF válido recebe 401. Filtros podem produzir 413/429 antes disso. CORS/Nginx podem não retornar JSON. Não mostrar/registrar corpo bruto, senha, Cookie/Set-Cookie ou detalhes internos.

Cotas padrão por 900s: cadastro 30/IP; login 10/e-mail/IP e 30/IP (sucessos contam); criação 20/IP; inscrição 240/IP; resultado 600/IP. Configuráveis, compartilhadas por conexão. Limitadores em memória, não distribuídos, reinício zera cotas; preflight não conta. Evitar loops/retentativas que prejudiquem a reunião familiar.

## Remoções e trabalho futuro do frontend

Eliminados: POST `/groups/{groupId}/admin/sessions`; DELETE `/groups/{groupId}/admin/sessions/current`; POST administrativo `/participants`; POST `/participants/{participantId}/token`; GET `/me/result`; DTOs de Bearer/chave/senha por grupo. Chamadas antigas autenticadas falham 404/405; sem sessão podem falhar 401/403. Não usar status de URL inexistente como migração.

Remover telas de senha por grupo/chave manual/fragmento/reemissão, cópia de segredo no WhatsApp e credenciais/histórico independentes. Convites públicos permanecem sem segredo. Reutilizar identidade natalina, home/Noel, SVG de sucesso, componentes de evento/faixa/endereço/Maps e responsividade aprovados. Adicionar cadastro/login/meus grupos e resultado por grupo. Sem recuperação de senha/confirmação de e-mail; informar limites sem prometer recuperação.

Publicação requer frontend adaptado, domínio HTTPS mesmo site, CORS exato e V1 nova. Não apagar banco/volume pelo frontend; responsável operacional planejará backup/base nova. Testar reabertura do navegador, expiração/logout, troca de conta/abas, CSRF/CORS e Safari/iPhone no domínio aprovado antes de publicar.

Referências: [Spring Security CSRF/SPA](https://docs.spring.io/spring-security/reference/servlet/exploits/csrf.html), [cookies e SameSite](https://developer.mozilla.org/en-US/docs/Web/HTTP/Reference/Headers/Set-Cookie), [cookies de terceiros](https://developer.mozilla.org/en-US/docs/Web/Privacy/Guides/Third-party_cookies).
