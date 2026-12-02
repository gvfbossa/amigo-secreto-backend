# Checkpoint técnico — Operação Noel / Amigo Secreto

Atualizado em **02/12/2026**. Documento de continuidade; não contém credenciais. Esta tarefa apenas criou este arquivo, sem alterar código ou executar testes, commit, push ou deploy.

## 1. Repositórios e estado confirmado

| Projeto | Caminho absoluto | HEAD consultado |
| --- | --- | --- |
| Backend | `/home/gvfbossa/Bossa Web Solutions/workspace/backend/amigo-secreto` | `5212359` — melhorias MEL do backend |
| Frontend | `/home/gvfbossa/Bossa Web Solutions/workspace/frontend/amigo-secreto` | `9058f51` — melhorias MEL do frontend |

Ambos estavam sem alterações no `git status` antes deste checkpoint. As melhorias dos dois projetos estão implementadas e versionadas. O frontend tem também o commit `83b71c4` da responsividade aprovada. Relatórios/evidências locais ignorados pelo Git podem não acompanhar um clone novo.

O usuário informou que a aplicação já está publicada. As tarefas desta sessão não publicaram versões nem consultaram produção; o estado efetivamente instalado na VPS/Firebase não foi verificado. Não confundir HEAD local, build aprovado e versão publicada.

## 2. Arquitetura e tecnologias

- **Backend:** Java 21, Spring Boot 3.5.16, Maven Wrapper, Spring MVC, Security, Bean Validation, Data JPA/Hibernate, Flyway, H2 e Actuator; springdoc 2.10.1 para OpenAPI local. Monólito em `br.com.bws.amigosecreto`, organizado em `web/controller`, `application/{dto,mapper,service,validation,exception}`, `domain/{entity,repository}` e `config`.
- **Frontend:** Angular 20.3, TypeScript strict, componentes standalone, Router com carregamento sob demanda, Reactive Forms, Signals, HttpClient/RxJS; Tailwind CSS 4, estilos semânticos existentes, Lucide, fontes locais Poppins/Playfair Display, QR Code local. Jasmine/Karma, Playwright/Chrome e Axe para validação. Node 22.13.1/npm 10.9.2 registrados na documentação.
- **Persistência atual:** H2 em arquivo, uma única instância; Flyway inicializa/valida migrations e Hibernate usa `ddl-auto=validate`. PostgreSQL foi usado somente em teste isolado de SQL; não é o banco de runtime e não há driver/configuração PostgreSQL na aplicação.
- **Publicação configurada:** Firebase Hosting → API HTTPS no Nginx/Certbot existentes → imagem Docker Java na VPS Contabo/Ubuntu → volume H2. Não há contas centralizadas, Redis, cluster, mensageria ou serviços externos de autenticação.

## 3. Funcionalidades e regras vigentes

Fluxo principal: criar grupo, compartilhar convite/QR público, inscrever participantes, administrar evento/participantes/restrições, realizar sorteio definitivo e consultar o próprio resultado individualmente.

- Grupo possui UUID público não previsível e estados `OPEN`/`DRAWN`. Não existe listagem pública de grupos.
- Até **200 participantes**, pelo menos **3** para sortear. Homônimos permitidos; identificar pessoas por ID.
- Restrições são direcionais, entre participantes distintos do mesmo grupo. Ninguém tira a si mesmo; cada participante recebe e é destinatário uma vez. Combinação impossível retorna erro sem concluir sorteio. Algoritmo existente preservado.
- Sorteio é único e persistido. Em `DRAWN`, inscrição, exclusão de participante, reemissão, alteração de restrições e novo sorteio ficam bloqueados. Detalhes do evento continuam editáveis após o sorteio, sem alterar pares.
- `eventDate` é data civil ISO, hoje ou futura na criação/edição; não converter para UTC causando troca de dia. Instantes de auditoria/sessão são UTC.
- Limites de texto: grupo/organizador/participante 100, descrição/sugestões 2000, local 250 e endereço 1000 unidades UTF-16. Textos são aparados no servidor; opcionais brancos tornam-se `null`. Senhas nunca são aparadas/normalizadas.
- Sem recuperação/troca de senha, recuperação por telefone, exclusão de grupo, edição de participante, reabertura ou novo sorteio. Não implementar backlog sem solicitação.

