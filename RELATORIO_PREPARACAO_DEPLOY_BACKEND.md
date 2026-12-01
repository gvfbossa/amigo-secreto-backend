# Relatório de preparação do backend para publicação

Data: 01/12/2026. Escopo: preparação local do backend Amigo Secreto para homologação, sem publicação, acesso à VPS, envio de imagem ou commit.

## Resumo executivo

A aplicação foi preparada para a arquitetura Firebase Hosting → HTTPS/Nginx/Certbot existentes → container Java 21 na Contabo → H2 persistente. Foram criados Dockerfile, Compose configurável, profile `container`, CORS explícito, identificação de cliente por proxies autorizados, limites proporcionais nas operações públicas e healthcheck mínimo com verificação do banco. A execução local sem profile explícito foi preservada. Rotas, DTOs, credenciais, regras de negócio, migração V1 e algoritmo de sorteio foram mantidos.

O Maven concluiu `clean verify` com **43 testes aprovados**, sem falhas, erros ou testes ignorados. O Dockerfile também concluiu o build executando esses 43 testes. A validação funcional Docker está registrada adiante com suas evidências; não confundir os testes locais com validação da infraestrutura Contabo/Nginx/Firebase, ainda pendente.

## Análise inicial

Foram examinados os fontes de controllers, serviços, filtros de segurança, DTOs, tratamento de erros, entidades/repositórios, configuração Spring, Flyway V1 e testes existentes, além de `README.md`, `FRONTEND_HANDOFF.md`, `openapi.json` e `RELATORIO_IMPLEMENTACAO.md`.

O backend já tinha H2 em arquivo, Hibernate `validate`, Flyway, BCrypt 12, Bearer opaco persistido como hash, controles de acesso por grupo, erro genérico, corpo JSON limitado a 32 KiB e limite de 200 participantes. A escuta local era `127.0.0.1`; CORS permitia Angular local. O limitador de login usava `getRemoteAddr()` sem reconhecimento de proxy e não havia proteção de frequência na criação/inscrição/consulta individual. Não foi necessário alterar o domínio, o schema ou o sorteio.

O workspace já apresentava arquivos do projeto não rastreados antes da tarefa. Nenhum commit ou operação destrutiva do Git foi realizado.

## Arquivos criados

- `Dockerfile`: build Temurin JDK 21 via Wrapper, testes e imagem final JRE 21/curl, UID/GID 10001.
- `.dockerignore`: allowlist de arquivos de build e fontes; exclui banco local, configuração privada, `.env`, `.git`, relatórios e artefatos.
- `docker-compose.yml`: imagem previamente publicada, porta variável somente em loopback, volume H2, saúde, recursos e rotação de logs.
- `.env.example`: todas as variáveis operacionais, comentários, campos desconhecidos vazios e valores seguros para limites.
- `src/main/resources/application-container.yml`: diferenças necessárias para publicação.
- `src/main/java/br/com/bws/amigosecreto/config/TrustedProxyConfig.java`: `RemoteIpValve` com IPs literais exatos.
- `src/main/java/br/com/bws/amigosecreto/config/PublicRateLimitFilter.java`: proteção antes da leitura do corpo/autenticação nas três operações públicas adicionais.
- `src/main/java/br/com/bws/amigosecreto/application/service/PublicRateLimiter.java`: limites por operação/IP, relógio injetado, expiração e memória limitada.
- `src/test/java/br/com/bws/amigosecreto/PublicRateLimiterTest.java`: cotas, expiração, capacidade e conexão familiar compartilhada.
- `src/test/java/br/com/bws/amigosecreto/PublishedIntegrationTest.java`: profile publicado com HTTP real/MockMvc, CORS, saúde, rate limit e proxy.
- `src/test/java/br/com/bws/amigosecreto/config/DeploymentConfigurationTest.java`: rejeição de CORS e proxies ausentes/permissivos/inválidos.
- `deploy/nginx/amigo-secreto.conf.example`: referência para adaptação manual ao vhost/Certbot existentes.
- `deploy/validation/docker_smoke.py`: smoke test local com projeto, rede, porta e volumes temporários exclusivos; limpeza restrita ao próprio projeto.
- `GUIA_PUBLICACAO_BACKEND.md`: comandos futuros, persistência, segurança, atualização, rollback, backup e restauração.
- `RELATORIO_PREPARACAO_DEPLOY_BACKEND.md`: este relatório, na raiz do backend.

## Arquivos alterados

