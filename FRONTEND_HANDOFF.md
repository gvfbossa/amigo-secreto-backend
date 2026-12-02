# Handoff do frontend — Amigo Secreto

Este documento descreve os contratos efetivamente implementados no backend Java/Spring. É autocontido: o agente do frontend não precisa acessar o código-fonte do backend. Este handoff foi atualizado para as melhorias MEL. O frontend publicado anterior precisa de implementação coordenada, em outro repositório.

## Visão geral e conexão

O organizador cria um grupo com senha administrativa, compartilha o identificador público para inscrições, configura participantes e restrições e realiza um único sorteio. Cada participante recebe uma credencial individual e só consegue consultar a pessoa que ele próprio sorteou. Não há conta de usuário, e-mail, telefone ou serviço de envio de convites.

- Base local: `http://127.0.0.1:8080/api/v1`.
- `http://localhost:8080` também pode ser usado localmente quando resolver para o endereço IPv4 de loopback.
- Swagger UI: `http://127.0.0.1:8080/swagger-ui/index.html`.
- OpenAPI vivo: `http://127.0.0.1:8080/v3/api-docs`.
- O arquivo `openapi.json` na raiz é a exportação da especificação servida pela aplicação. Este documento descreve também as regras de negócio e fluxos necessários à interface.
- Banco H2 persistido no diretório local `data/`; console H2 desabilitado.
- A execução local escuta em `127.0.0.1` por padrão. No profile `container`, usar HTTPS/Nginx conforme o guia; Swagger/OpenAPI ficam desabilitados.

Os exemplos usam o UUID fictício `12345678-1234-4234-8234-123456789abc`, IDs numéricos ilustrativos, datas em 2100 e credenciais sintéticas de 43 caracteres. Nenhuma credencial dos exemplos autentica na aplicação real. Substitua os valores pelas respostas reais. Os instantes de exemplo não representam o relógio do servidor.

## Convenções gerais

Todos os 16 endpoints funcionais estão listados abaixo. Nenhum define query parameters: não envie tokens, nomes ou opções pela query string. Não há paginação, filtros, ordenação configurável ou parâmetros de busca. Use os caminhos exatamente como documentados.

Para requisições com corpo, envie `Content-Type: application/json`. `Accept: application/json` é recomendado. Não envie `Content-Type` nem corpo em GET, DELETE, sorteio ou reemissão de token. O corpo JSON de POST/PUT tem limite de 32 KiB; excesso retorna 413. Campos desconhecidos no JSON são rejeitados com 400. Campos obrigatórios ausentes ou `null`, formatos inválidos e violações de validação retornam 400. Valores opcionais podem ser omitidos ou enviados como `null`.

Respostas com dados têm `Content-Type: application/json`. Respostas 204 não têm corpo: o cliente não deve tentar interpretá-las como JSON. O backend não usa cookies de sessão ou autenticação Basic e não exige token CSRF; o transporte das credenciais é exclusivamente `Authorization: Bearer <token>`.

As respostas recebem controle de cache do Spring Security, incluindo `Cache-Control: no-cache, no-store, max-age=0, must-revalidate`, `Pragma: no-cache` e `Expires: 0`. Há cabeçalhos de proteção de conteúdo e frames. O frontend também não deve armazenar respostas privadas em cache, service workers ou mecanismos de prerenderização.

### Autenticação e headers

| Categoria | Header obrigatório | Como obter |
| --- | --- | --- |
| Pública | Nenhum header de autenticação | Criação, consulta pública, inscrição e login |
| Administrativa | `Authorization: Bearer <accessToken>` | Login com a senha do grupo |
| Individual | `Authorization: Bearer <token>` | Cadastro do participante ou reemissão antes do sorteio |

Credenciais administrativas e individuais são distintas e não são intercambiáveis. O token administrativo de um grupo não administra outro grupo: esse uso retorna 403. Ausência, invalidade, expiração, revogação ou uso do tipo errado de credencial em uma rota privada normalmente retorna 401. A resposta de autenticação da camada de segurança inclui `WWW-Authenticate: Bearer`. O endpoint de login também usa 401 para senha incorreta ou grupo inexistente, sem diferenciá-los.

Ambos os tipos são tokens opacos de 43 caracteres, alfabeto Base64 URL sem padding (`A–Z`, `a–z`, `0–9`, `_`, `-`). Não são JWTs: não decodifique, interprete ou tente derivar IDs do token.

## Tipos e validações

### Identificadores, datas e enum

| Tipo/campo | Contrato |
| --- | --- |
| `groupId`, `GroupResponse.id` | String UUID pública não previsível, por exemplo `12345678-1234-4234-8234-123456789abc`; use como valor opaco |
| `participantId`, `restrictionId`, `sourceId`, `targetId` | IDs inteiros de 64 bits; os retornados pelo backend são positivos; não derivar nome ou grupo do número |
| `eventDate` | String ISO `YYYY-MM-DD`; data sem horário; criação/edição exigem hoje ou data futura, segundo o servidor |
| `createdAt`, `drawnAt`, `expiresAt`, `timestamp` | String ISO 8601 representando um instante UTC, como `2100-11-29T18:00:00Z`; pode conter fração de segundos |
| `status` | Enum com apenas `OPEN` e `DRAWN` |
| `OPEN` | Inscrições, exclusões, reemissão de tokens e alterações de restrições permitidas; resultado indisponível |
| `DRAWN` | Sorteio persistido; inscrições, exclusões, reemissão, mudanças nas restrições e novos sorteios bloqueados |

Evite converter `eventDate` para um instante UTC que possa mudar o dia ao formatar no fuso local. Trate IDs de participantes como opacos ao montar URLs; este MVP produz valores pequenos, mas o tipo de servidor é `Long`.

### Corpos de entrada

| Objeto | Campo | Tipo | Obrigatório | Validação |
| --- | --- | --- | --- | --- |
| Criação de grupo | `name` | string | Sim | Não vazio nem apenas espaços, até 100 caracteres |
| Criação de grupo | `organizerName` | string | Sim | Não vazio nem apenas espaços, até 100 caracteres |
| Criação de grupo | `description` | string ou null | Não | Até 2000 caracteres |
| Criação de grupo | `eventDate` | string/date | Sim | ISO `YYYY-MM-DD`, hoje ou futuro |
| Criação de grupo | `location` | string ou null | Não | Até 250 caracteres |
| Criação de grupo | `address` | string ou null | Não | Endereço completo livre, até 1000 caracteres, independente de location |
| Criação de grupo | `minGiftAmount` | number decimal ou null | Não | Positivo, até 9999999999.99, no máximo duas casas decimais |
| Criação de grupo | `maxGiftAmount` | number decimal ou null | Não | Positivo, até 9999999999.99, até duas casas; máximo >= mínimo quando ambos informados |
| Criação de grupo | `organizerParticipant` | ParticipantRequest ou null | Não | Objeto {name, giftSuggestions?} inscreve na mesma transação; omitido/null não inscreve |
| Criação de grupo | `adminPassword` | string | Sim | Mínimo de 8 pontos de código Unicode, maiúscula, minúscula, número decimal e pontuação/símbolo; até 72 bytes UTF-8. Espaços e marcas combinantes não contam como especial |
| Edição de grupo | Mesmos campos do evento, exceto `adminPassword` e `organizerParticipant` | Conforme acima | Conforme acima | PUT substitui todos os campos editáveis; não recebe senha |
| Login | `password` | string | Sim | Senha cadastrada, sem complexidade nova; não vazia e até 72 bytes UTF-8, sem aparar/normalizar |
| Cadastro de participante | `name` | string | Sim | Não vazio nem apenas espaços, até 100 caracteres |
| Cadastro de participante | `giftSuggestions` | string ou null | Não | Até 2000 caracteres |
| Restrição | `sourceId` | integer/int64 | Sim | Positivo; participante existente no grupo |
| Restrição | `targetId` | integer/int64 | Sim | Positivo; participante existente no mesmo grupo e distinto da origem |

