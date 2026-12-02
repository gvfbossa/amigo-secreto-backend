# Guia de publicação do backend

Este guia prepara uma publicação futura de homologação com instância única: Firebase Hosting → HTTPS/Nginx/Certbot existentes → `127.0.0.1:<HOST_PORT>` → container Java 21 → H2 no volume `/app/data`. Nenhum comando de publicação foi executado nesta preparação. Execute comandos da VPS somente na etapa posterior autorizada, com uma conta já habilitada para Docker; este guia não instala serviços nem altera permissões globais.

## Publicação coordenada da autenticação por conta

Esta versão substitui integralmente senhas por grupo, Bearer e chaves individuais por contas e cookies. Exige frontend adaptado, **base nova** e domínio de frontend HTTPS sob `bossawebsolutions.com.br`, no mesmo site da API. O nome ainda será aprovado. A combinação atual `amigo-secreto-fde61.web.app` → `api.amigosecreto.bossawebsolutions.com.br` é cross-site e não autentica com SameSite=Lax. Não usar SameSite=None/localStorage como contorno. CORS não supera bloqueio de terceiros no Safari e outros navegadores.

Não alterar DNS/Firebase/Nginx nem publicar antes de aprovação dos testes e da adaptação do frontend. O frontend publicado anterior é incompatível. Consultar `FRONTEND_HANDOFF.md` e o relatório local `RELATORIO_REFACTOR_AUTENTICACAO_BACKEND.md`.

Somente V1 foi remodelada por autorização: usuários, propriedade dos grupos, participações únicas e sessões revogáveis. Banco anterior falha por checksum. Nenhum banco persistente foi acessado/apagado. Não usar repair/baseline/clean. Na etapa operacional futura, responsável fará backup offline e preparará um volume novo, preservando o antigo para rollback com imagem/frontend correspondentes. Não iniciar imagem antiga no schema novo ou vice-versa.

## Cookies, CORS e CSRF

Cookie de sessão `__Host-noel-session`: Secure, HttpOnly, host-only, Path=/, SameSite=Lax, Max-Age até 30 dias; expiração absoluta/revogação no servidor, somente SHA-256 armazenado. Sem Domain compartilhado entre subdomínios. Cookie CSRF `__Host-noel-csrf` também Secure/HttpOnly/Lax; GET `/api/v1/auth/csrf` fornece token mascarado em JSON, mantido em memória pela SPA. Header `X-CSRF-TOKEN` obrigatório em todas as mutações, inclusive register/login/logout. Após cadastro/login/logout renovar CSRF. Não configurar caches nas respostas autenticadas ou no bootstrap CSRF. Não registrar Cookie, Set-Cookie, corpos de autenticação ou SQL com valores.

A SPA deve usar withCredentials somente na API. CORS aceita credenciais em origens exatas, sem wildcard; Content-Type/Accept/X-CSRF-TOKEN; expõe Location/Retry-After. Nginx deve preservar Cookie/Set-Cookie, Origin e X-CSRF-TOKEN sem reescrever Domain/Path/SameSite, sem duplicar CORS. Não cachear `/api/v1/`. Verificar configurações/includes existentes na futura adaptação manual. A referência Nginx é somente exemplo e não foi instalada/modificada na VPS.

Antes da publicação validar em HTTPS no domínio aprovado: cadastro automático, login, CSRF, reabertura do navegador, logout/revogação, expiração e Safari/iPhone/Chrome móvel. O domínio web.app poderá continuar servindo uma página pública, mas não deve ser considerado origem funcional autenticada desta versão.

## Valores a definir

