# Amigo Secreto — backend

MVP REST em Java 21, Spring Boot 3.5.16, Maven, JPA, Spring Security, Bean Validation, H2 em arquivo e Swagger. Sem frontend ou serviços externos.

## Melhorias MEL e compatibilidade

Foram implementados valores opcionais e independentes `minGiftAmount`/`maxGiftAmount`, endereço livre `address` (até 1000 caracteres), nova política de senha administrativa e participação opcional do organizador na criação. `giftAmount` foi removido e é rejeitado como campo desconhecido. Valores devem ser positivos, ter até duas casas decimais e não ultrapassar `9999999999.99`; máximo não pode ser menor que mínimo.

**Decisão de desenvolvimento autorizada:** a V1 foi remodelada, sem V2 e sem conversão do valor antigo. Esta versão exige base nova. Banco com a V1 anterior será recusado por checksum; não executar `repair` para mascarar a incompatibilidade. Nenhum banco real foi limpo. O frontend anterior precisa ser atualizado em conjunto; consultar o handoff e o relatório local `RELATORIO_IMPLEMENTACAO_MELHORIAS_BACKEND.md`.

`organizerParticipant` omitido ou null não inscreve o organizador. Para participar, enviar objeto com `name` e `giftSuggestions` opcional. A resposta contém `organizerParticipant: {participant, token}` nesse caso; a chave é individual e não substitui login administrativo. A criação é transacional.

## Homologação e publicação

Backend preparado para Firebase Hosting → Nginx/HTTPS existente → container Java 21 com H2 persistente. Consulte [GUIA_PUBLICACAO_BACKEND.md](GUIA_PUBLICACAO_BACKEND.md) para build, Docker Hub, Compose, CORS, IP real, backup/restauração e rollback; os resultados estão em [RELATORIO_PREPARACAO_DEPLOY_BACKEND.md](RELATORIO_PREPARACAO_DEPLOY_BACKEND.md).

- [Dockerfile](Dockerfile): build em duas etapas com Wrapper/testes, JRE 21 e usuário 10001.
- [docker-compose.yml](docker-compose.yml): imagem pronta, porta configurável somente no loopback, volume `/app/data`, healthcheck e logs com rotação.
- [.env.example](.env.example): preencher variáveis obrigatórias; arquivos `.env` reais são ignorados.
- [Referência Nginx](deploy/nginx/amigo-secreto.conf.example): adaptar ao vhost e Certbot existentes.

Sem profile explícito, a IDE mantém a configuração local abaixo. O profile `container` escuta em `0.0.0.0:8080`, desabilita Swagger/OpenAPI e exige CORS HTTPS/proxies explícitos e credenciais H2. O profile `test` usa H2 em memória. Configurações comuns permanecem em `application.yml`.

O endpoint `GET /actuator/health` retorna somente status e verifica o banco; bloquear acesso externo no Nginx. Não são expostos outros endpoints Actuator. Não executar duas instâncias contra o mesmo H2.

## Pré-requisitos

- JDK 21 com `JAVA_HOME`/`PATH` configurado.
- Acesso à internet na primeira execução para baixar o Maven 3.9.11 e as dependências. Maven instalado é opcional: o Wrapper está incluído.
- Porta 8080 disponível. Execute os comandos a partir da raiz deste projeto.

## Executar

Linux/macOS:

```bash
./mvnw spring-boot:run
```

Windows (PowerShell):

```powershell
.\mvnw.cmd spring-boot:run
```

O servidor escuta em `http://127.0.0.1:8080`. Encerre com `Ctrl+C` para fechamento normal do banco.

```bash
./mvnw test
./mvnw clean verify
java -jar target/amigo-secreto-1.0.0.jar
```

`test` executa os testes; `clean verify` executa testes e gera o JAR executável. O perfil `test` usa H2 em memória, sem tocar em `data/`.

## Banco e documentação

- Banco padrão: `data/amigo-secreto.mv.db`, relativo ao diretório de execução. Sobrevive à reinicialização.
- Migração versionada: `src/main/resources/db/migration/V1__initial_schema.sql` (Flyway); Hibernate apenas valida o schema.
- Console H2 desabilitado. Rode uma instância por arquivo de banco.
- Swagger: <http://127.0.0.1:8080/swagger-ui/index.html>.
- OpenAPI ao vivo: <http://127.0.0.1:8080/v3/api-docs>.
- Contrato exportado: [openapi.json](openapi.json).
- Integração Angular: [FRONTEND_HANDOFF.md](FRONTEND_HANDOFF.md).
- Implementação, evidências e limitações: [RELATORIO_IMPLEMENTACAO.md](RELATORIO_IMPLEMENTACAO.md).