Nomes são aparados nas extremidades no servidor. Campos opcionais de texto vazios ou com apenas espaços tornam-se `null`; demais textos opcionais também são aparados. A senha não é aparada nem normalizada. Para senha, mínimo conta pontos de código (`Array.from(value).length`); máximo conta bytes (`new TextEncoder().encode(value).length <= 72`), não apenas maxlength. As categorias de letras/dígitos são Unicode; especial é pontuação ou símbolo. Nomes repetidos são permitidos: listas e seleções devem identificar a pessoa pelo ID. Os limites de texto do Bean Validation seguem o comprimento de `String` Java; caracteres fora do plano básico, como certos emojis, podem ocupar duas unidades de comprimento.

### Objetos de saída

Todos os campos listados em cada objeto são enviados. Campos explicitamente anuláveis têm `null` quando não disponíveis. O frontend deve tolerar a representação de números como `100`, `100.0` ou `100.00`.

| Objeto | Campos e tipos |
| --- | --- |
| `GroupResponse` | `id: string/uuid`, `name: string`, `organizerName: string`, `description: string|null`, `eventDate: string/date`, `location: string|null`, `address: string|null`, `minGiftAmount: number|null`, `maxGiftAmount: number|null`, `status: OPEN|DRAWN`, `createdAt: string/date-time`, `drawnAt: string/date-time|null`, `participantCount: integer/int64` |
| `CreatedGroupResponse` | `group: GroupResponse`, `participationPath: string`, `adminLoginPath: string`, `organizerParticipant: ParticipantAccessResponse|null` |
| `ParticipantResponse` | `id: integer/int64`, `name: string`, `giftSuggestions: string|null`, `createdAt: string/date-time` |
| `ParticipantAccessResponse` | `participant: ParticipantResponse`, `token: string` |
| `TokenResponse` | `token: string` |
| `SessionResponse` | `accessToken: string`, `tokenType: string` com valor `Bearer`, `expiresAt: string/date-time` |
| `RestrictionResponse` | `id: integer/int64`, `sourceId: integer/int64`, `targetId: integer/int64` |
| `RecipientResponse` | `name: string`, `giftSuggestions: string|null` |
| `IndividualResultResponse` | `status: OPEN|DRAWN`, `event: GroupResponse`, `recipient: RecipientResponse|null` |

`recipient` não contém ID ou token do destinatário. Nenhum `GroupResponse`, lista de participantes ou resposta administrativa de sorteio contém resultados individuais, hashes ou tokens de participantes.

## Lista completa dos endpoints

Os caminhos da tabela já incluem `/api/v1`. Nas seções detalhadas, os valores entre chaves são path parameters obrigatórios. Não há query parameters em nenhum deles.

| # | Método | Caminho | Autenticação | Sucesso |
| --- | --- | --- | --- | --- |
| 1 | POST | `/api/v1/groups` | Pública | 201 |
| 2 | GET | `/api/v1/groups/{groupId}` | Pública | 200 |
| 3 | POST | `/api/v1/groups/{groupId}/participants` | Pública | 201 |
| 4 | POST | `/api/v1/groups/{groupId}/admin/sessions` | Pública | 201 |
| 5 | GET | `/api/v1/groups/{groupId}/admin` | Administrativa do grupo | 200 |
| 6 | PUT | `/api/v1/groups/{groupId}/admin` | Administrativa do grupo | 200 |
| 7 | DELETE | `/api/v1/groups/{groupId}/admin/sessions/current` | Administrativa do grupo | 204 |
| 8 | GET | `/api/v1/groups/{groupId}/admin/participants` | Administrativa do grupo | 200 |
| 9 | POST | `/api/v1/groups/{groupId}/admin/participants` | Administrativa do grupo | 201 |
| 10 | DELETE | `/api/v1/groups/{groupId}/admin/participants/{participantId}` | Administrativa do grupo | 204 |
| 11 | POST | `/api/v1/groups/{groupId}/admin/participants/{participantId}/token` | Administrativa do grupo | 200 |
| 12 | GET | `/api/v1/groups/{groupId}/admin/restrictions` | Administrativa do grupo | 200 |
| 13 | POST | `/api/v1/groups/{groupId}/admin/restrictions` | Administrativa do grupo | 201 |
| 14 | DELETE | `/api/v1/groups/{groupId}/admin/restrictions/{restrictionId}` | Administrativa do grupo | 204 |
| 15 | POST | `/api/v1/groups/{groupId}/admin/draw` | Administrativa do grupo | 200 |
| 16 | GET | `/api/v1/me/result` | Individual | 200 |

### 1. Criar grupo

`POST /api/v1/groups`. Sem path/query parameters ou autenticação. Header obrigatório: `Content-Type: application/json`.

Requisição completa:

```json
{
  "name": "Amigo Secreto da Família",
  "organizerName": "Ana",
  "description": "Confraternização de fim de ano",
  "eventDate": "2100-12-20",
  "location": "Salão da família",
  "address": "Rua Exemplo, 10 — salão",
  "minGiftAmount": 50.0,
  "maxGiftAmount": 100.0,
  "adminPassword": "SenhaExemplo!2026"
}
```

Resposta `201 Created`, com header `Location: /api/v1/groups/12345678-1234-4234-8234-123456789abc`:

```json
{
  "group": {
    "id": "12345678-1234-4234-8234-123456789abc",
    "name": "Amigo Secreto da Família",
    "organizerName": "Ana",
    "description": "Confraternização de fim de ano",
    "eventDate": "2100-12-20",
    "location": "Salão da família",
    "address": "Rua Exemplo, 10 — salão",
    "minGiftAmount": 50.0,
    "maxGiftAmount": 100.0,
    "status": "OPEN",
    "createdAt": "2100-11-29T18:00:00Z",
    "drawnAt": null,
    "participantCount": 0
  },
  "participationPath": "/api/v1/groups/12345678-1234-4234-8234-123456789abc/participants",
  "adminLoginPath": "/api/v1/groups/12345678-1234-4234-8234-123456789abc/admin/sessions",
  "organizerParticipant": null
}
```

Erros relevantes: 400 (validação/JSON), 413 (corpo), 415 (Content-Type), 406 (Accept) e 500. A criação não autentica automaticamente: faça login em seguida. `participationPath` e `adminLoginPath` são caminhos da API, não páginas HTML. A interface cria suas próprias rotas públicas a partir de `group.id`. A senha nunca é devolvida.