| Valor | Como obter |
| --- | --- |
| `<DOCKERHUB_NAMESPACE>/<REPOSITORY>` | Conta e repositório reais no Docker Hub |
| `<VERSION>` | Tag de release imutável, por exemplo uma versão aprovada pela equipe |
| `<VPS_USER>`, `<VPS_HOST>`, `<DEPLOY_DIR>` | Acesso e diretório existentes na Contabo |
| `<HOST_PORT>` | Porta TCP livre, sem conflito com serviços existentes |
| `CORS_ORIGINS` | Origem HTTPS personalizada aprovada do frontend, no mesmo site da API; sem caminho/barra final |
| `TRUSTED_PROXY_IPS` | IP(s) exato(s) do peer TCP do Nginx observado dentro do container |
| `DB_USERNAME`, `DB_PASSWORD` | Usuário dedicado e senha forte definidos antes de criar o banco |
| TLS/DNS | DNS de `api.amigosecreto.bossawebsolutions.com.br`, vhost e certificados existentes |

Os valores obrigatórios ficam vazios em `.env.example` propositalmente. Não há conta Docker Hub, senha, origem Firebase ou porta de VPS presumida.

## Profiles e configurações

Sem profile explícito, a IDE e `./mvnw spring-boot:run` continuam usando `127.0.0.1:8080`, H2 em `./data`, CORS local Angular e Swagger/OpenAPI. `SERVER_PORT`, `SERVER_ADDRESS` e `DB_URL` continuam disponíveis no desenvolvimento. `test` usa banco em memória.

O profile `container` usa `0.0.0.0:8080`, banco `jdbc:h2:file:/app/data/amigo-secreto;DB_CLOSE_ON_EXIT=FALSE;LOCK_TIMEOUT=10000`, Swagger/OpenAPI desabilitados e exige origens HTTPS explícitas, proxies explícitos e credenciais do banco. O console H2 permanece desabilitado em todos os ambientes. Flyway continua aplicando V1 e Hibernate valida, sem criação automática de tabelas. Nenhum dado fictício ou banco local é copiado.

| Variável | Configuração publicada |
| --- | --- |
| `DOCKER_IMAGE`, `IMAGE_TAG` | Imagem publicada e tag obrigatórias |
| `HOST_PORT` | Porta obrigatória vinculada exclusivamente a `127.0.0.1` |
| `SPRING_PROFILES_ACTIVE` | `container`; não usar `test` ou execução local na VPS |
| `CORS_ORIGINS` | Lista obrigatória de origens HTTPS exatas, com credenciais CORS; sem wildcard |
| `TRUSTED_PROXY_IPS` | Lista obrigatória de IPs literais exatos, sem hostname/CIDR/wildcard |
| `DB_USERNAME`, `DB_PASSWORD` | Obrigatórios no Compose; preservar os mesmos nas atualizações |
| `SESSION_DAYS` | `30`, permitido entre 1 e 30, expiração absoluta |
| `LOGIN_MAX_ATTEMPTS` | `10` por e-mail/IP; teto por IP = 3 vezes |
| `LOGIN_WINDOW_SECONDS` | `900`; janela e `Retry-After` conservador do login |
| `PUBLIC_RATE_WINDOW_SECONDS` | `900`; janela das operações limitadas |
| `ACCOUNT_REGISTER_LIMIT` | `30` cadastros de conta por IP/janela |
| `GROUP_CREATE_LIMIT` | `20` criações por IP/janela, entre todos os grupos |
| `PARTICIPANT_JOIN_LIMIT` | `240` inscrições autenticadas por IP/janela, entre todos os grupos |
| `INDIVIDUAL_RESULT_LIMIT` | `600` consultas individuais por IP/janela, com ou sem sessão válida |
| `JAVA_TOOL_OPTIONS` | `-Xms128m`; opções adicionais da JVM, nunca segredos |

Limites precisam ser positivos. Os limites públicos contam inclusive erros, antes de ler JSON/validar CSRF e autenticar sessão. Preflight não consome cota. O limite de login existente continua contando tentativas com payload válido, antes do BCrypt. Os mapas são limitados a 10 mil chaves cada. Os limites reiniciam com o processo e o esgotamento da capacidade também resulta em 429. Ajustar limites com base no uso legítimo observado, especialmente conexões compartilhadas.

## Build e Docker Hub — executar posteriormente na máquina de build

