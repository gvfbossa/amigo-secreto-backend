# Operação Noel — backend

API Java 21 / Spring Boot 3.5.16, Maven Wrapper, Spring Security, Validation, JPA/Hibernate, Flyway e H2. Uma conta por usuário (nome, e-mail e senha) administra e participa de vários grupos. Sem serviços externos ou perfil global de administrador.

## Versão de autenticação por conta

O modelo anterior foi removido: não há senha administrativa por grupo, Bearer, chaves individuais, reemissão, links secretos ou participantes sem conta. O frontend publicado anterior é **incompatível**; a publicação deverá coordenar as versões adaptadas de frontend e backend.

O frontend local já foi adaptado à conta única em tarefa própria. Esta correção do ciclo CSRF mantém seus contratos; os resultados atuais da revalidação estão em [RELATORIO_CORRECAO_CSRF_BACKEND.md](RELATORIO_CORRECAO_CSRF_BACKEND.md), relatório local ignorado pelo Git. Publicação e domínio personalizado continuam pendentes de aprovação operacional.

Somente a V1 foi remodelada, conforme autorização. **É necessária base nova**; bancos anteriores falham por checksum e não são alterados. Não executar Flyway repair, baseline ou clean. Esta implementação não apaga nenhum banco persistente/publicado.

## Desenvolvimento

Requisitos: JDK 21, porta local livre e internet no primeiro download do Wrapper/dependências.

```bash
./mvnw spring-boot:run
./mvnw -B -ntp clean verify
java -jar target/amigo-secreto-1.0.0.jar
```

Por padrão: `127.0.0.1:8080`, H2 em `./data/amigo-secreto`, Hibernate `validate`, console H2 desabilitado. Não executar contra um arquivo com schema anterior. Para testar sem tocar no banco local existente:

```bash
DB_URL='jdbc:h2:mem:noel-development;DB_CLOSE_DELAY=-1' ./mvnw spring-boot:run
```

O profile `test` usa H2 em memória e cotas maiores; `container` usa `0.0.0.0:8080`, `/app/data`, cookies Secure, origens HTTPS/proxies explícitos e desabilita Swagger/OpenAPI. As configurações comuns ficam em `application.yml`. `local` não tem arquivo separado: usa os padrões locais.

Resultados desta entrega: [relatório local de autenticação](RELATORIO_REFACTOR_AUTENTICACAO_BACKEND.md), ignorado pelo Git.

Documentação local: `/swagger-ui/index.html` e `/v3/api-docs`. Contrato exportado: [openapi.json](openapi.json). Fluxos e exemplos completos: [FRONTEND_HANDOFF.md](FRONTEND_HANDOFF.md). Operação futura: [GUIA_PUBLICACAO_BACKEND.md](GUIA_PUBLICACAO_BACKEND.md).

## Endpoints

Todos começam por `/api/v1`. JSON, sem autenticação por query/path/header Authorization.

| Método | Caminho | Acesso |
| --- | --- | --- |
| GET | `/auth/csrf` | Público; obter CSRF |
| POST | `/auth/register` | Público com CSRF; cadastra e autentica |
| POST | `/auth/login` | Público com CSRF; autentica |
| GET | `/auth/me` | Conta; valida sessão e consulta usuário |
| PUT | `/auth/me` | Conta; altera próprio nome/e-mail globais, sem renovar sessão |
| POST | `/auth/logout` | Conta com CSRF; revoga sessão atual |
| POST | `/groups` | Conta; cria grupo próprio |
| GET | `/groups/{groupId}` | Convite público |
| POST | `/groups/{groupId}/participants` | Conta; inscreve a si mesmo |
| GET / PUT | `/groups/{groupId}/participants/me` | Própria participação; consulta/altera sugestões em OPEN e DRAWN |
| GET | `/me/groups` | Conta; arrays administered/participating |
| GET / PUT | `/groups/{groupId}/admin` | Proprietário |
| GET | `/groups/{groupId}/admin/participants` | Proprietário |
| DELETE | `/groups/{groupId}/admin/participants/{participantId}` | Proprietário, OPEN |
| GET / POST | `/groups/{groupId}/admin/restrictions` | Proprietário; mutação OPEN |
| DELETE | `/groups/{groupId}/admin/restrictions/{restrictionId}` | Proprietário, OPEN |
| POST | `/groups/{groupId}/admin/draw` | Proprietário, OPEN |
| GET | `/groups/{groupId}/result` | Própria participação |