### 2. Consultar grupo público

`GET /api/v1/groups/{groupId}`. Path: `groupId` UUID obrigatório. Sem corpo, query parameters ou autenticação.

Resposta `200 OK`:

```json
{
  "id": "12345678-1234-4234-8234-123456789abc",
  "name": "Amigo Secreto da Família",
  "organizerName": "Ana",
  "description": "Confraternização de fim de ano",
  "eventDate": "2100-12-20",
  "location": "Salão da família",
  "address": "Rua Exemplo, 10 — salão",
  "minGiftAmount": 50.0,
  "maxGiftAmount": 100.0,
  "status": "OPEN",
  "createdAt": "2100-11-29T18:00:00Z",
  "drawnAt": null,
  "participantCount": 0
}
```

Erros relevantes: 400 (UUID inválido), 404 (`NOT_FOUND`) e 500. Os dados públicos incluem organizador, detalhes do evento, status e quantidade de inscritos. Quem conhece o UUID consegue consultá-los. Não inclui nomes dos participantes ou resultados.

### 3. Participar publicamente

`POST /api/v1/groups/{groupId}/participants`. Path: `groupId` UUID obrigatório. Header obrigatório: `Content-Type: application/json`. Sem autenticação ou query parameters.

Requisição completa:

```json
{
  "name": "João",
  "giftSuggestions": "Livros de aventura e chocolate"
}
```

Resposta `201 Created`:

```json
{
  "participant": {
    "id": 1,
    "name": "João",
    "giftSuggestions": "Livros de aventura e chocolate",
    "createdAt": "2100-11-29T18:05:00Z"
  },
  "token": "BBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBB"
}
```

Erros relevantes: 400, 404, 409 (`GROUP_DRAWN`, `PARTICIPANT_LIMIT`, `GROUP_BUSY`), 413, 415, 406 e 500. O limite é 200 inscritos por grupo. O token é exibido somente nesta resposta, não pode ser recuperado em uma listagem e deve ser guardado privadamente pelo participante. Em falha de rede após o envio, não repita automaticamente: o cadastro pode ter sido concluído e um novo POST criaria outra inscrição.

### 4. Autenticar administrador do grupo

`POST /api/v1/groups/{groupId}/admin/sessions`. Path: `groupId` UUID obrigatório. Header obrigatório: `Content-Type: application/json`. Sem Bearer e sem query parameters.

Requisição completa:

```json
{
  "password": "SenhaExemplo!2026"
}
```

Resposta `201 Created`:

```json
{
  "accessToken": "AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA",
  "tokenType": "Bearer",
  "expiresAt": "2100-11-30T02:00:00Z"
}
```

Erros relevantes: 400, 401 (`UNAUTHORIZED`: senha incorreta ou grupo inexistente), 429 (`RATE_LIMITED`), 413, 415, 406 e 500. Não existe refresh token. O tempo padrão da sessão é 8 horas; use o `expiresAt` efetivo. Podem existir várias sessões simultâneas e cada logout revoga somente a sessão atual.

O limitador padrão aceita 10 tentativas por IP/grupo e 30 por IP numa janela de 900 segundos, contando logins válidos e inválidos que chegam ao serviço. No ambiente local, o backend usa o endereço da conexão e ignora `X-Forwarded-For`. No profile `container`, o IP é resolvido somente por proxies explicitamente autorizados; o Nginx precisa sobrescrever os headers, conforme `GUIA_PUBLICACAO_BACKEND.md`. O limite é em memória e reinicia com o processo. Após 429, respeite `Retry-After` (segundos; por padrão 900), desabilite o botão temporariamente e evite repetição automática. O header informa a janela configurada completa, podendo ser conservador em relação ao tempo restante real.

### 5. Consultar administração e status

`GET /api/v1/groups/{groupId}/admin`. Path: `groupId` UUID obrigatório. Header obrigatório: `Authorization: Bearer <accessToken>`. Sem corpo ou query parameters.

Resposta `200 OK`:

```json
{
  "id": "12345678-1234-4234-8234-123456789abc",
  "name": "Amigo Secreto da Família",
  "organizerName": "Ana",
  "description": "Confraternização de fim de ano",
  "eventDate": "2100-12-20",
  "location": "Salão da família",
  "address": "Rua Exemplo, 10 — salão",
  "minGiftAmount": 50.0,
  "maxGiftAmount": 100.0,
  "status": "OPEN",
  "createdAt": "2100-11-29T18:00:00Z",
  "drawnAt": null,
  "participantCount": 3
}
```

Erros relevantes: 400, 401, 403, 404 e 500. O mesmo objeto representa o status administrativo; não existe endpoint separado de status. Não retorna resultados individuais.

### 6. Editar informações do evento

`PUT /api/v1/groups/{groupId}/admin`. Path: `groupId` UUID obrigatório. Headers: `Authorization: Bearer <accessToken>` e `Content-Type: application/json`. Sem query parameters.

Requisição completa:

```json
{
  "name": "Amigo Secreto da Família",
  "organizerName": "Ana",
  "description": "Confraternização de fim de ano",
  "eventDate": "2100-12-20",
  "location": "Salão da família",
  "address": "Rua Exemplo, 10 — salão",
  "minGiftAmount": 50.0,
  "maxGiftAmount": 100.0
}
```

Resposta `200 OK`:

```json
{
  "id": "12345678-1234-4234-8234-123456789abc",
  "name": "Amigo Secreto da Família",
  "organizerName": "Ana",
  "description": "Confraternização de fim de ano",
  "eventDate": "2100-12-20",
  "location": "Salão da família",
  "address": "Rua Exemplo, 10 — salão",
  "minGiftAmount": 50.0,
  "maxGiftAmount": 100.0,
  "status": "OPEN",
  "createdAt": "2100-11-29T18:00:00Z",
  "drawnAt": null,
  "participantCount": 3
}
```

Erros relevantes: 400, 401, 403, 404, 409 (`GROUP_BUSY`, `CONFLICT`), 413, 415, 406 e 500. PUT exige todos os campos obrigatórios, e opcionais omitidos viram `null`. A senha, ID, status e datas de criação/sorteio não são editáveis e não devem ser enviados. A edição de informações do evento é permitida também em `DRAWN`; os destinatários permanecem iguais e a consulta individual passa a exibir os detalhes atualizados. A validação de data continua exigindo hoje ou futuro.

### 7. Encerrar a sessão administrativa atual

`DELETE /api/v1/groups/{groupId}/admin/sessions/current`. Path: `groupId` UUID obrigatório. Header: `Authorization: Bearer <accessToken>`. Sem corpo ou query parameters.

Resposta completa de sucesso:

```http
HTTP/1.1 204 No Content
```

O corpo é vazio. Erros relevantes: 400, 401, 403 e 500. Remova a credencial da memória após sucesso; o mesmo token passa a falhar com 401. Não faz logout de outras sessões do organizador.

### 8. Listar participantes para administração