Requisitos: Docker/Compose recentes, acesso às imagens oficiais Temurin, JDK 21 para Maven local. Confira a arquitetura da VPS; os comandos abaixo geram imagem para a arquitetura do Docker local. Se a máquina de build e a VPS forem diferentes, usar buildx com `--platform <PLATAFORMA_DA_VPS>` e saída local/publicação conforme o procedimento da equipe.

```bash
./mvnw -B clean verify
docker build --pull -t amigo-secreto:local .
docker login
docker tag amigo-secreto:local <DOCKERHUB_NAMESPACE>/<REPOSITORY>:<VERSION>
docker push <DOCKERHUB_NAMESPACE>/<REPOSITORY>:<VERSION>
```

O Dockerfile também executa `clean verify` com Maven Wrapper no estágio de build. A imagem final contém JRE 21, curl para healthcheck, bibliotecas do sistema e o JAR; não contém JDK, fontes avulsos, testes, relatórios, `.env` ou arquivos H2. Revise atualizações das imagens base e dependências antes de cada release. Tags de base acompanham atualizações; para releases reproduzíveis, registrar/pinar digests aprovados e atualizar periodicamente.

## Validação Docker local opcional

O smoke test usa a imagem local abaixo, cria um projeto Compose aleatório com porta/rede/volumes exclusivos e remove seus próprios recursos ao terminar. Não usa o banco local da IDE nem publica imagem. Exige Python 3 padrão e acesso autorizado ao Docker.

```bash
docker build -t amigo-secreto-auth-validation:local .
python3 deploy/validation/docker_smoke.py
```

Os resultados, logs e backup de dados fictícios ficam em `target/validation`, ignorado pelo Git; o arquivo temporário de ambiente é removido. Os resultados atuais e o alcance do teste estão em target/validation e no relatório de autenticação; não confundir com os 29 checks históricos da preparação. No Docker Snap local, a opção adicional `no-new-privileges` impediu executar binários e foi removida do Compose; foram mantidos usuário não root, capabilities removidas e filesystem somente leitura. Java recebe SIGTERM diretamente como PID 1, sem init externo.

## Preparação futura da VPS

Enviar somente os arquivos operacionais; nenhum código-fonte é necessário:

```bash
ssh <VPS_USER>@<VPS_HOST> 'mkdir -p <DEPLOY_DIR>'
scp docker-compose.yml .env.example <VPS_USER>@<VPS_HOST>:<DEPLOY_DIR>/
ssh <VPS_USER>@<VPS_HOST>
cd <DEPLOY_DIR>
cp .env.example .env
chmod 600 .env
```

Editar `.env` com editor disponível. Em valores sensíveis do Compose, aspas simples evitam interpolação de `$`. Não executar `source .env`. Não compartilhar saída de `docker compose config` ou `docker inspect` contendo ambiente. Credenciais de registro privado, se necessárias, são configuradas com `docker login` na VPS.

Todos os comandos seguintes usam o mesmo projeto `amigo-secreto-hml`, no diretório com `.env`:

```bash
docker compose -p amigo-secreto-hml config --quiet
docker compose -p amigo-secreto-hml pull
docker compose -p amigo-secreto-hml create
```

`create` cria rede/volume/container, sem iniciar Java. Para conhecer a rede antes da primeira inicialização, pode-se preencher temporariamente `TRUSTED_PROXY_IPS=192.0.2.1` (endereço reservado de documentação) somente para `create`; não iniciar o backend com esse valor. Consultar o gateway da rede criada:

```bash
docker network inspect amigo-secreto-hml_backend --format '{{(index .IPAM.Config 0).Gateway}}'
```

O gateway é o candidato usual ao IP de origem das conexões do Nginx pelo loopback. Confirmar o peer efetivo nessa instalação Docker; não presumir `127.0.0.1` nem confiar em toda a sub-rede. Preencher `TRUSTED_PROXY_IPS` com o IP exato e iniciar:

```bash
docker compose -p amigo-secreto-hml up -d --wait --wait-timeout 180
docker compose -p amigo-secreto-hml ps
docker compose -p amigo-secreto-hml logs --tail=150 backend
curl --fail http://127.0.0.1:<HOST_PORT>/actuator/health
```

Antes de abrir o vhost, uma chamada feita no host com `X-Forwarded-Proto: https` deve produzir HSTS se o peer autorizado estiver correto:

```bash
curl -i http://127.0.0.1:<HOST_PORT>/actuator/health -H 'X-Forwarded-Proto: https'
```

Se faltar `Strict-Transport-Security`, investigar o peer TCP real com as ferramentas de rede disponíveis ao operador e corrigir a lista; não ampliar para redes privadas inteiras. Revalidar se a rede for recriada ou a configuração Docker mudar. Com tráfego real, verificar que IPs de clientes distintos têm cotas independentes e que mudar headers externos não muda a cota do cliente.

A aplicação deve responder apenas `{"status":"UP"}`; falha de banco retorna 503/DOWN. O healthcheck roda a cada 30 segundos, espera até 90 segundos de inicialização e usa curl presente na imagem. `unhealthy` sinaliza intervenção: a política `unless-stopped` reinicia processos encerrados, não reinicia automaticamente um processo que permaneça vivo e unhealthy.

## Persistência e permissões

O volume nomeado `amigo-secreto-hml_h2-data` é montado em `/app/data`; seu nome depende do projeto Compose. Não mudar o nome do projeto inadvertidamente: isso aparentaria um banco vazio por criar outro volume. Não usar `docker compose down -v`, `docker volume prune` nem excluir o volume ao atualizar. `up --force-recreate` e `pull` preservam os dados.

Java roda como UID/GID `10001:10001`; a imagem prepara `/app/data` com esse dono e modo 0700. O volume nomeado novo herda esse diretório. O Compose usa filesystem raiz somente leitura, `/tmp` limitado, capacidades removidas e memória de 768 MiB/1 CPU/128 processos. Reavaliar os limites conforme a capacidade da VPS e outros serviços. A JVM reserva até 70% do limite de memória para heap, deixando espaço nativo. Evitar core dumps e restringir acesso aos backups/volume.

Se substituir por bind mount, o operador deve preparar previamente o diretório para UID/GID 10001, sem permissões globais de escrita; não se tenta corrigir permissões com root no entrypoint. Um volume restaurado também precisa permitir leitura/escrita a esse usuário. Apenas uma instância pode abrir esse banco; não escalar o serviço nem executar duas versões simultaneamente no volume. Não alterar a senha no `.env` esperando alterar a credencial já gravada no H2: mudanças de credencial exigem manutenção específica.

## Nginx, TLS e IP real

Adaptar manualmente [deploy/nginx/amigo-secreto.conf.example](deploy/nginx/amigo-secreto.conf.example) ao vhost existente. O arquivo possui placeholders e não deve ser ativado literalmente. Não presume caminhos de certificados ou layout de includes. Preservar a renovação Certbot e o desafio ACME existentes; validar a configuração com `nginx -t` e aplicar com o mecanismo autorizado da VPS.

Condições de segurança:

1. Nginx é o único ponto público, termina HTTPS e encaminha para `127.0.0.1:<HOST_PORT>`. Confirmar externamente que a porta do backend não está acessível. Containers na mesma rede e processos do host são parte da fronteira de confiança; não anexar serviços não confiáveis à rede.
2. Nginx **sobrescreve** `X-Forwarded-For` com `$remote_addr` e `X-Forwarded-Proto` com `$scheme`. Não usar `$proxy_add_x_forwarded_for`, que preservaria entrada arbitrária. Limpar `Forwarded`, `X-Real-IP`, `X-Forwarded-Host/Port/Prefix/Ssl/By`.
3. Auditar `real_ip_header`/`set_real_ip_from` herdados: `$remote_addr` precisa representar a conexão real. CDN, balanceador ou outro proxy antes do Nginx exigem nova análise de confiança; não estão previstos nesta topologia.
4. A aplicação usa uma `RemoteIpValve` do Tomcat com IPs literais exatos, substituindo a confiança padrão em redes privadas. `server.forward-headers-strategy=none` evita uma segunda interpretação automática. Headers RFC `Forwarded`, host e porta encaminhados não são usados. A cadeia XFF é percorrida da direita até o primeiro IP não confiável. Só o peer autorizado pode alterar IP/protocolo observados pelo Spring.
5. Não ativar outro `ForwardedHeaderFilter` ou a estratégia `framework/native` por variável externa. Não publicar porta em `0.0.0.0` no host. Qualquer processo local com acesso à porta pode simular o Nginx; a estratégia pressupõe host confiável.