| MEL | Estado atual e decisões |
| --- | --- |
| **001 — valores** | `giftAmount` removido integralmente; usar `minGiftAmount`/`maxGiftAmount`, opcionais e independentes. Positivos, até duas casas e `9999999999.99`; máximo ≥ mínimo, igualdade permitida. Java `BigDecimal`, SQL `NUMERIC(12,2)`. Frontend valida antes de converter, não arredonda inválidos nem transforma vazio em zero; formatação BR centralizada em `GiftRangePipe`/`formatGiftRange`: ausência, mínimo, máximo, faixa ou valor igual. |
| **002 — endereço** | `location` preservado e `address` opcional independente, texto livre até 1000 UTF-16. Visível nas consultas públicas/administrativas/individuais; organizador recebe aviso dessa publicidade. Maps gerado só no frontend com `https://www.google.com/maps/search/?api=1&query=` + `encodeURIComponent(address)`, sem API externa; nova aba com `noopener noreferrer`. |
| **003 — senha** | Novas senhas exigem 8 pontos de código Unicode, maiúscula, minúscula, dígito decimal e pontuação/símbolo, no máximo 72 bytes UTF-8 e Unicode bem formado. Espaço/marca combinante não satisfaz especial. BCrypt custo 12. Login legado não exige complexidade nova, somente senha não vazia, Unicode bem formado e limite de bytes. Frontend usa `TextEncoder`, checklist e mostrar/ocultar; aceita colagem/gerenciadores. |
| **004 — sucesso visual** | Exclusivamente frontend: SVG local de presente dourado/vermelho com confirmação verde em `public/themes/christmas/group-success.svg`, acessível e sem animação excessiva. |
| **005 — organizador participante** | Checkbox inicialmente desmarcado. Opt-in envia somente `organizerParticipant: {name, giftSuggestions}` na criação; omitido/`null` não inscreve. Backend reutiliza inscrição e cria grupo/participante na mesma transação, com rollback integral. Resposta devolve acesso individual opcional. Frontend não faz segunda inscrição nem retentativa automática da criação; distingue convite, administração e segredo. Criação não autentica administrativamente. |
| **006 — meus grupos** | Backend existente suficiente, sem endpoint novo. Frontend `/meus-grupos`, opção no desktop/mobile, histórico local exclusivo de UUID/nome, deduplicado e atualizado após criação/login/leitura administrativa. Seleção verifica sessão; sem sessão válida vai ao login. Remoção é só local, sem DELETE; 404/falha temporária não apaga registro. Corrupção/indisponibilidade do storage tratadas. |
| **007 — WhatsApp individual** | Telefone opcional exclusivamente no frontend, em memória; nunca enviado ao backend, persistido ou registrado. Link individual `/meu-segredo#CHAVE`, captura/remoção antes do Router; captura também em `popstate`/`hashchange`, incluindo fragmento malformado. Aceita adicionalmente `#key=CHAVE` e entrada manual antiga. Abre somente `wa.me` com número normalizado e mensagem codificada; usuário confirma envio. Mantém cópia/entrada manual/reemissão. Sem Meta API ou recuperação por telefone. |

## 4. Contratos e autenticação

Fontes de verdade: `openapi.json`, `FRONTEND_HANDOFF.md`, DTOs/controllers do backend e testes. Não inventar propriedades ou interpretar paths da API como rotas HTML.

Base funcional: `/api/v1`. São **16 endpoints**, sem query parameters:

| Método(s) | Caminho após `/api/v1` | Acesso |
| --- | --- | --- |
| POST | `/groups` | Público: criação |
| GET | `/groups/{groupId}` | Público: dados do evento, sem participantes/resultados |
| POST | `/groups/{groupId}/participants` | Público: inscrição |
| POST | `/groups/{groupId}/admin/sessions` | Público: login com senha do grupo |
| GET / PUT | `/groups/{groupId}/admin` | Administrativo do grupo |
| DELETE | `/groups/{groupId}/admin/sessions/current` | Administrativo: logout/revogação |
| GET / POST | `/groups/{groupId}/admin/participants` | Administrativo |
| DELETE | `/groups/{groupId}/admin/participants/{participantId}` | Administrativo |
| POST | `/groups/{groupId}/admin/participants/{participantId}/token` | Administrativo: reemissão |
| GET / POST | `/groups/{groupId}/admin/restrictions` | Administrativo |
| DELETE | `/groups/{groupId}/admin/restrictions/{restrictionId}` | Administrativo |
| POST | `/groups/{groupId}/admin/draw` | Administrativo |
| GET | `/me/result` | Individual |