`GET /api/v1/groups/{groupId}/admin/participants`. Path: `groupId` UUID obrigatório. Header: `Authorization: Bearer <accessToken>`. Sem corpo ou query parameters.

Resposta `200 OK` (array, inclusive `[]` quando vazio):

```json
[
  {
    "id": 1,
    "name": "João",
    "giftSuggestions": "Livros de aventura e chocolate",
    "createdAt": "2100-11-29T18:05:00Z"
  },
  {
    "id": 2,
    "name": "Maria",
    "giftSuggestions": "Café e canecas",
    "createdAt": "2100-11-29T18:06:00Z"
  },
  {
    "id": 3,
    "name": "Pedro",
    "giftSuggestions": null,
    "createdAt": "2100-11-29T18:07:00Z"
  }
]
```

Erros relevantes: 400, 401, 403, 404 e 500. A lista é ordenada por ID crescente e não tem paginação. Não contém token, hash ou resultado de nenhuma pessoa. Pode ser consultada após o sorteio.

### 9. Adicionar participante pela administração

`POST /api/v1/groups/{groupId}/admin/participants`. Path: `groupId` UUID obrigatório. Headers: `Authorization: Bearer <accessToken>` e `Content-Type: application/json`. Sem query parameters.

Requisição completa:

```json
{
  "name": "João",
  "giftSuggestions": "Livros de aventura e chocolate"
}
```

Resposta `201 Created`:

```json
{
  "participant": {
    "id": 1,
    "name": "João",
    "giftSuggestions": "Livros de aventura e chocolate",
    "createdAt": "2100-11-29T18:05:00Z"
  },
  "token": "BBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBB"
}
```

Erros relevantes: 400, 401, 403, 404, 409 (`GROUP_DRAWN`, `PARTICIPANT_LIMIT`, `GROUP_BUSY`), 413, 415, 406 e 500. As mesmas regras do cadastro público se aplicam. Exiba o token somente para entrega privada à pessoa adicionada. Não há envio automático de mensagem. Não retenha todos os tokens em um painel administrativo.

### 10. Remover participante

`DELETE /api/v1/groups/{groupId}/admin/participants/{participantId}`. Paths: `groupId` UUID e `participantId` inteiro obrigatórios. Header: `Authorization: Bearer <accessToken>`. Sem corpo ou query parameters.

Resposta completa de sucesso:

```http
HTTP/1.1 204 No Content
```

O corpo é vazio. Erros relevantes: 400, 401, 403, 404 (participante inexistente ou de outro grupo), 409 (`GROUP_DRAWN`, `GROUP_BUSY`, `CONFLICT`) e 500. Permitido apenas em `OPEN`; remove também as restrições envolvendo o participante e invalida seu acesso individual. Atualize a lista de participantes e de restrições. Uma segunda remoção recebe 404, e não 204.

### 11. Reemitir token individual perdido

`POST /api/v1/groups/{groupId}/admin/participants/{participantId}/token`. Paths: `groupId` UUID e `participantId` inteiro obrigatórios. Header: `Authorization: Bearer <accessToken>`. Sem corpo ou query parameters.

Resposta `200 OK`:

```json
{
  "token": "CCCCCCCCCCCCCCCCCCCCCCCCCCCCCCCCCCCCCCCCCCC"
}
```

Erros relevantes: 400, 401, 403, 404, 409 (`GROUP_DRAWN`, `GROUP_BUSY`, `CONFLICT`), 413 e 500. Permitido somente em `OPEN`. O token anterior é invalidado; o novo token aparece somente nesta resposta. Confirme a ação na interface porque ela revoga o acesso anterior. Entregue a nova credencial privadamente ao participante. Não há recuperação após o sorteio.

### 12. Listar restrições

`GET /api/v1/groups/{groupId}/admin/restrictions`. Path: `groupId` UUID obrigatório. Header: `Authorization: Bearer <accessToken>`. Sem corpo ou query parameters.

Resposta `200 OK`:

```json
[
  {
    "id": 10,
    "sourceId": 1,
    "targetId": 2
  },
  {
    "id": 11,
    "sourceId": 2,
    "targetId": 1
  }
]
```

A resposta é um array ordenado por ID crescente; vazio é `[]`. Erros relevantes: 400, 401, 403, 404 e 500. Associe os IDs aos nomes da listagem de participantes. Cada item é uma proibição direcional; os dois itens do exemplo representam uma restrição recíproca. A leitura continua permitida em `DRAWN`.

### 13. Cadastrar restrição direcional

`POST /api/v1/groups/{groupId}/admin/restrictions`. Path: `groupId` UUID obrigatório. Headers: `Authorization: Bearer <accessToken>` e `Content-Type: application/json`. Sem query parameters.

Requisição completa:

```json
{
  "sourceId": 1,
  "targetId": 2
}
```

Resposta `201 Created`:

```json
{
  "id": 10,
  "sourceId": 1,
  "targetId": 2
}
```

Erros relevantes: 400 (`VALIDATION_ERROR`, `INVALID_REQUEST`, `SELF_RESTRICTION`), 401, 403, 404 (origem/destino inexistente ou de outro grupo), 409 (`DUPLICATE_RESTRICTION`, `GROUP_DRAWN`, `GROUP_BUSY`, `CONFLICT`), 413, 415, 406 e 500. No exemplo, participante 1 não pode tirar participante 2; a direção contrária continua permitida. Para reciprocidade, faça outro POST com `{"sourceId":2,"targetId":1}`. Os dois POSTs são independentes: se o segundo falhar, o primeiro permanece. Recarregue a lista e represente o estado real, inclusive configuração recíproca incompleta.

Não envie a mesma origem e destino; o autosorteio já é sempre proibido. Uma restrição direcionada idêntica não pode ser duplicada. O backend valida a viabilidade global ao realizar o sorteio, não a cada inclusão de restrição.

### 14. Remover restrição direcional

`DELETE /api/v1/groups/{groupId}/admin/restrictions/{restrictionId}`. Paths: `groupId` UUID e `restrictionId` inteiro obrigatórios. Header: `Authorization: Bearer <accessToken>`. Sem corpo ou query parameters.

Resposta completa de sucesso:

```http
HTTP/1.1 204 No Content
```

O corpo é vazio. Erros relevantes: 400, 401, 403, 404, 409 (`GROUP_DRAWN`, `GROUP_BUSY`, `CONFLICT`) e 500. Permitido somente em `OPEN`. Para remover reciprocidade, remova separadamente as duas restrições direcionais. A segunda chamada pode falhar sem desfazer a primeira; recarregue a lista.

### 15. Realizar sorteio

`POST /api/v1/groups/{groupId}/admin/draw`. Path: `groupId` UUID obrigatório. Header: `Authorization: Bearer <accessToken>`. Sem corpo ou query parameters.

Resposta `200 OK`:

```json
{
  "id": "12345678-1234-4234-8234-123456789abc",
  "name": "Amigo Secreto da Família",
  "organizerName": "Ana",
  "description": "Confraternização de fim de ano",
  "eventDate": "2100-12-20",
  "location": "Salão da família",
  "address": "Rua Exemplo, 10 — salão",
  "minGiftAmount": 50.0,
  "maxGiftAmount": 100.0,
  "status": "DRAWN",
  "createdAt": "2100-11-29T18:00:00Z",
  "drawnAt": "2100-11-29T19:00:00Z",
  "participantCount": 3
}
```