O exemplo preserva `/api/v1/`, limita corpo a 32 KiB, preserva Cookie/Set-Cookie, X-CSRF-TOKEN, Origin/CORS e Retry-After e define timeouts. Não adicionar CORS duplicado no Nginx. Respostas 413 do proxy podem ter corpo HTML: o frontend deve tolerar erros de infraestrutura.

`/actuator/health` fica acessível pelo loopback e é negado a clientes externos no vhost. Demais caminhos Actuator, H2 e documentação são bloqueados pelo Nginx e não expostos pelo profile. Não há endpoints env, metrics, beans, threads, heapdump ou detalhes de saúde públicos. Confirmar esses bloqueios externamente depois da adaptação.

## Firebase e domínio do frontend

Manter API `https://api.amigosecreto.bossawebsolutions.com.br/api/v1`. Configurar futuramente domínio personalizado de frontend sob `bossawebsolutions.com.br` após aprovação, sem inventar o nome nesta tarefa. Autorizar em CORS somente origens HTTPS exatas realmente utilizadas. Domínios de preview cross-site não suportam autenticação com esta configuração; não adicionar wildcard.

A nova SPA precisa cadastro/login/meus grupos/resultado por grupo com cookies e CSRF. Consultar todos os DTOs e endpoints definitivos em FRONTEND_HANDOFF.md. Não publicar somente backend ou somente frontend incompatível. Os antigos links secretos deixam de funcionar; não foram criadas camadas de compatibilidade.

## Atualização e rollback

Fazer backup consistente antes de toda atualização. Registrar tag/digest anterior, versão do schema, versão Java/H2, `.env` e nome do volume de forma protegida. Alterar `IMAGE_TAG` para a release aprovada:

```bash
docker compose -p amigo-secreto-hml pull backend
docker compose -p amigo-secreto-hml up -d --no-deps --wait --wait-timeout 180 backend
docker compose -p amigo-secreto-hml logs --tail=150 backend
curl --fail http://127.0.0.1:<HOST_PORT>/actuator/health
```

Para rollback, parar a versão com problema, voltar `IMAGE_TAG` à tag anterior e repetir pull/up **somente se o schema e o formato do H2 forem compatíveis**. Flyway não desfaz migrações. Se houve migração incompatível, restaurar backup anterior e usar a imagem/credenciais correspondentes. Isso perde gravações posteriores ao backup; planejar a janela de manutenção. A V1 desta versão foi remodelada com autorização e exige volume novo; fora desse cenário de reinício, não editar migrações aplicadas nem usar `flyway clean/repair` como solução de rollback.

## Backup consistente e restauração

O procedimento simples para este MVP usa indisponibilidade curta. Não copiar `.mv.db` com Java em execução e não abrir console H2 contra o arquivo ativo. Guardar backups fora do volume e fora da VPS, com acesso restrito e criptografia no destino. Conservar `.env`/credenciais separadamente em local seguro. Definir frequência e testar recuperação periodicamente.

Backup (na VPS, mesmo diretório e projeto Compose):