Para atualizar o contrato com a aplicação em execução:

```bash
curl --fail http://127.0.0.1:8080/v3/api-docs -o openapi.json
```

## Configurações

| Variável | Padrão | Efeito |
| --- | --- | --- |
| `SERVER_PORT` | `8080` | Porta HTTP |
| `SERVER_ADDRESS` | `127.0.0.1` | Interface de escuta local |
| `DB_URL` | `jdbc:h2:file:./data/amigo-secreto;DB_CLOSE_ON_EXIT=FALSE;LOCK_TIMEOUT=10000` | Banco H2 em arquivo |
| `DB_USERNAME` | `sa` | Usuário do banco |
| `DB_PASSWORD` | vazio | Senha do banco local |
| `CORS_ORIGINS` | `http://localhost:4200,http://127.0.0.1:4200` | Origens exatas, separadas por vírgula |
| `ADMIN_SESSION_HOURS` | `8` | Validade da sessão, entre 1 e 168 horas |
| `LOGIN_MAX_ATTEMPTS` | `10` | Tentativas por IP/grupo em uma janela; limite por IP é o triplo |
| `LOGIN_WINDOW_SECONDS` | `900` | Janela de login, em segundos, positiva |

As variáveis adicionais do ambiente publicado estão detalhadas no guia e no `.env.example`: `DOCKER_IMAGE`, `IMAGE_TAG`, `HOST_PORT`, `SPRING_PROFILES_ACTIVE`, `TRUSTED_PROXY_IPS`, `PUBLIC_RATE_WINDOW_SECONDS`, `GROUP_CREATE_LIMIT`, `PARTICIPANT_JOIN_LIMIT`, `INDIVIDUAL_RESULT_LIMIT` e `JAVA_TOOL_OPTIONS`. O rate limit público padrão por IP em 900 segundos é de 20 criações, 240 inscrições e 600 consultas individuais, além dos limites de login existentes. Erros 429 preservam `ApiError` e expõem `Retry-After` ao frontend. Os novos limites também se aplicam localmente; o profile `test` aumenta cotas para a suíte.

Não habilite logs de corpo HTTP, parâmetros, SQL com valores ou DEBUG de autenticação. O limite de corpo JSON é 32 KiB. Grupos aceitam até 200 participantes.

## Utilização básica

Todas as chamadas abaixo usam JSON. Troque os valores em maiúsculas pelas credenciais recebidas. As datas de exemplo são futuras: use a data real do seu evento.

Criar grupo (a senha deve ter no mínimo 8 caracteres, maiúscula, minúscula, número e pontuação/símbolo, até 72 bytes UTF-8):

```bash
curl --fail-with-body -X POST http://127.0.0.1:8080/api/v1/groups \
  -H 'Content-Type: application/json' \
  -d '{"name":"Equipe BWS","organizerName":"Ana","description":"Confraternização","eventDate":"2100-12-20","location":"Salão","address":"Rua Exemplo, 10 — salão","minGiftAmount":50.00,"maxGiftAmount":100.00,"adminPassword":"Uma-frase-secreta-123"}'
```

A resposta contém `group.id`, `participationPath`, `adminLoginPath` e `organizerParticipant` (null por padrão). Guarde o ID e a senha. Não há listagem global de grupos, recuperação da senha ou conta de usuário.

Consultar evento público:

```bash
curl --fail-with-body http://127.0.0.1:8080/api/v1/groups/GROUP_ID
```

Participar (repita com pelo menos três pessoas diferentes):

```bash
curl --fail-with-body -X POST http://127.0.0.1:8080/api/v1/groups/GROUP_ID/participants \
  -H 'Content-Type: application/json' \
  -d '{"name":"Bruna","giftSuggestions":"Livros e chocolate"}'
```

Guarde o `token` individual em local privado. Ele só aparece no cadastro ou na reemissão administrativa antes do sorteio. Quem o possui consulta esse resultado.

Login administrativo:

```bash
curl --fail-with-body -X POST http://127.0.0.1:8080/api/v1/groups/GROUP_ID/admin/sessions \
  -H 'Content-Type: application/json' \
  -d '{"password":"Uma-frase-secreta-123"}'
```

Use o `accessToken` administrativo, que é diferente do token individual:

```bash
curl --fail-with-body http://127.0.0.1:8080/api/v1/groups/GROUP_ID/admin/participants \
  -H 'Authorization: Bearer ADMIN_TOKEN'

curl --fail-with-body -X POST http://127.0.0.1:8080/api/v1/groups/GROUP_ID/admin/restrictions \
  -H 'Authorization: Bearer ADMIN_TOKEN' -H 'Content-Type: application/json' \
  -d '{"sourceId":1,"targetId":2}'

curl --fail-with-body -X POST http://127.0.0.1:8080/api/v1/groups/GROUP_ID/admin/draw \
  -H 'Authorization: Bearer ADMIN_TOKEN'
```

A restrição `1 → 2` não implica `2 → 1`. O sorteio retorna apenas os dados do grupo. Se as restrições forem impossíveis, o estado continua `OPEN`.

Consulta privada:

```bash
curl --fail-with-body http://127.0.0.1:8080/api/v1/me/result \
  -H 'Authorization: Bearer PARTICIPANT_TOKEN'
```

Antes do sorteio: `status: "OPEN"`, `recipient: null`. Depois: `status: "DRAWN"` e o nome/sugestões da pessoa sorteada. O mesmo token sempre consulta o mesmo participante. O backend recebe tokens somente no header Bearer. Para MEL-007, o frontend pode gerar um link secreto com fragmento, capturando/removendo o fragmento antes de usar Bearer. Nunca enviar chave por query/path. Não há telefone ou integração de mensageria no backend.

## Decisões e limites de segurança

Senhas usam BCrypt com custo 12 e limite de 72 bytes UTF-8, sem truncar, aparar ou normalizar. Novas senhas exigem 8 pontos de código, maiúscula, minúscula, número e pontuação/símbolo; o login aceita senhas legadas sem a nova complexidade. Tokens opacos de 256 bits usam `SecureRandom`; somente SHA-256 dos tokens é persistido. Sessões administrativas têm validade e logout; tokens individuais não expiram e só podem ser reemitidos antes do sorteio. Nenhum endpoint administrativo revela resultados ou lista tokens. O organizador que também participa precisa do próprio token individual.

O ID público funciona como convite: quem o conhece pode consultar o evento e ingressar enquanto aberto. Não existe comprovação de identidade; nomes repetidos e múltiplas inscrições são possíveis, cabendo ao organizador conferir a lista. A adição administrativa entrega o token ao organizador para repasse privado; ele deve ser tratado como segredo.

O limitador de login é local à instância, reinicia com o processo e conta também logins válidos. Usa o IP da conexão no ambiente local e o IP resolvido pelo proxy explicitamente autorizado no profile `container`; usuários atrás de um mesmo IP compartilham limites. Não existe proteção distribuída contra abuso dos cadastros públicos. CORS não substitui autenticação. CSRF está desabilitado porque a API usa Bearer explícito, sem cookies/sessão HTTP.

A execução de desenvolvimento usa HTTP e loopback. Para homologação, o profile `container` pressupõe HTTPS terminado no Nginx e acesso à porta do backend somente pelo loopback do host. Arquivos H2 não são criptografados; quem acessa o banco ou a máquina pode ler os resultados. A privacidade é garantida na API, não contra o operador da máquina, participantes que compartilhem tokens ou inferências com poucos participantes. Faça backup do banco somente com a aplicação parada e proteja o arquivo. As informações do evento continuam editáveis após o sorteio; participantes, restrições e resultados ficam congelados.

Compatibilidade de versões: [Spring Boot 3.5](https://docs.spring.io/spring-boot/3.5/system-requirements.html) e [matriz oficial Springdoc](https://springdoc.org/v2/).


SQL em PostgreSQL 16 local já instalado pode ser validado com `python3 deploy/validation/postgres_schema_smoke.py`. O script cria/remove um cluster temporário sem TCP. Não muda o runtime H2 nem testa a aplicação/Flyway em PostgreSQL. Os testes Maven cobrem Flyway/Hibernate em H2, instalação nova, reinicialização e recusa segura da V1 antiga.