Toda mutação exige o header `X-CSRF-TOKEN` e o cookie CSRF correspondente, inclusive cadastro/login. Grupo/participação são identificados pela sessão; não enviar nome/ID de organizador ou participante. Somente restrições/remoção usam IDs administrativos, validados no grupo.

## Sessão e publicação

Sessão opaca aleatória de 256 bits; somente SHA-256 persistido. BCrypt custo 12 para senhas. Cookie de autenticação **HttpOnly, host-only, Path=/, SameSite=Lax**, Secure no container, prefixo `__Host-`, Max-Age até 30 dias. Expiração absoluta no servidor; sem renovação silenciosa. Login/cadastro geram nova sessão, revogam a anterior daquele navegador e rotacionam CSRF. Logout revoga a sessão atual; outros dispositivos podem ter sessões independentes da mesma conta. Não usa JSESSIONID ou JWT.

CORS permite credenciais somente nas origens exatas configuradas. A SPA deve usar `withCredentials: true` apenas na API, obter CSRF de `GET /auth/csrf` em JSON, mantê-lo em memória e reenviá-lo no header das mutações. O token mascarado evita repetição do segredo CSRF em respostas comprimidas. Cookies CSRF são HttpOnly e não autenticam. Não guardar credenciais no localStorage/sessionStorage ou URLs. Não configurar logs de corpos/headers Cookie/Set-Cookie, senhas, SQL com valores ou DEBUG de autenticação.

O bootstrap CSRF não recebe query nem corpo. Leituras autenticadas e mutações comuns preservam seu cookie; o token mascarado pode ser reutilizado em sequência. Apenas cadastro/login/logout bem-sucedidos fazem a limpeza prevista nas transições de autenticação, exigindo novo bootstrap. Restaurar a identidade por cookie não é um novo login. A política STATELESS do Spring é compartilhada com o configurer, com invocação explícita das estratégias; não há SessionManagementFilter inferindo autenticação por requisição. CsrfFilter, máscara XOR, validação do header e cookies permanecem ativos.

**Requisito de publicação:** frontend e API devem estar sob HTTPS no mesmo site (`bossawebsolutions.com.br`), em origens distintas se necessário. O nome do domínio personalizado ainda será aprovado. Os atuais `https://amigo-secreto-fde61.web.app` e `https://api.amigosecreto.bossawebsolutions.com.br` são cross-site: esta configuração Lax não autentica essa combinação. SameSite=None não resolve bloqueios de terceiros no Safari/outros navegadores e não é usado como alternativa improvisada. DNS/Firebase/Nginx não foram alterados. Não publicar este backend isoladamente.

## Regras preservadas

Até 200 participantes, mínimo 3 para sorteio único; estados OPEN/DRAWN; restrições direcionais, sem autosorteio e sem destinatários repetidos. Sorteio impossível não grava resultados. Após DRAWN, composição/restrições/sorteio congelam; detalhes do evento continuam editáveis. Organizador só entra no sorteio se também participar. Nomes vêm da conta; homônimos continuam possíveis entre contas distintas. Proprietário nunca recebe resultados de outros participantes.

`minGiftAmount`/`maxGiftAmount` são independentes e opcionais, positivos até `9999999999.99`, duas casas, máximo ≥ mínimo. Endereço livre opcional de até 1000 unidades UTF-16, local 250, descrição/sugestões 2000, nomes 100. Data civil hoje/futuro. PUT substitui os opcionais: reenviar os que devem permanecer. Local/endereço são públicos para quem conhece o UUID do convite. Campos desconhecidos são rejeitados.