Erros relevantes: 400, 401, 403, 404, 409 (`INSUFFICIENT_PARTICIPANTS`, `IMPOSSIBLE_DRAW`, `GROUP_DRAWN`, `GROUP_BUSY`, `CONFLICT`), 413 e 500.

Exige no mínimo 3 participantes. Cada pessoa tira exatamente uma outra pessoa, cada pessoa é tirada uma única vez e todas as restrições são respeitadas. A busca tem término garantido. A aleatoriedade não equivale a uma distribuição matematicamente uniforme entre todas as soluções. Ciclos recíprocos de duas pessoas são possíveis quando não proibidos pelas restrições; não há regra exigindo um ciclo único para todo o grupo.

Sem solução, a resposta é 409 e o grupo permanece `OPEN`, sem resultados parciais. Em sucesso, o grupo fica `DRAWN` e o resultado é persistido atomicamente. Solicitações simultâneas são serializadas; somente uma pode concluir o sorteio, e as demais recebem conflito. Nunca trate 409 como sucesso presumido: consulte novamente o grupo.

A resposta contém somente o grupo, nunca o mapa de destinatários. Não existe endpoint para o organizador consultar todos os resultados. Confirme a ação na interface, desabilite o botão enquanto a chamada está em andamento e, após resposta perdida por falha de rede, consulte o status antes de considerar uma nova tentativa. Não há desfazer ou sortear de novo.

### 16. Consultar o próprio resultado

`GET /api/v1/me/result`. Sem path parameters, query parameters ou corpo. Header obrigatório: `Authorization: Bearer <token-individual>`. Não use `accessToken` administrativo.

Resposta `200 OK` antes do sorteio:

```json
{
  "status": "OPEN",
  "event": {
    "id": "12345678-1234-4234-8234-123456789abc",
    "name": "Amigo Secreto da Família",
    "organizerName": "Ana",
    "description": "Confraternização de fim de ano",
    "eventDate": "2100-12-20",
    "location": "Salão da família",
    "address": "Rua Exemplo, 10 — salão",
    "minGiftAmount": 50.0,
    "maxGiftAmount": 100.0,
    "status": "OPEN",
    "createdAt": "2100-11-29T18:00:00Z",
    "drawnAt": null,
    "participantCount": 3
  },
  "recipient": null
}
```

Resposta `200 OK` após o sorteio:

```json
{
  "status": "DRAWN",
  "event": {
    "id": "12345678-1234-4234-8234-123456789abc",
    "name": "Amigo Secreto da Família",
    "organizerName": "Ana",
    "description": "Confraternização de fim de ano",
    "eventDate": "2100-12-20",
    "location": "Salão da família",
    "address": "Rua Exemplo, 10 — salão",
    "minGiftAmount": 50.0,
    "maxGiftAmount": 100.0,
    "status": "DRAWN",
    "createdAt": "2100-11-29T18:00:00Z",
    "drawnAt": "2100-11-29T19:00:00Z",
    "participantCount": 3
  },
  "recipient": {
    "name": "Maria",
    "giftSuggestions": "Café e canecas"
  }
}
```

Erros relevantes: 401 (`UNAUTHORIZED`) e 500. `OPEN` com `recipient: null` é um estado normal, não é 404 nem erro. O endpoint identifica a pessoa exclusivamente pelo token e não aceita ID de participante ou grupo para escolher outro resultado. O destinatário permanece igual em consultas futuras; informações do evento podem mudar por edição administrativa. Sugestões ausentes são `null`. O token individual não tem expiração temporal neste MVP; deixa de funcionar por remoção da pessoa ou reemissão antes do sorteio.

## Erros: formato e tratamento

Exemplo completo de erro de negócio, HTTP 409:

```json
{
  "timestamp": "2100-11-29T18:30:00Z",
  "status": 409,
  "code": "IMPOSSIBLE_DRAW",
  "message": "As restrições impedem uma combinação válida.",
  "errors": []
}
```

Exemplo completo de erro de validação, HTTP 400:

```json
{
  "timestamp": "2100-11-29T18:30:00Z",
  "status": 400,
  "code": "VALIDATION_ERROR",
  "message": "Verifique os campos informados.",
  "errors": [
    {
      "field": "name",
      "message": "Valor inválido ou fora dos limites permitidos."
    }
  ]
}
```

| Campo de erro | Tipo | Significado |
| --- | --- | --- |
| `timestamp` | string/date-time UTC | Instante do erro |
| `status` | integer | Código HTTP |
| `code` | string | Código estável para decisões da interface |
| `message` | string | Mensagem segura para o usuário |
| `errors` | array | Vazio para erros gerais; na validação contém objetos `field: string`, `message: string` |

Use `code` e o HTTP para lógica; não faça comparação textual de `message`. Não há campos com valores rejeitados, token, senha, destinatários, stack trace, SQL ou detalhes internos.

| HTTP | `code` | Ação esperada |
| --- | --- | --- |
| 400 | `VALIDATION_ERROR` | Marcar campos indicados em `errors` |
| 400 | `INVALID_REQUEST` | Revisar JSON, formato de data, UUID, ID ou corpo obrigatório |
| 400 | `SELF_RESTRICTION` | Impedir origem igual ao destino |
| 401 | `UNAUTHORIZED` | No login: revisar senha/identificador. Em sessão: apagar credencial inválida e pedir login. No individual: pedir token válido |
| 403 | `FORBIDDEN` | Credencial não autoriza a operação/grupo; não repetir automaticamente |
| 404 | `NOT_FOUND` | Grupo, participante ou restrição não existe no escopo solicitado; atualizar tela/listas |
| 405 | `METHOD_NOT_ALLOWED` | Corrigir método da chamada |
| 406 | `NOT_ACCEPTABLE` | Aceitar JSON no header `Accept` |
| 409 | `GROUP_DRAWN` | Recarregar grupo e bloquear mutações da composição/restrições |
| 409 | `PARTICIPANT_LIMIT` | Informar limite de 200 participantes |
| 409 | `DUPLICATE_RESTRICTION` | Recarregar lista e indicar restrição já existente |
| 409 | `INSUFFICIENT_PARTICIPANTS` | Exigir ao menos 3 participantes |
| 409 | `IMPOSSIBLE_DRAW` | Rever restrições; grupo segue aberto |
| 409 | `GROUP_BUSY` | Atualizar estado; permitir nova ação após espera, sem repetição cega de POST |
| 409 | `CONFLICT` | Estado/integridade incompatível; atualizar dados |
| 413 | `PAYLOAD_TOO_LARGE` | Reduzir o corpo JSON para até 32 KiB |
| 415 | `UNSUPPORTED_MEDIA_TYPE` | Enviar `Content-Type: application/json` |
| 429 | `RATE_LIMITED` | Respeitar `Retry-After` e pausar autenticação |
| 500 | `INTERNAL_ERROR` | Mensagem genérica; após uma mutação, consultar o estado antes de reenviar |

