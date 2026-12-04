# PicPay Simplificado — API de carteiras e transferências

Implementação de uma API REST com Java e Spring Boot, baseada no [Desafio Backend PicPay — Build & Run](https://brunograna.notion.site/Desafio-Backend-PicPay-Build-Run-cf14e138affe4c34b2d1403d1f2a5443).

A solução permite cadastrar carteiras de usuários e lojistas e transferir valores entre elas. O foco está nas regras de negócio, na consistência das alterações de saldo e na integração com serviços externos de autorização e notificação.

## Tecnologias

| Tecnologia | Uso no projeto |
| --- | --- |
| Java 21 | Linguagem da aplicação |
| Spring Boot 4.2.0 e Spring MVC | Inicialização e endpoints REST |
| Spring Data JPA e Hibernate | Mapeamento das entidades e persistência |
| MySQL | Banco de dados relacional |
| Jakarta Bean Validation | Validação dos dados de entrada |
| Spring Cloud OpenFeign | Clientes HTTP para serviços externos |
| Springdoc OpenAPI 3.2.1 | Documentação OpenAPI e Swagger UI |
| Maven Wrapper | Compilação, execução e testes |
| Docker Compose | Banco de dados para desenvolvimento local |

## Organização da solução

A aplicação está organizada em camadas, com responsabilidades separadas para facilitar a manutenção:

```text
com.willyan.picpay
├── controller       Endpoints REST e tratamento de exceções
│   └── dto          Contratos de entrada da API
├── service          Regras de negócio e coordenação das operações
├── repository       Acesso ao banco com Spring Data JPA
├── entity           Carteiras, tipos de carteira e transferências
├── client           Integrações HTTP com OpenFeign
├── exception        Erros de negócio e suas respostas HTTP
└── config           Carga inicial de tipos e configuração OpenAPI
```

Os controllers recebem e validam as requisições, delegando a execução aos services. O `TransferService` coordena a transferência, enquanto a entidade `Wallet` concentra operações de crédito, débito e verificações sobre saldo e tipo da carteira. Os repositories cuidam da persistência, e os clientes Feign isolam os contratos das integrações externas.

### Modelo de dados

- `Wallet` (`tb_wallet`): dados do titular, saldo e tipo da carteira. CPF/CNPJ e e-mail possuem restrições de unicidade no banco.
- `WalletType` (`tb_wallet_type`): identifica usuário comum (`USER`, ID 1) ou lojista (`MERCHANT`, ID 2). O `DataLoader` grava esses tipos na inicialização.
- `Transfer` (`tb_transfer`): registra um identificador UUID, a carteira de origem, a carteira de destino e o valor transferido.

Valores monetários são armazenados em `BigDecimal`, e as operações de crédito e débito usam esse tipo. A comparação de saldo ainda converte os valores para `double`; substituir essa comparação por `BigDecimal.compareTo` é uma melhoria pendente para preservar a precisão em todo o fluxo.

## Regras implementadas

- O cadastro exige nome completo, CPF/CNPJ, e-mail, senha e tipo da carteira.
- CPF/CNPJ ou e-mail já cadastrados impedem a criação de outra carteira.
- Toda carteira é criada com saldo zero.
- Usuários comuns podem enviar e receber valores. Lojistas podem receber, mas não podem realizar transferências.
- O valor da transferência deve ser de pelo menos `0.01`, e os identificadores de origem e destino são obrigatórios.
- As duas carteiras devem existir, e o pagador precisa ter saldo suficiente.
- A transferência depende de aprovação do serviço externo de autorização.
- Falhas no envio da notificação são registradas em log e não são propagadas para a transferência.

As validações do cadastro verificam campos obrigatórios, mas ainda não validam formato de e-mail, dígitos de CPF/CNPJ ou força da senha.

## Como a transferência funciona

1. A API recebe `POST /transfer` e valida o corpo da requisição.
2. O service busca as carteiras do pagador e do recebedor.
3. Verifica se o pagador pode transferir e se possui saldo suficiente.
4. Consulta o serviço externo de autorização por HTTP `GET`, esperando uma resposta com o campo `authorized`.
5. Após a aprovação, debita a origem, credita o destino e persiste as carteiras e o registro da transferência.
6. Dispara o envio da notificação em uma tarefa assíncrona com `CompletableFuture.runAsync`.
7. Retorna HTTP `200` com a transferência criada.

O método está anotado com `@Transactional`: as alterações de saldo e o registro da transferência fazem parte da mesma transação no banco. Se ocorrer uma exceção de runtime durante essa operação, as alterações são revertidas.

Essa transação não engloba os serviços externos. A chamada ao autorizador ocorre dentro do método transacional, e sua latência pode prolongar a transação. Já a notificação é disparada antes da confirmação do commit, sem garantia de entrega ou reprocessamento. Uma evolução seria publicar um evento após o commit; para entrega durável, uma abordagem possível é o padrão transactional outbox com processamento por um worker.

## Executando localmente

### Pré-requisitos

- JDK 21 configurado no `JAVA_HOME`.
- Docker com Docker Compose.
- Portas `3306` e `8080` disponíveis.
- Acesso à internet para baixar dependências e consultar os mocks externos.

Os comandos abaixo devem ser executados na raiz do projeto.

### 1. Subir o MySQL

```bash
docker compose -f docker/docker-compose.yml up -d
```

Aguarde o banco ficar pronto para aceitar conexões. É possível acompanhar a inicialização com:

```bash
docker compose -f docker/docker-compose.yml logs -f mysql
```

O ambiente local utiliza o banco `picpaydb`, usuário `admin` e senha `123`, acessível em `localhost:3306`. Os dados ficam persistidos no volume `db-data`.

### 2. Iniciar a aplicação

```bash
./mvnw spring-boot:run
```

No Windows, utilize `mvnw.cmd` no lugar de `./mvnw`.

A API fica disponível em `http://localhost:8080`. O Hibernate cria ou atualiza as tabelas conforme o mapeamento das entidades, usando `spring.jpa.hibernate.ddl-auto=update`.

### Configuração

As configurações padrão estão em `src/main/resources/application.properties` e podem ser sobrescritas por variáveis de ambiente:

| Variável | Finalidade |
| --- | --- |
| `SPRING_DATASOURCE_URL` | URL JDBC do MySQL |
| `SPRING_DATASOURCE_USERNAME` | Usuário do banco |
| `SPRING_DATASOURCE_PASSWORD` | Senha do banco |
| `CLIENT_AUTHORIZATIONSERVICE_URL` | URL do serviço de autorização |
| `CLIENT_NOTIFICATIONSERVICE_URL` | URL do serviço de notificação |
| `SERVER_PORT` | Porta HTTP da aplicação |

Por padrão, as integrações apontam para mocks no QuickMock. O autorizador deve responder com um JSON como `{"authorized": true}`. A notificação é enviada por HTTP `POST`, com a transferência serializada no corpo. A execução desses fluxos depende da disponibilidade e da resposta dos mocks configurados.

## Endpoints e exemplos

| Método | Rota | Operação | Sucesso |
| --- | --- | --- | --- |
| `POST` | `/wallets` | Criar carteira | `200 OK` |
| `POST` | `/transfer` | Transferir valores | `200 OK` |

### Criar carteira

```bash
curl -X POST http://localhost:8080/wallets \
  -H 'Content-Type: application/json' \
  -d '{
    "fullName": "Maria Silva",
    "cpfCnpj": "12345678900",
    "email": "maria@example.com",
    "password": "senha-local",
    "walletType": "USER"
  }'
```

Para cadastrar um lojista, use `"walletType": "MERCHANT"`. Ao criar uma segunda carteira, informe outro CPF/CNPJ e outro e-mail. Guarde os IDs retornados para usar na transferência.

### Preparar saldo para o teste local

A aplicação ainda não possui endpoint de depósito. Como as carteiras começam com saldo zero, é necessário preparar o saldo do pagador no banco para testar uma transferência aprovada. No exemplo abaixo, substitua `1` pelo ID retornado no cadastro:

```bash
docker compose -f docker/docker-compose.yml exec mysql mysql -u admin -p picpaydb
```

Informe a senha local e execute:

```sql
UPDATE tb_wallet SET balance = 100.00 WHERE id = 1;
```

### Transferir valores

Com duas carteiras cadastradas, saldo suficiente no pagador e o autorizador configurado para aprovar:

```bash
curl -X POST http://localhost:8080/transfer \
  -H 'Content-Type: application/json' \
  -d '{
    "value": 25.00,
    "payer": 1,
    "payee": 2
  }'
```

Substitua `payer` e `payee` pelos IDs reais das carteiras. A resposta inclui o UUID da transferência, as carteiras envolvidas e o valor.

### Documentação interativa

Com a aplicação em execução:

- [Swagger UI](http://localhost:8080/swagger-ui.html): consulta dos contratos e execução de requisições.
- [OpenAPI JSON](http://localhost:8080/v3/api-docs): especificação gerada a partir da aplicação.

## Tratamento de erros

O `RestExceptionHandler` centraliza os erros de negócio e de validação usando `ProblemDetail`, com campos como `title`, `status` e `detail`.

| Status | Situação |
| --- | --- |
| `400 Bad Request` | Falha na validação dos campos de entrada |
| `422 Unprocessable Entity` | Carteira inexistente, dados já cadastrados, saldo insuficiente, pagador lojista ou autorização negada |
| `500 Internal Server Error` | Erro interno sem tratamento específico |

Exemplo de resposta para saldo insuficiente:

```json
{
  "title": "Insufficient balance",
  "status": 422,
  "detail": "You cannot transfer a value bigger than your current balance"
}
```

## Testes

Com o MySQL disponível e as configurações de conexão corretas:

```bash
./mvnw test
```

Atualmente, a suíte contém um teste de carregamento do contexto Spring (`contextLoads`). Ele utiliza o banco configurado na aplicação; ainda não há cobertura automatizada das regras de transferência nem isolamento das integrações em testes.

## Limitações e próximos passos

O projeto cobre o fluxo principal do desafio, mas alguns pontos precisam evoluir para um cenário de produção:

- **Concorrência:** a transação garante atomicidade, mas não impede que transferências simultâneas leiam o mesmo saldo. Adicionar controle de concorrência com locking e testes específicos.
- **Idempotência:** impedir transferências duplicadas quando o cliente repete uma requisição.
- **Segurança e contratos de saída:** implementar autenticação e autorização, armazenar senhas com hash e utilizar DTOs de resposta. Hoje as entidades são retornadas diretamente, incluindo o campo de senha, que também pode seguir no payload de notificação.
- **Validações:** rejeitar transferência para a própria carteira, validar os documentos e o e-mail e manter a comparação de valores em `BigDecimal`.
- **Integrações:** definir políticas explícitas de timeout e resiliência e garantir entrega das notificações após o commit.
- **Persistência:** adotar migrations versionadas e externalizar as credenciais locais antes de disponibilizar a aplicação em outro ambiente.
- **Testes:** cobrir transferência aprovada e negada, saldo insuficiente, restrição de lojista, rollback e falhas nas integrações, preferencialmente com banco isolado via Testcontainers.