- Credenciais Bearer opacas, não JWT: 256 bits aleatórios, Base64URL sem padding, 43 caracteres; somente hashes SHA-256 persistidos. Tipos administrativo/individual independentes, sem intercâmbio, autorização por grupo. Senhas em BCrypt 12.
- Sessão administrativa expira em 8 h por padrão, com logout/revogação. Chave individual não tem expiração automática; reemissão antes do sorteio invalida a anterior. Não expor chaves em listagens/resultados administrativos/logs.
- Frontend mantém sessões/chave individual somente em memória; interceptor restrito aos endpoints/origem da API. Sem cookies, `withCredentials` ou autenticação centralizada. `localStorage` somente `operacao-noel.admin-groups.v1` com `{id,name}`; sem senha/token/telefone. Nenhum `sessionStorage` novo.
- Link administrativo real: `/grupos/UUID/admin`; login `/grupos/UUID/admin/entrar` ou `/organizador`; convite `/grupos/UUID`; resultado `/meu-segredo`. Histórico `/meus-grupos`; criação `/criar-grupo`.
- Criação recebe campos do evento e `adminPassword`, com `organizerParticipant` opcional; resposta contém `group`, `participationPath`, `adminLoginPath`, `organizerParticipant` nulo ou `{participant,token}`. Esses dois paths são endpoints de API, não páginas.
- Inscrição recebe somente `{name,giftSuggestions}` e retorna `{participant,token}`. Resultado é `{status,event,recipient}`; destinatário sem ID/credencial, nulo antes do sorteio.
- **PUT é substitutivo**: reenviar todos os opcionais a preservar. Omissão/`null` limpa campos; sem PATCH. `giftAmount`, telefone e outros campos desconhecidos são rejeitados com 400.
- JSON máximo 32 KiB; `Content-Type` somente quando houver corpo. GET/DELETE/sorteio/reemissão sem corpo. Resposta 204 sem JSON. Erros `ApiError`, sem detalhes internos/valor secreto; 401 para credencial inválida, 403 para grupo sem permissão, 429 com `Retry-After`.

## 5. Banco e decisão histórica que prevalece

Apesar da exigência inicial de preservar a base antiga, o usuário depois autorizou recomeçar a base e determinou **remodelar a migration original, sem criar nova migration**. A implementação alterou apenas `V1__initial_schema.sql`, retirando `gift_amount` e incluindo os novos campos. Não há V2, alias legado ou conversão ambígua para mínimo/máximo.

Uma base com V1 antiga falha na validação de checksum do Flyway; não há `clean`, `repair` ou reset automático. Nenhum banco existente/publicado foi apagado. A autorização histórica não significa executar reset de produção em tarefas futuras: o pedido posterior do frontend proibiu expressamente reset/acesso a banco publicado. Qualquer operação real exige escopo operacional explícito, backup e coordenação das versões. Não aplicar repair para mascarar incompatibilidade.

## 6. Publicação, segurança de proxy e operação