Esses códigos são possibilidades da API, não garantias de que todas as rotas produzam cada código. As seções dos endpoints indicam os erros relevantes. A ordem de validação pode fazer a mesma requisição inválida encontrar primeiro autenticação, autorização ou tamanho do corpo. Endpoints não previstos são negados pela segurança, podendo retornar 401/403 em vez de 404/405. Não dependa de um código específico para URLs inventadas.

Rejeições de CORS ocorrem na infraestrutura do Spring e podem não usar o JSON `ApiError`. Falhas de rede, aplicativo desligado e bloqueios de CORS podem aparecer no navegador sem status HTTP legível; trate-os separadamente de um erro de negócio recebido da API. Não exponha detalhes técnicos ou corpo bruto de erros inesperados ao usuário.

## Fluxos recomendados para o frontend

### Criação e autenticação

1. Mostrar o formulário de criação e validar os campos conforme as regras deste documento.
2. Fazer POST de criação e guardar o UUID retornado. Exibir um link de participação da própria interface que contenha somente esse UUID público.
3. Solicitar a senha administrativa para login no grupo. Se a senha ainda estiver na memória após a criação, o cliente pode fazer o primeiro login sem pedi-la novamente; limpe-a assim que terminar.
4. Guardar `accessToken` em memória e associá-lo ao UUID e a `expiresAt`.
5. Consultar o painel usando o token. A autenticação não se transfere automaticamente para outro grupo.
6. Ao expirar, apagar o token e solicitar novo login; não há renovação silenciosa.
7. No logout, chamar DELETE da sessão atual e limpar a credencial e o estado privado local. Em falha de rede, limpar localmente ainda evita uso na interface, mas a revogação no servidor pode não ter ocorrido; a sessão expira no prazo informado.

### Participação

1. Abrir a página pública pelo UUID e consultar os detalhes do grupo.
2. Em `OPEN`, mostrar formulário com nome e sugestões opcionais; em `DRAWN`, ocultar inscrição.
3. Após POST bem-sucedido, exibir o token individual uma vez e orientar cópia/backup privado.
4. Disponibilizar uma área própria para inserir o token e consultar `/me/result`.
5. Não usar o nome como prova de identidade, nem permitir consulta por nome/ID. Nomes repetidos são válidos.
6. Se a pessoa perdeu o token antes do sorteio, explicar que deve pedir reemissão privada ao organizador; depois do sorteio não há recuperação.

### Administração e restrições

1. Após login, carregar o grupo, participantes e restrições.
2. Em `OPEN`, permitir adicionar/remover pessoas e reemitir tokens. Alertar que a exclusão remove também as restrições relacionadas.
3. Para restrição direcional, mostrar explicitamente “origem não pode tirar destino”. Usar IDs para enviar e nomes para exibir; diferenciar homônimos na interface com uma identificação visual local.
4. Oferecer uma conveniência de reciprocidade como duas chamadas independentes, mostrando o estado efetivo caso uma falhe.
5. Não exibir controles para autosorteio: ele já é proibido sempre.
6. Em `DRAWN`, manter a leitura de participantes/restrições e os detalhes do evento; permitir apenas edição de informações do evento e logout entre as operações administrativas documentadas.

### Realização do sorteio

1. Consultar o estado atual e confirmar ao menos 3 participantes.
2. Mostrar um resumo das pessoas/restrições e confirmação de que a composição ficará bloqueada.
3. Fazer um único POST de sorteio, sem corpo e com o token administrativo do grupo.
4. Em sucesso, atualizar para `DRAWN` e informar que cada pessoa consulta usando seu token privado.
5. Em `IMPOSSIBLE_DRAW`, permanecer em `OPEN` e orientar revisão das restrições. Não há endpoint de pré-validação, diagnóstico de quais restrições causam o conflito ou sugestão automática de solução.
6. Se a conexão cair, consultar novamente o grupo para descobrir se a operação concluiu. Não realizar sorteios automaticamente por temporizador, renderização ou mudança de rota.

### Consulta individual

1. Receber o token em campo privado, manter em memória e consultar `/me/result`.
2. Em `OPEN`, mostrar “Sorteio ainda não realizado” e oferecer atualização manual; polling, se usado, deve ter intervalo moderado e encerrar em `DRAWN` ou 401.
3. Em `DRAWN`, apresentar somente `recipient.name`, sugestões e os dados do evento.
4. Em 401, limpar o resultado anterior e pedir a credencial novamente. Não deixar na tela um resultado de outra pessoa após troca de token ou erro.
5. Nunca adicionar um seletor administrativo para consultar destinatários; a API não oferece essa funcionalidade.

## Armazenamento e transporte seguro de credenciais

- Prefira memória para tokens administrativos e individuais enquanto a aplicação está aberta. Recarregar a página pode exigir autenticação ou reinserção da credencial.
- Evite `localStorage`: um script injetado consegue lê-lo. `sessionStorage` também é acessível a scripts e não elimina risco de XSS. Se persistência for oferecida futuramente, deve ser escolha explícita e informada do usuário, com análise específica; não é uma exigência deste MVP.
- O participante precisa de backup privado do seu token porque não há conta ou recuperação após o sorteio. Ofereça ação explícita de copiar ou salvar a credencial localmente, com orientação para guardá-la privadamente; não grave arquivos automaticamente nem envie a serviços externos.
- Nunca transportar tokens em path/query, analytics, logs, capturas de erros ou toasts. Para MEL-007, o frontend pode montar link individual secreto em fragmento, capturá-lo/removê-lo com history.replaceState e usar Bearer. Não transformar a chave em convite público. Telefone e wa.me pertencem somente ao frontend.
- Envie o token exclusivamente em `Authorization`. Um interceptor Angular deve anexá-lo apenas à URL confiável da API e à categoria correta de rota. Não anexe credenciais a recursos externos ou indiscriminadamente a todas as requisições.
- Não registre corpos de login, cadastro com token, reemissão ou resultado no console, ferramentas de telemetria ou interceptores de depuração. Redija também headers de autenticação em qualquer ferramenta de diagnóstico.
- Não deixe a senha em estados globais, histórico de formulários, serviços persistentes ou logs. Não altere espaços da senha antes de enviar.
- Não agrupe ou exporte credenciais de participantes em um painel do organizador. Quando o organizador adiciona alguém ou reemite acesso, a credencial deve ser entregue privadamente e descartada da memória administrativa após o uso.
- Renderize nome, descrição, local e sugestões como texto, usando interpolação Angular; não use `innerHTML` com conteúdo fornecido pela API. O backend permite texto comum e não deve ser tratado como fonte de HTML confiável.
- Não armazene respostas privadas em um service worker. Limpe resultados e estados de administração ao sair ou trocar de grupo/token.
- O uso de HTTP é para execução local em loopback. Qualquer publicação futura exigirá outra etapa de segurança e transporte; esta implementação não faz deploy.

## Proxy Angular e CORS

O fluxo recomendado no desenvolvimento é o Angular chamar caminhos relativos `/api/v1/...` com proxy para o backend. Exemplo de `proxy.conf.json` no futuro projeto Angular:

```json
{
  "/api": {
    "target": "http://127.0.0.1:8080",
    "secure": false,
    "changeOrigin": true
  }
}
```

Inicie o futuro frontend com `ng serve --proxy-config proxy.conf.json`. Não reescreva o prefixo `/api`. Esse arquivo e comando são orientações para a próxima etapa; nenhum projeto Angular é criado nesta entrega.

Sem proxy, configure a URL base absoluta e mantenha a origem do navegador autorizada no backend. Padrões permitidos: `http://localhost:4200` e `http://127.0.0.1:4200`. O backend permite `GET`, `POST`, `PUT`, `DELETE` e `OPTIONS`, headers `Authorization`, `Content-Type` e `Accept`, e expõe `Location` e `Retry-After`. `allowCredentials` é `false`: não usar `withCredentials: true`. Preflight é tratado pelo Spring. CORS não substitui autenticação nem restringe clientes fora do navegador.

Para outra porta/origem, inicie o backend com `CORS_ORIGINS` como lista separada por vírgulas, por exemplo:

```bash
CORS_ORIGINS=http://localhost:4300,http://127.0.0.1:4300 ./mvnw spring-boot:run
```

Evite a origem `file://` e não adicione `*` para solucionar problemas de configuração. O backend não hospeda nem compila o frontend.

### Configurações do backend relevantes à integração

| Variável de ambiente | Padrão | Efeito |
| --- | --- | --- |
| `SERVER_PORT` | `8080` | Porta; atualizar proxy/base do cliente se mudar |
| `SERVER_ADDRESS` | `127.0.0.1` | Endereço de escuta local |
| `CORS_ORIGINS` | `http://localhost:4200,http://127.0.0.1:4200` | Origens exatas permitidas |
| `ADMIN_SESSION_HOURS` | `8` | Validade de sessão; de 1 a 168 horas; cliente deve usar `expiresAt` real |
| `LOGIN_MAX_ATTEMPTS` | `10` | Tentativas por IP/grupo; teto por IP é três vezes esse valor |
| `LOGIN_WINDOW_SECONDS` | `900` | Janela do limitador e valor conservador de `Retry-After` |
| `DB_URL` | `jdbc:h2:file:./data/amigo-secreto;DB_CLOSE_ON_EXIT=FALSE;LOCK_TIMEOUT=10000` | Banco persistente; não usar o banco de testes no uso normal |
| `DB_USERNAME` | `sa` | Usuário local do banco |
| `DB_PASSWORD` | vazio | Senha local do banco; diferente da senha de cada grupo |

## Estados que a interface deve tratar

| Estado | Comportamento sugerido |
| --- | --- |
| Carregamento inicial | Não exibir dados privados de uma sessão anterior |
| Grupo inexistente | Mensagem de link inválido/indisponível, sem dados residuais |
| Grupo aberto e vazio | Convite para inscrição e painel vazio apropriado |
| Grupo com 1 ou 2 inscritos | Impedir botão de sorteio; informar mínimo de 3 |
| Grupo com 200 inscritos | Informar limite; ocultar nova inscrição quando conhecido |
| Login pendente | Impedir múltiplos cliques |
| Login incorreto ou grupo inexistente | Mensagem neutra, conforme 401 |
| Limite de autenticação | Exibir espera conforme `Retry-After` |
| Sessão expirada/revogada | Limpar área administrativa e pedir login |
| Acesso a outro grupo com token atual | Tratar 403; não copiar automaticamente credencial para o novo grupo |
| Token individual ainda não guardado | Exibir aviso e ação de backup privado |
| Sorteio em andamento | Bloquear novo clique e mutações concorrentes na interface |
| Restrições impossíveis | Manter grupo aberto e permitir revisão |
| Grupo já sorteado | Ocultar mutações bloqueadas e novo sorteio |
| Resultado ainda indisponível | Mensagem normal com opção de atualizar |
| Resultado disponível | Exibir destinatário e evento, sem mapa de resultados |
| Sugestões/descrição/local ausentes | Exibir texto adequado ou omitir bloco, sem mostrar literal `null` |
| Homônimos | Distinguir participantes nas seleções usando ID como chave |
| Conflito por outra aba/organizador | Recarregar estado do servidor |
| Falha de rede após POST | Não duplicar ação automaticamente; verificar estado quando possível |
| Resposta 204 | Concluir ação sem tentar ler JSON |
| Backend desligado/CORS | Mensagem de conexão; não tratar como senha incorreta |

## Exemplos cURL

Os comandos abaixo são exemplos de desenvolvimento; os valores de credenciais são sintéticos. Não copie tokens reais para histórico compartilhado ou logs. As variáveis são mostradas apenas para facilitar a leitura. Nenhum endpoint aceita autenticação por variável de URL.

```bash
API=http://127.0.0.1:8080/api/v1
GROUP_ID=12345678-1234-4234-8234-123456789abc
ADMIN_TOKEN=AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA
PARTICIPANT_TOKEN=BBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBB

# 1. Criar; usar o UUID efetivamente retornado nos próximos comandos.
curl -i -X POST "$API/groups" \
  -H 'Content-Type: application/json' \
  -d '{"name":"Amigo Secreto da Família","organizerName":"Ana","description":"Confraternização de fim de ano","eventDate":"2100-12-20","location":"Salão da família","address":"Rua Exemplo, 10 — salão","minGiftAmount":50.00,"maxGiftAmount":100.00,"adminPassword":"SenhaExemplo!2026"}'

# 2. Consultar grupo público.
curl -i "$API/groups/$GROUP_ID"

# 3. Inscrever participante; guardar o token real retornado privadamente.
curl -i -X POST "$API/groups/$GROUP_ID/participants" \
  -H 'Content-Type: application/json' \
  -d '{"name":"João","giftSuggestions":"Livros de aventura e chocolate"}'

# 4. Login; usar accessToken real nas chamadas administrativas.
curl -i -X POST "$API/groups/$GROUP_ID/admin/sessions" \
  -H 'Content-Type: application/json' \
  -d '{"password":"SenhaExemplo!2026"}'

# 5. Consultar administração/status.
curl -i "$API/groups/$GROUP_ID/admin" \
  -H "Authorization: Bearer $ADMIN_TOKEN"

# 6. Substituir informações editáveis do evento.
curl -i -X PUT "$API/groups/$GROUP_ID/admin" \
  -H "Authorization: Bearer $ADMIN_TOKEN" -H 'Content-Type: application/json' \
  -d '{"name":"Amigo Secreto da Família","organizerName":"Ana","description":"Confraternização de fim de ano","eventDate":"2100-12-20","location":"Salão da família","address":"Rua Exemplo, 10 — salão","minGiftAmount":50.00,"maxGiftAmount":100.00}'

# 8. Listar participantes.
curl -i "$API/groups/$GROUP_ID/admin/participants" \
  -H "Authorization: Bearer $ADMIN_TOKEN"

# 9. Adicionar participante administrativamente.
curl -i -X POST "$API/groups/$GROUP_ID/admin/participants" \
  -H "Authorization: Bearer $ADMIN_TOKEN" -H 'Content-Type: application/json' \
  -d '{"name":"Maria","giftSuggestions":"Café e canecas"}'

# 10. Remover participante antes do sorteio (usar o ID real).
curl -i -X DELETE "$API/groups/$GROUP_ID/admin/participants/3" \
  -H "Authorization: Bearer $ADMIN_TOKEN"

# 11. Reemitir acesso antes do sorteio (invalida o anterior).
curl -i -X POST "$API/groups/$GROUP_ID/admin/participants/1/token" \
  -H "Authorization: Bearer $ADMIN_TOKEN"

# 12. Listar restrições.
curl -i "$API/groups/$GROUP_ID/admin/restrictions" \
  -H "Authorization: Bearer $ADMIN_TOKEN"

# 13. Criar restrição direcional.
curl -i -X POST "$API/groups/$GROUP_ID/admin/restrictions" \
  -H "Authorization: Bearer $ADMIN_TOKEN" -H 'Content-Type: application/json' \
  -d '{"sourceId":1,"targetId":2}'

# 14. Remover uma restrição (usar o ID real retornado).
curl -i -X DELETE "$API/groups/$GROUP_ID/admin/restrictions/10" \
  -H "Authorization: Bearer $ADMIN_TOKEN"

# 15. Sortear; cadastrar pelo menos três participantes válidos antes.
curl -i -X POST "$API/groups/$GROUP_ID/admin/draw" \
  -H "Authorization: Bearer $ADMIN_TOKEN"

# 16. Consultar somente o próprio resultado com token individual real vigente.
curl -i "$API/me/result" \
  -H "Authorization: Bearer $PARTICIPANT_TOKEN"

# 7. Encerrar a sessão administrativa atual; fazê-lo por último neste roteiro.
curl -i -X DELETE "$API/groups/$GROUP_ID/admin/sessions/current" \
  -H "Authorization: Bearer $ADMIN_TOKEN"
```