- `pom.xml`: adicionado apenas `spring-boot-starter-actuator`, gerenciado pelo Spring Boot existente.
- `src/main/resources/application.yml`: configuração comum de saúde, limites públicos, proxies, tratamento seguro de erros e shutdown; sem duplicação das configurações comuns no profile publicado.
- `src/main/java/br/com/bws/amigosecreto/config/SecurityConfig.java`: CORS validado, Accept permitido, filtro de proteção pública e liberação exclusiva de GET `/actuator/health`.
- `src/main/java/br/com/bws/amigosecreto/config/OpenApiErrorsConfig.java`: documentação de 429/Retry-After nas operações protegidas adicionais.
- `src/test/resources/application-test.yml`: cotas maiores somente para a suíte preexistente, mantendo H2 em memória.
- `.gitignore`: ignora `.env.*` reais, preserva `.env.example` e ignora cache Python.
- `README.md`: execução local, publicação, novas configurações/limites e links operacionais.
- `FRONTEND_HANDOFF.md`: CORS, confiança em proxy e tratamento adicional de 429.
- `openapi.json`: exportado novamente do JAR; documenta 429 nas novas operações, preservando a URL de desenvolvimento portátil.

## Decisões técnicas e profiles

| Execução | Comportamento |
| --- | --- |
| Sem profile explícito / `local` | Configuração base; IDE preservada, loopback:8080, H2 `./data`, Swagger/OpenAPI e CORS Angular locais |
| `container` | `0.0.0.0:8080`, H2 `/app/data`, CORS HTTPS/proxies explícitos, documentação desabilitada |
| `test` | H2 em memória e cotas elevadas para testes existentes; não utilizar na VPS |

A imagem usa `eclipse-temurin:21-jdk-noble` para build e `eclipse-temurin:21-jre-noble` para execução. O Wrapper Maven existente foi preservado. A imagem final recebe somente o JAR da aplicação, além do JRE/ferramentas do sistema; as fontes e dependências de build ficam no estágio intermediário. As bases foram confirmadas no catálogo oficial. Para reprodutibilidade de release, registrar/pinar digests e atualizá-los periodicamente.

Java inicia diretamente pelo entrypoint em formato exec e recebe sinais de encerramento; o Spring realiza shutdown gracioso. A JVM usa até 70% da memória do container para heap e encerra em falta de memória. O Compose limita a 768 MiB, 1 CPU e 128 processos; filesystem raiz somente leitura, `/tmp` de 64 MiB, capabilities removidas e logs `json-file` de 10 MiB × 3. `unless-stopped` reinicia processos encerrados; estado unhealthy sozinho não reinicia automaticamente o container.

Durante a validação, o Docker instalado via Snap recusou executar qualquer binário com `no-new-privileges:true` (`operation not permitted`), inclusive `id`. Comparação isolada confirmou funcionamento com UID 10001, capabilities removidas e filesystem somente leitura. A opção adicional incompatível foi retirada; nenhuma política global da máquina foi alterada. Não há init externo no Compose: Java é PID 1 e não cria subprocessos de negócio. É possível avaliar `no-new-privileges` posteriormente na VPS, após confirmar suporte e execução efetiva.

## Variáveis de ambiente

Todos os nomes e comentários constam de `.env.example`; tabela operacional detalhada no guia.

| Variáveis | Uso / padrão |
| --- | --- |
| `DOCKER_IMAGE`, `IMAGE_TAG` | Repositório Docker Hub e versão; obrigatórios, sem valores inventados |
| `HOST_PORT` | Porta livre obrigatória; publicação exclusivamente em 127.0.0.1 |
| `SPRING_PROFILES_ACTIVE` | `container` no Compose/imagem |
| `CORS_ORIGINS` | Obrigatória; lista exata HTTPS, sem wildcard |
| `TRUSTED_PROXY_IPS` | Obrigatória; IPs literais exatos dos peers autorizados |
| `DB_USERNAME`, `DB_PASSWORD` | Obrigatórios no Compose; definir antes do primeiro banco, não registrar em Git |
| `ADMIN_SESSION_HOURS` | 8; intervalo permitido de 1 a 168 horas |
| `LOGIN_MAX_ATTEMPTS`, `LOGIN_WINDOW_SECONDS` | 10 e 900; teto por IP de 30 |
| `PUBLIC_RATE_WINDOW_SECONDS` | 900 segundos |
| `GROUP_CREATE_LIMIT`, `PARTICIPANT_JOIN_LIMIT`, `INDIVIDUAL_RESULT_LIMIT` | 20, 240 e 600 por IP/janela |
| `JAVA_TOOL_OPTIONS` | `-Xms128m`, sem segredos pois a JVM registra essa variável |