- API de produção configurada no frontend: `https://api.amigosecreto.bossawebsolutions.com.br/api/v1`. Desenvolvimento `/api/v1`, com proxy para `127.0.0.1:8080`; frontend local `127.0.0.1:4200`.
- Firebase: projeto configurado `amigo-secreto-fde61`, hosting `dist`, rewrite SPA para `/index.html`. Não mudar domínio/configuração/diretório de build nem inferir origem CORS definitiva a partir do ID; conferir origem efetivamente aprovada.
- Backend sem profile explícito (ou `local`, configuração base): `127.0.0.1:8080`, H2 em `./data`, Swagger/OpenAPI locais habilitados, console H2 desabilitado. `test`: H2 em memória. `container`: `0.0.0.0:8080`, H2 `/app/data`, Swagger/OpenAPI desabilitados, CORS/proxies obrigatórios.
- Dockerfile multi-stage Temurin 21 JDK/JRE Noble, Maven Wrapper com testes, somente JAR no estágio final, UID/GID 10001, `/app/data` gravável, JVM em exec e shutdown gracioso. `curl` existe para saúde.
- Compose consome imagem já publicada, sem código na VPS; bind **somente** `127.0.0.1:${HOST_PORT}:8080`, volume `h2-data:/app/data`, `unless-stopped`, 768 MiB/1 CPU/128 PIDs, raiz read-only, `/tmp` temporário, capabilities removidas e logs 10 MiB × 3. Não escalar sobre o arquivo H2. Unhealthy isoladamente não reinicia container.
- `.env.example` documenta imagem/tag, porta, profile, origens, proxies, credenciais DB e limites. Valores reais não pertencem ao Git/imagem/checkpoint. Não há porta de host, namespace Docker Hub ou certificado real definidos no exemplo.
- CORS: origens HTTPS exatas explícitas no container, sem wildcard/credenciais; métodos GET/POST/PUT/DELETE/OPTIONS; Authorization/Content-Type/Accept; expõe `Retry-After`. Local preserva Angular loopback.
- `TrustedProxyConfig` usa Tomcat `RemoteIpValve` com IPs literais exatos autorizados; processamento genérico de forwarded headers desativado. Peer pode ser gateway Docker, não loopback. Não confiar em toda sub-rede/CIDR nem em headers externos.
- Nginx deve sobrescrever `X-Forwarded-For` com `$remote_addr` e `X-Forwarded-Proto` com `$scheme`, limpar `Forwarded` e demais encaminhados, sem `$proxy_add_x_forwarded_for` nesta topologia. Revisar diretivas `real_ip` herdadas. Backend/rede devem impedir acesso de clientes não autorizados que contornem o Nginx. Referência em `deploy/nginx/amigo-secreto.conf.example`, adaptável ao vhost/Certbot existentes, sem assumir caminhos de certificados.
- Rate limit em memória: janela pública 900 s, criação 20/IP, inscrição 240/IP, consulta individual 600/IP; login 10/IP/grupo por 900 s com teto compartilhado por IP de 3×. Contagem/erros e IP real são tratados; limites configuráveis. Reinício zera cotas, não há proteção distribuída/limpeza automática de grupos.
- GET `/actuator/health` expõe somente estado, com verificação DB; demais endpoints internos restritos. Nginx deve restringir saúde ao loopback e bloquear Actuator/Swagger/OpenAPI/H2 externamente. Corpo limitado a 32 KiB também no proxy.
- Volume preserva dados na recriação/atualização. Backup consistente de H2 com backend parado; restauração em volume vazio, permissões UID 10001 e imagem/schema compatíveis. Comandos e rollback em `GUIA_PUBLICACAO_BACKEND.md`. Não copiar arquivo de banco em uso nem apagar volumes alheios.
- Infraestrutura real, DNS/TLS/renovação, porta livre, origem Firebase, IP efetivo do proxy, arquitetura CPU e tag/digest ainda precisam ser conferidos na etapa operacional autorizada. Nada disso foi validado remotamente nesta sessão.

## 7. Validações mais recentes (registradas; não repetidas neste checkpoint)

| Etapa | Resultado e alcance |
| --- | --- |
| Backend MEL | `./mvnw -B -ntp clean verify`: **92 aprovados**, zero falhas/erros/ignorados, BUILD SUCCESS; JAR final com 18 verificações HTTP reais. |
| Banco MEL | V1 nova, reinicialização e recusa segura da V1 antiga testadas; rollback de opt-in e login legado testados. SQL V1 validado em PostgreSQL 16.8 temporário: 6 combinações válidas e 8 rejeições. Não equivale a runtime/Flyway da aplicação em PostgreSQL. |
| Docker, preparação anterior | Build e smoke local aprovados com 43 testes da versão pré-MEL; incluiu non-root, saúde, Flyway, CORS, proxy/rate limit, recriação/persistência, backup/restauração. **Imagem Docker não foi reconstruída/revalidada após MEL**; smoke script foi atualizado. |
| Frontend MEL | `npm test`: **62 aprovados**. `npm run test:e2e`: **35 aprovados**, sem retries. `npm run build -- --configuration production`: sucesso, inicial 449,52 kB / transferência 101,81 kB, budgets preservados. |
| Visual/a11y MEL | 168 estados em 12 dimensões sem overflow horizontal/erros JS, 56 auditorias Axe sem violações nas tags WCAG verificadas. 96 capturas antes/depois; 36 regiões preservadas sem pixels diferentes. Cabeçalho alterado intencionalmente pelo menu administrativo. |
| Responsividade anterior | 35 unitários/14 E2E; 312 estados finais, 104 auditorias Axe, 81 comparações desktop sem diferença. Essa suíte foi preservada e reexecutada na entrega MEL. |

Dimensões: 320×568, 360×640, 390×844, 412×915, 430×932, 768×1024, 1024×768, 1280×720, 1440×900, 1920×1080, mais 390×700 e 360×560 para altura útil reduzida.