Os exemplos são operações independentes para demonstrar o contrato; remover pessoas ou reemitir credenciais altera os pré-requisitos das chamadas seguintes. Atualize IDs e tokens após cada resposta e garanta três participantes antes do sorteio.

## Limitações que não devem virar promessas da interface

Não há cadastro de contas, e-mail, telefone, envio de mensagens, recuperação de senha administrativa, troca de senha, edição de participante, autoexclusão pública, exclusão de grupo, reabertura, cancelamento, desfazer sorteio, novo sorteio, refresh token, recuperação de token após o sorteio, consulta global de resultados, paginação, busca de grupos ou exportação administrativa de resultados. O MVP não verifica identidade real: quem possui a credencial individual consegue acessar aquele resultado. Um organizador que adiciona pessoas ou reemite acessos tem contato com esses tokens; a interface deve orientar entrega privada, mas não pode prometer segredo perante alguém que os reteve. O banco e os resultados não têm criptografia de conteúdo em repouso; acesso ao sistema de arquivos fica fora da separação de permissões da API.

A entrada pública em grupos é aberta a quem conhece o UUID e não exige convite individual aprovado. Não há deduplicação por nome nem proteção distribuída contra abuso. O limitador de login é local ao processo. O sorteio usa aleatoriedade segura, mas não oferece prova pública/auditoria criptográfica de imparcialidade ou uniformidade. As garantias de privacidade documentadas dizem respeito aos endpoints e ao isolamento de credenciais implementados, não a uma infraestrutura de produção.


## Homologação pela internet

API prevista: `https://api.amigosecreto.bossawebsolutions.com.br`, preservando `/api/v1`. A origem definitiva do Firebase ainda precisa ser definida e incluída explicitamente em `CORS_ORIGINS` (HTTPS, sem barra final). Não usar wildcard ou cookies/`withCredentials`. Swagger e OpenAPI ao vivo ficam desabilitados no profile publicado; o contrato exportado continua em `openapi.json`.

Criação pública, inscrição pública e consulta individual agora também podem responder **429 / RATE_LIMITED**, com o mesmo JSON `ApiError` e `Retry-After` em segundos. Por IP compartilhado, os padrões são 20 criações, 240 inscrições e 600 consultas em 900 segundos; erros também consomem cota dessas três operações. O limite de login continua 10 por IP/grupo e 30 por IP/900 segundos. Pausar a operação conforme `Retry-After`, inclusive em chamadas sem credencial válida. Não repetir automaticamente POSTs. Rotas, payloads, DTOs e tokens não mudaram. Rejeições pelo Nginx, como corpo acima de 32 KiB, podem não retornar JSON. Consulte o guia e o relatório de preparação para condições de proxy, riscos e validações.


## MEL-001/002/003/005/006/007 — implementação coordenada

Esta versão é incompatível com o frontend anterior que envia/lê `giftAmount`. Não há alias de compatibilidade. Atualizar DTOs/forms e renderizar quatro situações: sem faixa, só mínimo, só máximo, ou ambos (igualdade permitida). Zero é inválido; vazios viram null/omissão. PUT substitui o evento: omitir opcionais ou enviar null limpa seus valores.

`address` e `location` são independentes e visíveis no grupo público, administração e `event` individual. Google Maps será montado no frontend com encodeURIComponent, sem consultas externas no servidor.

Exemplo com organizador participante:

```json
{
  "name": "Natal da família",
  "organizerName": "Ana",
  "eventDate": "2100-12-20",
  "location": "Salão da família",
  "address": "Rua Exemplo, 10, bloco B — referência livre",
  "minGiftAmount": 50.00,
  "maxGiftAmount": 100.00,
  "adminPassword": "SenhaNova!2026",
  "organizerParticipant": {"name": "Ana", "giftSuggestions": "Livros e chocolate"}
}
```

A resposta terá `group.participantCount: 1` e `organizerParticipant: {participant, token}`. Sem opt-in, contador zero e resposta null. Mostrar/guardar a chave individual sem confundi-la com senha/token administrativo. Não refazer a inscrição depois de criação com opt-in; não repetir POST automaticamente após falha de rede. Não há login automático, troca/recuperação de senha ou novo endpoint.

MEL-006: histórico local deve conter apenas {id, name}; nunca senha/token/sessão. O link frontend contém UUID e exige login no endpoint existente `/api/v1/groups/{groupId}/admin/sessions`. Remover do histórico é somente local; não solicitar listagem global.

MEL-007: frontend pode gerar, por exemplo, `https://<FRONTEND>/meu-segredo#key=<CHAVE>` e abrir wa.me com mensagem codificada. O fragmento é decisão do frontend e não é enviado no HTTP. Capturar/remover da barra, validar 43 caracteres e usar Bearer. Preservar `/meu-segredo` sem fragmento para inserção manual. Não enviar telefone ao backend. Chaves reemitidas invalidam os links anteriores; chaves não aparecem em listagens.

Banco: por autorização explícita de reinício do produto em desenvolvimento, a V1 foi remodelada e exige base nova. V1 anterior gera erro de checksum; não usar repair/clean para adaptação automática. Não foi feita limpeza real. Publicar frontend e backend coordenadamente com backup/base nova planejados. Se voltar a ser necessário preservar a base antiga, não publicar esta V1 remodelada: criar uma migration incremental aprovada.