`SERVER_ADDRESS`, `SERVER_PORT` e `DB_URL` continuam disponíveis no desenvolvimento. O profile publicado fixa endereço/porta interna/caminho H2 apropriados à imagem. A porta externa é independente e configurada por `HOST_PORT`. Arquivos `.env` reais são ignorados pelo Git e não entram no contexto Docker. Campos desconhecidos estão vazios no exemplo, impedindo publicação acidental com valores presumidos.

## Persistência

H2 em `/app/data/amigo-secreto.mv.db`, volume nomeado por projeto Compose. UID/GID 10001 e diretório 0700; volume novo herda permissões da imagem. Bind mounts e restaurações precisam respeitar esse usuário. O banco local em `./data` permanece independente. Flyway V1 inalterado e Hibernate `validate` mantido. A imagem não inclui dados de testes nem grupos anteriores; a primeira inicialização em volume novo parte de schema vazio.

Recriação/atualização do container conserva o volume. Não mudar inadvertidamente o nome do projeto Compose nem executar `down -v`/prune na operação publicada. Instância única, sem AUTO_SERVER, replicação ou cluster.

O guia define backup com backend parado, arquivo tar protegido e checksum, armazenamento fora da VPS e restauração em volume vazio separado com imagem/credenciais compatíveis. Não se recomenda cópia do arquivo aberto. Rollback de imagem exige compatibilidade de schema/formato H2; Flyway não desfaz migrações. Restauração anterior pode perder alterações posteriores ao backup.

## Segurança e identificação do IP real

Os controles existentes de Bearer, BCrypt, grupo/papel, CSRF stateless, corpo, limite de participantes e erros padronizados foram preservados. Não há cookies CORS, wildcard ou liberação automática de origens locais em `container`. Origens publicadas ausentes, HTTP ou malformadas impedem a criação da configuração CORS. GET/POST/PUT/DELETE/OPTIONS e Authorization/Content-Type/Accept são permitidos; Location/Retry-After são expostos.

A interpretação automática de headers do Spring fica desabilitada. Uma `RemoteIpValve` explícita recebe somente IPs exatos autorizados, sem os defaults amplos de confiança em redes privadas do Tomcat. IPv4/IPv6 literais são aceitos, sem CIDR/hostname/wildcard. Conexões de peers não autorizados não alteram IP ou protocolo com XFF/XFP; `Forwarded`, `X-Real-IP`, host/porta encaminhados não definem a identidade. O limitador continua usando `getRemoteAddr()`, agora resolvido pela valve quando a conexão é autorizada.

A cadeia XFF é percorrida da direita até o primeiro salto não confiável. Isso depende de Nginx sobrescrever XFF com `$remote_addr` e XFP com `$scheme`, limpar outros headers e não aceitar `real_ip_header` externo sem cadeia autorizada. O Nginx deve usar o loopback do host; dentro do container, o peer costuma ser o gateway Docker. O guia explica a inspeção inicial da rede e a confirmação do peer por comportamento HTTPS. Revalidar após recriar a rede. Não basta autorizar literalmente 127.0.0.1 nem toda sub-rede privada.

O host e sua rede Docker são parte da fronteira de confiança. Processos locais com acesso à porta podem simular o Nginx; não anexar serviços não confiáveis à rede. A aplicação não oferece identificação segura de IP caso alguém publique sua porta diretamente ou configure proxies indevidos. CDN/balanceador adicional exige revisão da estratégia.

## Alterações no rate limit e abuso

O login preserva 10 tentativas por IP/grupo e 30 por IP em 900 segundos, incluindo sucessos que chegam ao serviço. O JSON e o Retry-After conservador existentes foram mantidos. Agora recebe o IP real resolvido pelo proxy autorizado.

As outras cotas são por IP/operação, compartilhadas entre todos os grupos: 20 criações, 240 inscrições e 600 consultas individuais por 900 segundos. Cotas separadas evitam uma consulta bloquear criação ou inscrição. Os padrões comportam uma família de até 200 inscritos na mesma conexão, com alguma margem; consultas permitem aproximadamente três acessos por participante em uma janela. Não há limite baixo por participante/token que prejudique uso compartilhado. Administradores continuam sujeitos ao limite de 200 participantes do grupo; inscrições administrativas não consomem a cota pública de inscrição.

O filtro fica depois do CORS e antes do corpo/autenticação, incluindo solicitações inválidas e tokens inexistentes nas três cotas novas; preflight não consome cota. Ambos os mapas são limitados a 10 mil chaves e descartam janelas expiradas. Não foram adicionados Redis, CAPTCHA ou serviços externos.