Integração frontend real usou JAR atualizado e H2 **novo em memória**, não banco local persistente/produção. Validou opt-in, acessos separados, sorteio, edição posterior, reemissão/invalidação e logout. Login legado tem testes reais no backend e simulados/unitários no frontend. Não houve teste físico iPhone/Safari/leitor de tela nem envio real por WhatsApp. Servidores temporários da validação foram encerrados.

## 8. Diretrizes para continuar

- Confirmar diretório, `git status`, contratos e instruções locais antes de editar. Respeitar repositório/escopo autorizado; frontend usa backend só para consulta quando assim solicitado.
- Preservar arquitetura, funcionalidades, separação de papéis e algoritmo de sorteio. Injeção exclusivamente por construtor, inclusive testes; sem `@Autowired` em campos. Angular standalone, sem `any`/dependências/abstrações desnecessárias.
- Preservar identidade natalina, paleta, fontes, ilustração do Noel, composição da home, desktop aprovado e responsividade. Reutilizar componentes/estilos, áreas de toque adequadas, sem overflow/redesign geral.
- Não guardar senha/token no histórico; telefone só em memória no frontend; segredo somente por Bearer na API. Não registrar segredos em logs/analytics/traces. Link individual é credencial pessoal; wa.me depende de confirmação manual, sem garantia de entrega/identidade.
- Não repetir automaticamente criação/inscrição em falha ambígua. Não enfraquecer/desabilitar testes nem aumentar budgets para contornar falha. Executar testes/build proporcionais às alterações e relatar somente validações efetivamente realizadas.
- Não alterar ambientes/URLs/Firebase, acessar produção/VPS, executar sudo ou mudar configurações globais sem escopo específico. Sem commit/push/deploy automático. Atuar autonomamente nas decisões rotineiras; documentar bloqueios de regra, segurança ou dados para avaliação.
- Relatórios/evidências de melhorias e responsividade ficam fora de commits conforme `.gitignore` de cada projeto. Este checkpoint é um arquivo documental novo, sem commit automático.
- Publicação futura exige coordenar backend/frontend: contrato antigo `giftAmount` é incompatível, V1 mudou e requer base nova. Confirmar backup, janela, imagem/tag e origem CORS; não publicar isoladamente presumindo compatibilidade. Revalidar Docker atual e dispositivos reais antes da liberação operacional.

## 9. Referências e pontos de entrada

**Raiz do backend:**

- `README.md`, `FRONTEND_HANDOFF.md`, `openapi.json`: execução, contratos e regras detalhadas.
- `RELATORIO_IMPLEMENTACAO_MELHORIAS_BACKEND.md`: decisão de remodelar V1, MEL, testes e incompatibilidades; arquivo local ignorado.
- `RELATORIO_PREPARACAO_DEPLOY_BACKEND.md`, `GUIA_PUBLICACAO_BACKEND.md`, `RELATORIO_IMPLEMENTACAO.md`: histórico técnico/operacional; documentos mais recentes prevalecem sobre contratos antigos.
- `src/main/resources/application*.yml`, `db/migration/V1__initial_schema.sql` sob resources; `Dockerfile`, `docker-compose.yml`, `.env.example`, `deploy/nginx/amigo-secreto.conf.example` e `deploy/validation/`.
- Evidências locais: `target/surefire-reports/`, `target/validation/` (Maven, HTTP/JAR, SQL PostgreSQL e Docker anterior).

**Raiz do frontend:**

- `README.md`, `openapi.json`, `FRONTEND_HANDOFF.md` local: contratos e execução.
- `RELATORIO_IMPLEMENTACAO_MELHORIAS_FRONTEND.md`, `RELATORIO_REFACTOR_RESPONSIVIDADE.md`, `RELATORIO_IMPLEMENTACAO_FRONTEND.md`: relatórios locais ignorados, com limites e orientação manual.
- `mel-review/index.html`, `mel-review/validation/final-summary.json`, `responsive-review/index.html`, `tests/artifacts/`: evidências locais ignoradas.
- `src/app/core/{models,services,interceptors,guards}`, `src/app/features/`, `shared/{utils,pipes,components}`, `src/main.ts`: contratos, acessos, histórico, formulários e captura antecipada de fragmento.
- `tests/e2e/`, `tests/support/start-backend.py`: regressão e integração descartável. O helper exige JAR já compilado e porta 8080 livre; aborta se ocupada, escreve apenas no frontend. Não usar teste de mutação contra produção.

Para retomar: ler este checkpoint, conferir HEAD/status atuais e consultar o relatório da área afetada antes de planejar a próxima alteração. Não há nova implementação autorizada por este documento.