```bash
umask 077
mkdir -p backups
docker compose -p amigo-secreto-hml stop backend
# Confirmar que o backend está parado antes de continuar.
docker compose -p amigo-secreto-hml ps --all
# Escolher nome único; o redirecionamento abaixo não pode sobrescrever um backup anterior.
docker compose -p amigo-secreto-hml run --rm --no-deps -T --entrypoint tar backend -C /app/data -czf - . > backups/<BACKUP_ID>.tar.gz
tar -tzf backups/<BACKUP_ID>.tar.gz
sha256sum backups/<BACKUP_ID>.tar.gz > backups/<BACKUP_ID>.tar.gz.sha256
docker compose -p amigo-secreto-hml up -d --wait --wait-timeout 180 backend
```

O container auxiliar substitui o entrypoint por `tar`, não inicia Java e usa o mesmo UID/volume; não publicar suas portas. Verificar sucesso do comando, tamanho/listagem/checksum antes de considerar o backup válido. Se `stop` falhar, não prosseguir com a cópia. A imagem inclui `tar` do sistema base; esse comando também foi conferido na validação da imagem.

Restauração: manter indisponibilidade, guardar uma cópia de segurança do estado atual primeiro e validar arquivo/checksum. Restaurar em **volume vazio** para evitar misturar versões. Não extrair sobre um banco aberto. Exemplo com volume novo, nome único e a imagem compatível com o backup:

```bash
docker compose -p amigo-secreto-hml stop backend
sha256sum -c backups/<BACKUP_ID>.tar.gz.sha256
tar -tzf backups/<BACKUP_ID>.tar.gz
docker volume create <NOVO_VOLUME_RESTAURACAO>
# O volume novo recebe as permissões de /app/data da imagem na primeira montagem.
# Usar arquivo de backup confiável, criado pelo procedimento acima.
docker run --rm -i --user 10001:10001 --entrypoint tar \
  --mount type=volume,source=<NOVO_VOLUME_RESTAURACAO>,target=/app/data \
  <DOCKERHUB_NAMESPACE>/<REPOSITORY>:<VERSAO_COMPATIVEL> \
  -C /app/data -xzf - < backups/<BACKUP_ID>.tar.gz
```

Criar `compose.restore.yml` no diretório operacional para apontar ao volume restaurado, sem excluir o original:

```yaml
volumes:
  h2-data:
    external: true
    name: <NOVO_VOLUME_RESTAURACAO>
```

Ajustar `IMAGE_TAG`, usuário/senha para os mesmos do backup e executar:

```bash
docker compose -p amigo-secreto-hml -f docker-compose.yml -f compose.restore.yml up -d --wait --wait-timeout 180 backend
curl --fail http://127.0.0.1:<HOST_PORT>/actuator/health
docker compose -p amigo-secreto-hml -f docker-compose.yml -f compose.restore.yml logs --tail=150 backend
```

Conferir dados conhecidos, migrações e login. Depois de adotar o volume novo, **todos** os comandos operacionais devem manter `-f compose.restore.yml` ou incorporar explicitamente essa definição no arquivo operacional; omitir o override voltaria ao volume antigo. Preservar o volume original até confirmar a restauração; não há exclusão automática neste guia.

## Limites do MVP

H2 não é replicado nem criptografado em repouso. Rate limit em memória não impede ataque distribuído, reinício de cota ou crescimento lento do disco. Participação exige conta e sessão. E-mail não é verificado: não comprova identidade/titularidade; conhecer o UUID permite que contas ingressem enquanto OPEN, até 200 por grupo. Não há recuperação de senha nesta versão. Sessões expiram em até 30 dias; não há expiração automática de grupos ou limpeza de grupos. Monitorar espaço, CPU, memória e volume de cadastros; ajustar limites e avaliar medidas futuras se o alcance aumentar. Uma máquina comprometida pode ler banco, ambiente, tokens em trânsito interno e backups. HTTPS protege o tráfego externo, sem alterar essa fronteira de confiança.

Referências técnicas: [Tomcat RemoteIpValve](https://tomcat.apache.org/tomcat-10.1-doc/config/valve.html), [Spring Boot e proxies](https://docs.spring.io/spring-boot/3.5/how-to/webserver.html), [tags oficiais Eclipse Temurin](https://hub.docker.com/_/eclipse-temurin/tags?name=21).