## Impactos nos contratos da API

Nenhuma rota/payload/DTO de negócio ou mecanismo de credencial foi alterado. O único comportamento adicional relevante para o frontend é **429 / RATE_LIMITED / Retry-After** também em POST `/api/v1/groups`, POST `/api/v1/groups/{groupId}/participants` e GET `/api/v1/me/result`. A resposta mantém o `ApiError` existente. O cliente deve pausar a operação e respeitar o header, sem repetir POST automaticamente. Os novos erros estão no OpenAPI e no handoff.

Foi acrescentado GET `/actuator/health`, interno à operação, com status mínimo. Swagger/OpenAPI deixam de ser acessíveis ao vivo no profile `container`; o contrato exportado permanece disponível no repositório. CORS pode rejeitar com texto e o Nginx pode produzir erro não JSON; preservar tratamento de falhas de infraestrutura no cliente.

## Testes e build Maven

- Suíte preexistente após as primeiras mudanças: **32 testes**, todos aprovados.
- `./mvnw -B -ntp clean verify`: **BUILD SUCCESS**, **43 testes**, zero falhas/erros/ignorados; JAR executável gerado. Duração observada: **26,778 s**.
- Dentro do build Docker: **43 testes**, zero falhas/erros/ignorados e **BUILD SUCCESS**.
- Novos testes: 3 de rate limit público, 2 de configuração e 6 de integração publicada.
- Verificados CORS permitido/negado, todos os métodos solicitados e Accept/Authorization/Content-Type, preflight, ausência de credenciais, exposição de Retry-After, rejeição de origens locais em container, ausência de documentação/console/endpoints internos, erro sem valores sensíveis, cotas antes da autenticação, memória limitada, expiração e 240 inscrições por IP.
- Testes com Tomcat real em porta aleatória: clientes separados pelo proxy; peer não autorizado tentando falsificar XFF/XFP/Forwarded/X-Real-IP; cadeia XFF interrompida em salto não confiável; HTTPS/HSTS somente de peer autorizado; login por IP resolvido.
- Saúde com H2 disponível: 200 e somente UP. Pool fechado propositalmente no teste: 503 e somente DOWN. O warning/stacktrace do indicador no log do teste é esperado; não é retornado ao cliente.
- Exportação real de `/v3/api-docs` a partir do JAR local em porta aleatória e H2 em memória; processo encerrado normalmente. Não foi usada a porta/banco da IDE.

A primeira tentativa de teste HTTP no sandbox falhou por bloqueio de socket (`Operation not permitted`); a suíte foi repetida com autorização fora do sandbox e passou. A primeira imagem foi construída com uma versão anterior do teste que fechava o banco antes de outros métodos; a ordem foi corrigida explicitamente, e o build completo da imagem passou. Não há testes ignorados para contornar falhas.

Evidências locais ignoradas pelo Git: `target/validation/deploy-maven-verify.log`, `target/surefire-reports/`, `target/validation/deploy-docker-build.log`, `target/validation/contract-export.log`.

## Validações Docker

**Resultado: aprovado — 29 verificações funcionais.** Imagem local `amigo-secreto-deploy-validation:local`, ID `sha256:7cc72da8402698e722cf024f343468b68cadccb5f57f2bcbb8aab2c241c72347`. Docker Engine 29.8.0 e Compose v5.5.1. O nome local da imagem não corresponde a um push para registro.

Executado `docker build -t amigo-secreto-deploy-validation:local .`, com Maven Wrapper e testes no build. Depois, `python3 deploy/validation/docker_smoke.py` usou o Compose entregue com projeto aleatório `amigo-deploy-validation-b06e1c62`, porta livre escolhida automaticamente, origens/credenciais sintéticas e volumes exclusivos.

Validações efetivas:

1. Volume inicialmente sem arquivo H2; inicialização cria schema vazio e Flyway aplica V1.
2. Container inicia e healthcheck fica healthy; endpoint retorna somente UP.
3. Porta publicada exclusivamente no loopback, confirmada por inspeção Docker.
4. UID efetivo 10001, diretório de dados gravável, fontes/`.env` ausentes em `/app`; curl e tar disponíveis.
5. Swagger/OpenAPI retornam 404; outro endpoint Actuator retorna 401.
6. Preflight autorizado com os três headers funciona; origem não autorizada retorna 403.
7. Grupo fictício, sessão administrativa e participante criados por HTTP real.
8. IP do gateway confere com o peer confiável; XFP HTTPS resulta em HSTS.
9. Dois IPs encaminhados têm cotas independentes; excesso retorna 429, Retry-After e exposição CORS.
10. Container foi efetivamente substituído (ID diferente); grupo, participante, sessão e credencial individual persistiram. Flyway validou V1 e informou que nenhuma migração adicional era necessária.
11. Backup do H2 com backend parado usando o comando tar do guia; arquivo conferido.
12. Restauração em segundo volume vazio com UID 10001; backend reaberto e grupo/participante conferidos.
13. Containers, redes e volumes temporários criados pela validação foram removidos, sem prune nem manipulação de outros projetos. A imagem local e o cache de build permanecem disponíveis.

Evidências: `target/validation/docker-smoke-result.json`, `target/validation/deploy-docker-smoke.log`, `target/validation/docker-first-start.log`, `target/validation/docker-recreated.log` e backup sintético `target/validation/docker-smoke-backup.tar.gz`. Esses artefatos são locais e ignorados pelo Git. Os arquivos temporários de ambiente com credenciais sintéticas foram removidos pelo script.

Não foram executados nginx -t, conexão à VPS, DNS/TLS/Certbot reais, chamadas ao Firebase ou Docker Hub login/push. A validação foi local; arquitetura e suporte a recursos do Docker na Contabo precisam ser confirmados antes da publicação.

## Riscos e limitações

- H2, tokens/resultados e backups sem criptografia em repouso; operador/host têm acesso. Proteger permissões e criptografar o destino do backup.
- Instância única e interrupção durante manutenção/backup; não escalar sobre o mesmo arquivo.
- Rate limit em memória reinicia no processo, não é distribuído e pode afetar IP compartilhado. Ataques distribuídos e crescimento lento do disco não são impedidos.
- UUID público permite inscrição enquanto aberto; não há verificação de identidade. Um usuário pode criar múltiplos registros até os limites.
- Consulta de evento público não recebe nova cota de aplicação; é leitura simples e não revela participantes/resultados. Ataques de volume contra esse e outros caminhos ainda dependem da capacidade/controles de rede da VPS.
- Não existe expiração/limpeza automática de grupos, recuperação de senha ou expiração de tokens individuais. Monitorar uso de disco e credenciais conforme a homologação evoluir.
- Healthcheck sinaliza indisponibilidade, mas não configura monitoramento externo ou autorrecuperação de processo vivo unhealthy.
- Configurações extras por variáveis Spring podem sobrepor proteções; manter somente as variáveis operacionais aprovadas, sem ativar outros processadores de Forwarded.
- Tags de base móveis e arquitetura da máquina de build precisam ser consideradas em cada release.
- A configuração Nginx é referência com placeholders; `nginx -t`, DNS, certificados e tráfego público da infraestrutura existente não foram validados nesta tarefa.

## Pendências e informações para publicação

**Contabo:** usuário/endereço de acesso, diretório operacional, arquitetura CPU, versões Docker/Compose e suporte aos recursos usados, capacidade livre de RAM/CPU/disco, porta livre escolhida, nome do projeto/volume, credenciais H2 dedicadas, responsável por backups/monitoramento e política de retenção. Confirmar acesso externo bloqueado à porta direta e que outros containers não acessam a rede do backend.

**Nginx/Certbot:** vhost e includes reais, DNS A/AAAA do domínio provisório, certificado/caminhos e renovação já existentes, porta escolhida, peer TCP efetivo observado no container, revisão de diretivas real_ip herdadas, sobrescrita/limpeza de headers e restrição dos caminhos internos. Adaptar manualmente a referência, validar e recarregar apenas na etapa de publicação autorizada.

**Firebase/frontend:** projeto/domínio(s) reais e origens HTTPS exatas, URL base da API, preservação do prefixo `/api/v1`, ausência de cookies/withCredentials e tratamento de 429/Retry-After nas três operações adicionais. Autorizar explicitamente qualquer preview necessário. Nenhum arquivo do frontend foi alterado.

**Docker Hub:** namespace/repositório reais, credenciais de autenticação, visibilidade do repositório, arquitetura alvo e tag/digest de release/rollback. Build local de teste não significa publicação; nenhum login, push ou deploy foi executado.

## Entrega e operação

O procedimento completo e os comandos futuros estão em [GUIA_PUBLICACAO_BACKEND.md](GUIA_PUBLICACAO_BACKEND.md). A infraestrutura real deve ser configurada posteriormente com os valores acima, sem reutilizar os valores sintéticos dos smoke tests.
