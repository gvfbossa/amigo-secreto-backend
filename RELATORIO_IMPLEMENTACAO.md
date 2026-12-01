# Relatório de implementação — Amigo Secreto

## Resumo executivo

Backend REST completo para um MVP local de amigo secreto. Implementado exclusivamente neste diretório, sem frontend, deploy, Docker ou infraestrutura externa. A aplicação permite múltiplos grupos, ingresso público, administração por grupo, restrições direcionais, sorteio atômico e consulta privada individual.

Java 21, Spring Boot 3.5.16, Maven Wrapper 3.3.4 com distribuição Maven 3.9.11, Spring Data JPA, Spring Security, Bean Validation, H2 2.3.232, Flyway, JUnit 5 e springdoc-openapi 2.10.1. O BOM do Spring Boot gerencia as demais versões. A compatibilidade foi conferida nas [exigências oficiais do Spring Boot](https://docs.spring.io/spring-boot/3.5/system-requirements.html) e na [matriz do springdoc](https://springdoc.org/v2/).

## Funcionalidades implementadas

- Criação de grupos com identificador público aleatório, nome, organizador, descrição, data, local, valor sugerido, senha administrativa BCrypt, status e timestamps.
- Resposta da criação com ID, caminho de participação e caminho de login administrativo. A senha não é devolvida.
- Participação sem conta, e-mail ou telefone; nome e sugestões opcionais; entrega única de token privado.
- Login específico por grupo, sessão Bearer com validade e logout da sessão corrente.
- Consulta e edição completa das informações do evento, inclusive depois do sorteio, preservando os vínculos sorteados.
- Administração de participantes e restrições; listagens sem tokens, hashes, senhas ou resultados.
- Inclusão administrativa com entrega de um token para repasse privado ao participante.
- Remoção de participante antes do sorteio, removendo também restrições relacionadas.
- Reemissão de token individual antes do sorteio, invalidando o anterior.
- Restrições direcionais, com validação de participantes, grupo, duplicidade e autosseleção.
- Sorteio com mínimo de três participantes e até 200 por grupo. Detecção de impossibilidade sem modificar estado.
- Bloqueio de novos participantes, remoções, restrições, reemissões e sorteios repetidos após `DRAWN`.
- Consulta individual `OPEN`/`DRAWN`, com evento e apenas o destinatário do titular do token.
- Swagger e especificação OpenAPI 3.1 exportada da aplicação real.

Há 16 operações REST sob `/api/v1`. O contrato completo, os exemplos de todas as entradas e saídas e os fluxos estão em `FRONTEND_HANDOFF.md` e `openapi.json`.

## Estrutura de packages

```text
br.com.bws.amigosecreto
├── application
│   ├── dto          # records de entrada e saída; validação
│   ├── exception    # erro padronizado e tratamento central
│   ├── mapper       # conversões explícitas de entidades para DTOs
│   └── service      # casos de uso, autenticação, tokens, rate limit, algoritmo
├── config           # Spring Security, filtros, CORS e OpenAPI
├── domain
│   ├── entity       # entidades JPA e enum de status
│   └── repository   # consultas, bloqueio e persistência
└── web
    └── controller   # API pública, administrativa e individual
```

Injeção por construtores, sem `@Autowired` em atributos; dependências finais. Nos testes de integração, `@TestConstructor` habilita o construtor. Testes unitários constroem explicitamente suas dependências. Controllers só retornam DTOs. Transações ficam nos serviços; Open Session in View está desabilitado.

## Modelo de dados

| Tabela | Conteúdo e integridade |
| --- | --- |
| `secret_group` | PK UUID aleatória de 128 bits, dados do evento, valor `NUMERIC(12,2)` não negativo, BCrypt, status `OPEN`/`DRAWN`, criação e realização |
| `participant` | PK BIGINT, FK do grupo, nome, sugestões, hash SHA-256 único, criação; índice por grupo; chave única `(group_id,id)` para FKs compostas |
| `draw_restriction` | Grupo, participante de origem e destino; unicidade `(group_id,source_id,target_id)`; origem diferente do destino; FKs compostas garantem mesmo grupo |
| `draw_result` | Grupo, origem e destino; unicidade da origem e do destino em cada grupo; proibição de autosorteio; FKs compostas |
| `admin_session` | Grupo, hash SHA-256 único da credencial, expiração; índices por grupo e expiração |

Flyway aplica a migração inicial, e Hibernate valida o schema. Testes usam `jdbc:h2:mem:amigo-test`; execução local usa `jdbc:h2:file:./data/amigo-secreto`. Os arquivos de banco e artefatos locais são ignorados pelo Git. Não se mantém conexão com serviços externos.

## Decisões técnicas e justificativas

1. Monólito Spring Boot com services transacionais e DTOs em records: atende o MVP com poucas camadas e contratos explícitos.
2. H2 em arquivo e migração SQL Flyway: persistência entre execuções e constraints reproduzíveis; `ddl-auto=validate` evita alterações implícitas do Hibernate.
3. Sessões opacas persistidas: validade e revogação simples, sem necessidade de JWT, chaves de assinatura ou infraestrutura adicional. Sessões válidas sobrevivem ao reinício.
4. Senhas de 10 a 72 caracteres ASCII imprimíveis: limite explícito compatível com os 72 bytes do BCrypt, evitando truncamento silencioso em caracteres multibyte. A senha não é aparada ou normalizada.
5. Tokens de 32 bytes em Base64URL sem padding: 256 bits de entropia; 43 caracteres transportáveis em Bearer. SHA-256 basta para segredos de alta entropia e permite consulta indexada.
6. Identificador público criado com `SecureRandom`, sem sequências previsíveis. O UUID é opaco; o cliente não deve interpretar versão ou bits internos.
7. Bloqueio pessimista da linha do grupo antes de toda mutação de participantes/restrições/sorteio/edição: serializa operações conflitantes daquele grupo. Outros grupos continuam independentes.
8. Limite de 200 participantes: limita custo e profundidade de recursão do algoritmo, tamanho das listagens e impacto de inscrições repetidas em um grupo.
9. Atualização do evento por PUT também após o sorteio: permite ajustar local/data/valor sem mudar quem sorteou quem. Não existe endpoint de alteração da senha ou reinicialização do sorteio.
10. Nomes repetidos são aceitos: não há identidade externa ou conta; os IDs distinguem participantes e o organizador confere a lista.
11. Corpo limitado de fato a 32 KiB nos POST/PUT da API, inclusive sem `Content-Length` e em caminhos com letras codificadas. Campos desconhecidos no JSON são rejeitados.

## Estratégia de segurança

- BCrypt custo 12; nenhum armazenamento de senha em texto puro.
- IDs e tokens gerados por `SecureRandom`; tokens individuais e administrativos persistidos somente como hashes.
- Tokens exclusivamente no header `Authorization: Bearer ...`; nunca em query, path, cookie ou resposta de listagem.
- Spring Security com sessão HTTP stateless, sem Basic Auth ou formulário de login. Autoconfiguração do usuário/senha padrão excluída para evitar credenciais geradas em logs.
- Todas as operações administrativas exigem papel ADMIN e igualdade entre grupo da sessão e `groupId` da rota por `@PreAuthorize`.
- Token individual autentica somente a consulta individual; token administrativo não autentica essa consulta.
- Senha errada e grupo inexistente no login retornam o mesmo erro 401; hash fictício mantém o trabalho BCrypt também para grupos desconhecidos.
- Limite padrão: 10 tentativas por IP/grupo e 30 por IP em janela fixa de 900 segundos. Conta tentativas válidas também. Resposta 429 com `Retry-After`; limite e janela configuráveis.
- Mapa do limitador limitado a 10 mil chaves; janelas expiradas descartadas. Não cresce indefinidamente.
- IP da conexão, sem confiança em `X-Forwarded-For`.
- Sessão administrativa padrão de oito horas, configurável entre uma e 168; logout revoga a sessão corrente. Sessões expiradas são ignoradas e limpas em logins válidos.
- Console H2 desabilitado; escuta padrão apenas em `127.0.0.1`.
- CORS limitado às origens locais Angular `http://localhost:4200` e `http://127.0.0.1:4200`, sem credenciais de cookie; configurável.
- Respostas recebem `Cache-Control` com `no-store`, `Pragma`, `Expires`, `X-Content-Type-Options: nosniff`, `X-Frame-Options: DENY` e CSP compatível com o Swagger.
- CSRF desabilitado para o contrato sem cookies e com Bearer explícito. CORS não é mecanismo de autorização.
- Erros de negócio, validação e autenticação têm JSON padronizado, sem stacktrace, senha, token ou valor rejeitado. Rejeições de CORS pelo filtro do Spring podem ter corpo textual; detalhes constam no handoff.
- Sem logging de payloads, credenciais ou resultados na aplicação. Logs de startup e validação foram inspecionados.

## Funcionamento do algoritmo

O problema é um matching bipartido: cada participante aparece como origem e como possível destinatário. Arestas para si mesmo e arestas proibidas por restrições são excluídas.

A ordem de origens e a ordem dos destinos candidatos de cada origem são embaralhadas com `SecureRandom`. Para cada origem, o algoritmo procura um caminho aumentante, realocando associações anteriores quando necessário. Cada tentativa visita um destino no máximo uma vez naquela busca. Se não for possível aumentar o matching, não existe combinação completa naquele grafo e ocorre `IMPOSSIBLE_DRAW` (409).

A complexidade é O(n³), com memória O(n²) e recursão limitada pelo número de participantes. Não há laço de tentativas aleatórias ilimitadas. Existe aleatoriedade na seleção, mas não há garantia de distribuição uniforme entre todos os matchings válidos. A aplicação permite ciclos de quaisquer tamanhos válidos; pares recíprocos são possíveis sem restrições que os proíbam.

A transação bloqueia o grupo, valida estado e participantes, calcula toda a combinação, salva todos os resultados e muda o status para `DRAWN` com timestamp. Qualquer exceção causa rollback. Constraints também impedem duplicação de origens/destinos e autosorteio. Uma chamada concorrente espera o lock e depois encontra `DRAWN`; não produz outro sorteio.

## Testes implementados

`BackendIntegrationTest` usa contexto Spring completo, filtros de segurança, MockMvc, JPA, Flyway e H2 em memória. Cobre:

- Criação e persistência BCrypt; validações, senha longa e JSON desconhecido.
- Cadastro e hash de token individual; estado antes do sorteio.
- Sorteio válido, ausência de autosorteio e destinatários duplicados, sugestões e estabilidade de acessos.
- Restrições direcionais e recíprocas; duplicadas, para si mesmo e participantes inexistentes.
- Combinações impossíveis com rollback e correção posterior das restrições.
- Mínimo de participantes; novo sorteio e bloqueios após realização.
- Duas chamadas concorrentes com executores, latches e serviços transacionais reais: um único vencedor e resultados íntegros.
- Autenticação, credenciais inválidas, falta de autorização, logout e expiração.
- Isolamento de todas as rotas administrativas e de IDs de participantes de outros grupos.
- Privacidade pública/administrativa, separação das credenciais, consulta exclusiva do token e tokens inválidos.
- Reemissão e invalidação; inclusão e remoção administrativa com limpeza das restrições.
- Edição do evento após sorteio preservando destinatários.
- CORS, cabeçalhos de segurança, H2 indisponível, Swagger/OpenAPI, tipo de conteúdo errado e corpo acima do limite, inclusive com caminho codificado.

`DrawAlgorithmTest` cobre todos os 64 grafos de restrições de três participantes contra um oráculo exaustivo, impossibilidade com candidatos individuais existentes, limite de 200 participantes e diversidade de combinações.

`LoginRateLimiterTest` usa relógio controlado para verificar limite por grupo/IP, limite global por IP e liberação após a janela, sem esperas artificiais.

## Testes executados e resultados

- `./mvnw -B clean verify`: **BUILD SUCCESS**, **31 testes**, zero falhas, erros ou ignorados; JAR executável gerado. A duração observada dessa execução foi 33,181 segundos.
- Verificação final `./mvnw -B verify`: **BUILD SUCCESS**, **32 testes**, zero falhas, erros ou ignorados, em **48,421 segundos**. Foram 27 testes de integração, três do algoritmo e dois do limitador. Inclui o teste adicional contra contorno do limite do corpo por caminho codificado. Evidências da suíte completa em `target/validation/full-suite-reports/` e `target/validation/final-verify.log`.
- Após o refinamento dos schemas OpenAPI, `./mvnw -B verify -Dtest=BackendIntegrationTest#openApiAndSwaggerAreAvailable`: **BUILD SUCCESS**, um teste específico aprovado, em **18,449 segundos**; JAR final reempacotado. Esse teste confirma Swagger e a união objeto/null do resultado. Log em `target/validation/openapi-verify.log`.
- Respostas reais do JAR final de criação, sessão, participante, grupo e consulta individual antes/depois do sorteio validadas contra o próprio OpenAPI com JSON Schema Draft 2020-12: **aprovadas**, incluindo campos obrigatórios e nulos. Evidência em `target/validation/openapi-result.json`.
- Inicialização do JAR na porta **8080**, com migração e banco H2 em arquivo dedicado em `target/validation/database/`: **aprovada**.
- Validação por HTTP de criação, login, participação, reemissão, invalidação do token anterior, restrição, sorteio, consulta individual, privacidade administrativa e bloqueios: **aprovada**.
- Limite de login com valor reduzido só no processo de validação: **429** e `Retry-After: 900` confirmados; preflight CORS local: **aprovado**.
- Reinicialização do mesmo JAR/banco e comparação integral das consultas individuais: **aprovada**. Sessão administrativa persistida também continuou válida.
- Exportação real de `/v3/api-docs` para `openapi.json`: **aprovada**.
- Logs das duas inicializações sem senha administrativa, tokens usados ou senha padrão gerada: **aprovado**.

A validação HTTP usa dados sintéticos; não semeia o banco padrão `data/`. Artefatos e logs de validação ficam ignorados pelo Git. O processo da aplicação foi encerrado normalmente após os testes; não há deploy ou serviço instalado.

## Problemas encontrados e soluções

- A primeira geração do Wrapper precisou de acesso ao cache Maven fora do sandbox; foi repetida com a permissão de execução solicitada pelo ambiente e concluída.
- Compilação inicial encontrou método de consulta duplicado e import ausente; corrigidos antes da validação funcional.
- Filtros dependiam de `servletPath`, vazio em certas requisições MockMvc; passaram a usar o URI relativo ao contexto. Os testes de consulta individual então passaram.
- Revisão identificou CSP que bloquearia o Swagger, propriedades desalinhadas do limitador, tratamento genérico incorreto de Content-Type e possibilidade de usuário padrão do Spring; todos corrigidos.
- Limite de formulário Tomcat não limita JSON; implementado filtro explícito para o corpo da API. A revisão final também identificou seleção de rota pelo URI bruto que permitiria contornar o limite com letras codificadas; o limite passou a ser aplicado a todos os POST/PUT, com teste de regressão.
- O sandbox bloqueou a abertura de socket durante o teste do JAR; a mesma validação foi repetida com permissão de execução e passou nas duas inicializações.
- A exportação OpenAPI 3.1 inicialmente combinou `$ref` de objeto com tipo `null`; o customizer foi ajustado para `oneOf` objeto/null e o contrato foi validado com respostas HTTP reais e teste específico.
- Avisos informativos do springdoc sobre documentação habilitada são esperados para este ambiente local. Não são falhas de inicialização.

## Limitações conhecidas e riscos

- MVP local, instância única e HTTP. Não foi realizado hardening ou certificação para produção.
- Banco H2 e resultados sem criptografia em repouso. Permissões da máquina e cópias de segurança devem restringir acesso ao arquivo. Não há privacidade contra quem controla o servidor/banco.
- Quem conhece o ID público pode ver o evento e ingressar enquanto `OPEN`. Não há verificação de identidade, CAPTCHA, limite global de grupos ou bloqueio distribuído dos cadastros públicos; um cliente pode inscrever múltiplos participantes.
- Rate limit em memória reinicia com o processo, não é compartilhado entre instâncias e pode afetar pessoas que compartilhem o IP.
- Não há recuperação da senha administrativa ou troca de senha. A senha deve ser guardada pelo organizador.
- Tokens individuais não expiram. Perda após o sorteio não tem recuperação neste MVP; antes dele, o administrador pode reemitir. Requisições já em andamento no momento de revogação podem terminar.
- O organizador recebe o token dos participantes que adiciona ou cujo acesso reemite e precisa repassá-lo privadamente. Se guardar esse segredo, poderá usá-lo na consulta individual. As listagens administrativas e o sorteio nunca revelam resultados.
- Não existe endpoint para listar todos os grupos, resultados, alterar nome/sugestões de participante, apagar grupo, desfazer sorteio ou exportar resultados.
- Nomes iguais são permitidos e podem confundir a revelação pelo nome; recomenda-se nomes que distingam as pessoas.
- Não há idempotência de cadastro público. Evite repetir POST automaticamente quando a resposta de rede for perdida.
- O matching não é uniformemente distribuído. Restrições e grupos pequenos também podem permitir inferir resultados mesmo sem exposição direta pela API.
- As listagens não são paginadas devido ao limite de 200 participantes.
- CORS local é configurável, mas rejeições de origem/método podem usar texto do próprio filtro Spring; o frontend precisa tolerar erro de rede/CORS sem JSON legível.

## Instruções de execução

Na raiz do projeto, com JDK 21:

```bash
./mvnw spring-boot:run
./mvnw test
./mvnw clean verify
java -jar target/amigo-secreto-1.0.0.jar
```

No Windows, substitua `./mvnw` por `.\mvnw.cmd`. Consulte `README.md` para todas as variáveis, exemplos cURL, localização do banco e Swagger. Não execute o JAR e `spring-boot:run` simultaneamente na mesma porta/arquivo H2.

## Validações manuais recomendadas

1. Abrir o Swagger, criar um grupo e guardar o ID/senha. Entrar como administrador.
2. Cadastrar três pessoas em contextos separados e salvar cada token individual privadamente.
3. Conferir que lista administrativa não contém tokens ou resultados.
4. Adicionar restrições em ambos os sentidos para uma relação recíproca; remover quando necessário.
5. Tentar uma combinação impossível e confirmar que o grupo permanece aberto; corrigir e sortear.
6. Consultar os três resultados com seus tokens e repetir as consultas; confirmar destinatários distintos, sem autosorteio.
7. Reiniciar a aplicação a partir do mesmo diretório e verificar dados e resultados.
8. Tentar alterar participantes/restrições e repetir o sorteio; esperar 409.
9. Usar credencial de um grupo na administração de outro; esperar 403. Usar token inexistente; esperar 401.
10. Testar o frontend futuro via proxy Angular ou origem local autorizada e observar respostas de expiração, conflito e limite de login.

## Arquivos criados

A lista abaixo descreve o conteúdo entregável; `target/`, logs e arquivos de banco são artefatos locais ignorados.

- `.gitattributes`
- `.gitignore`
- `.mvn/wrapper/maven-wrapper.properties`
- `mvnw`
- `mvnw.cmd`
- `pom.xml`
- `README.md`
- `RELATORIO_IMPLEMENTACAO.md`
- `FRONTEND_HANDOFF.md`
- `openapi.json`
- `src/main/java/br/com/bws/amigosecreto/AmigoSecretoApplication.java`
- `src/main/java/br/com/bws/amigosecreto/application/dto/ApiDtos.java`
- `src/main/java/br/com/bws/amigosecreto/application/exception/ApiError.java`
- `src/main/java/br/com/bws/amigosecreto/application/exception/BusinessException.java`
- `src/main/java/br/com/bws/amigosecreto/application/exception/GlobalExceptionHandler.java`
- `src/main/java/br/com/bws/amigosecreto/application/mapper/ApiMapper.java`
- `src/main/java/br/com/bws/amigosecreto/application/service/AuthService.java`
- `src/main/java/br/com/bws/amigosecreto/application/service/DrawAlgorithm.java`
- `src/main/java/br/com/bws/amigosecreto/application/service/GroupService.java`
- `src/main/java/br/com/bws/amigosecreto/application/service/LoginRateLimiter.java`
- `src/main/java/br/com/bws/amigosecreto/application/service/TokenService.java`
- `src/main/java/br/com/bws/amigosecreto/config/AccessPrincipal.java`
- `src/main/java/br/com/bws/amigosecreto/config/BearerTokenFilter.java`
- `src/main/java/br/com/bws/amigosecreto/config/OpenApiConfig.java`
- `src/main/java/br/com/bws/amigosecreto/config/OpenApiErrorsConfig.java`
- `src/main/java/br/com/bws/amigosecreto/config/RequestSizeFilter.java`
- `src/main/java/br/com/bws/amigosecreto/config/SecurityConfig.java`
- `src/main/java/br/com/bws/amigosecreto/domain/entity/AdminSession.java`
- `src/main/java/br/com/bws/amigosecreto/domain/entity/DrawRestriction.java`
- `src/main/java/br/com/bws/amigosecreto/domain/entity/DrawResult.java`
- `src/main/java/br/com/bws/amigosecreto/domain/entity/GroupStatus.java`
- `src/main/java/br/com/bws/amigosecreto/domain/entity/Participant.java`
- `src/main/java/br/com/bws/amigosecreto/domain/entity/SecretGroup.java`
- `src/main/java/br/com/bws/amigosecreto/domain/repository/GroupRepository.java`
- `src/main/java/br/com/bws/amigosecreto/domain/repository/ParticipantRepository.java`
- `src/main/java/br/com/bws/amigosecreto/domain/repository/RestrictionRepository.java`
- `src/main/java/br/com/bws/amigosecreto/domain/repository/ResultRepository.java`
- `src/main/java/br/com/bws/amigosecreto/domain/repository/SessionRepository.java`
- `src/main/java/br/com/bws/amigosecreto/web/controller/AdminGroupController.java`
- `src/main/java/br/com/bws/amigosecreto/web/controller/IndividualController.java`
- `src/main/java/br/com/bws/amigosecreto/web/controller/PublicGroupController.java`
- `src/main/resources/application.yml`
- `src/main/resources/db/migration/V1__initial_schema.sql`
- `src/test/java/br/com/bws/amigosecreto/BackendIntegrationTest.java`
- `src/test/java/br/com/bws/amigosecreto/DrawAlgorithmTest.java`
- `src/test/java/br/com/bws/amigosecreto/LoginRateLimiterTest.java`
- `src/test/resources/application-test.yml`
- `src/test/resources/mockito-extensions/org.mockito.plugins.MockMaker`