E-mail: strip nas extremidades, minúsculas com Locale.ROOT, até 254 unidades UTF-16; sem remover pontos/plus ou inferir provedor. Unicidade no banco inclusive em concorrência. E-mail **não é verificado**. Senha: oito pontos de código, maiúscula, minúscula, dígito Unicode e pontuação/símbolo; Unicode bem formado e até 72 bytes UTF-8, sem trim/normalização/truncamento. Confirmação idêntica obrigatória no cadastro. Não há confirmação de e-mail, recuperação/troca de senha, telefone, mensageria, exclusão de grupo, reabertura ou novo sorteio.

O usuário pode editar nome/e-mail globais por PUT `/auth/me`; a sessão continua vinculada ao UUID, com os mesmos cookies/CSRF e expiração absoluta. PUT exige ambos os campos; e-mail duplicado retorna 409 EMAIL_UNAVAILABLE sem alteração parcial. Sugestões são editáveis somente pelo próprio participante em `/groups/{groupId}/participants/me`, até 2000 unidades UTF-16, inclusive após o sorteio sem mudar os pares. Null, omitido ou branco limpa sugestões. Contratos detalhados no handoff e em openapi.json.

## Configuração e operação

| Variável | Padrão local | Finalidade |
| --- | --- | --- |
| `SERVER_ADDRESS`, `SERVER_PORT` | `127.0.0.1`, `8080` | Escuta local |
| `DB_URL`, `DB_USERNAME`, `DB_PASSWORD` | H2 em `./data`, `sa`, vazio | Banco local; container usa volume/credenciais externas |
| `CORS_ORIGINS` | localhost:4200 e 127.0.0.1:4200 (HTTP) | Origens exatas; container exige HTTPS |
| `TRUSTED_PROXY_IPS` | vazio | IPs literais autorizados; obrigatório no container |
| `SESSION_DAYS` | `30` | Expiração absoluta, de 1 a 30 dias |
| `COOKIE_SECURE` | `false` | Somente HTTP local; container fixa true e rejeita false |
| `LOGIN_MAX_ATTEMPTS`, `LOGIN_WINDOW_SECONDS` | `10`, `900` | Por e-mail/IP; teto por IP = triplo |
| `PUBLIC_RATE_WINDOW_SECONDS` | `900` | Janela de cotas por IP/operação |
| `ACCOUNT_REGISTER_LIMIT` | `30` | Cadastros/IP/janela |
| `GROUP_CREATE_LIMIT`, `PARTICIPANT_JOIN_LIMIT`, `INDIVIDUAL_RESULT_LIMIT` | `20`, `240`, `600` | Criação, inscrição, resultado por IP |

Limites em memória, contagem inclui falhas, bounded em 10 mil chaves por limitador e reinicia com o processo; preflight não consome cota. Cadastro conta antes da validação; login conta payloads válidos antes de BCrypt e não distingue existência da conta. Login não bloqueia globalmente a conta por ataques originados de outro IP. Ajustar cotas para conexões compartilhadas; não há defesa distribuída ou limpeza automática de grupos.

[Dockerfile](Dockerfile) multi-stage Temurin 21, Wrapper com testes, JRE/curl e UID10001. [Compose](docker-compose.yml) consome imagem pronta, porta exclusivamente `127.0.0.1:${HOST_PORT}:8080`, volume H2, limites/logs/healthcheck. [Ambiente exemplo](.env.example) sem segredos. Proxy/IP real mantidos com confiança explícita; Nginx deve sobrescrever forwarded headers. `GET /actuator/health` retorna só UP/DOWN e verifica DB; restringir externamente. Uma instância H2; backup offline, restauração e rollback compatível no guia.

O banco/backups não são criptografados pela aplicação; operadores da máquina podem ler dados/resultados. Sem verificação de e-mail não existe comprovação de titularidade/identidade, e uma conta perdida não tem recuperação nesta versão. Revisar esses limites com os usuários antes de disponibilizar.
