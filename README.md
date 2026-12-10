# Software Factory MCP

An MCP (Model Context Protocol) server that acts as an architecture copilot for microservice ecosystems. It exposes tools, resources, and prompts so an AI agent can navigate and reason about your service catalogue.

The server is protected by **OAuth2 / JWT** — every MCP client must present a valid Bearer token issued by the Keycloak instance.

## Running locally

The server uses Spring Boot Docker Compose: **Keycloak starts automatically** when you run the application. Docker must be running.

```bash
./gradlew bootRun
```

On first start, Keycloak (`http://localhost:8180`) boots with an empty `software-factory` realm. Configure users and roles via the admin console at `http://localhost:8180/admin` (admin / admin), or import the realm programmatically.

The MCP server listens on `http://localhost:8080/mcp`.

## Authentication

All endpoints require a valid JWT issued by Keycloak.

**Realm:** `software-factory`  
**Issuer:** `http://localhost:8180/realms/software-factory`

### Obtain a token (password grant)

```bash
curl -s -X POST http://localhost:8180/realms/software-factory/protocol/openid-connect/token \
  -d "grant_type=password&client_id=mcp-test-client&username=cto&password=cto" \
  | jq -r '.access_token'
```

### Roles

| Role  | Description          |
|-------|----------------------|
| `cto` | Chief Technology Officer |
| `tl`  | Tech Lead            |

Roles are extracted from the `realm_access.roles` JWT claim and mapped to Spring Security authorities (`ROLE_CTO`, `ROLE_TL`).

## Connecting to Claude Code (CLI)

```bash
claude mcp add --transport http software-factory http://localhost:8080/mcp
claude mcp auth software-factory   # triggers the browser OAuth2 flow
```

Or add manually to `~/.claude/settings.json`:

```json
{
  "mcpServers": {
    "software-factory": {
      "type": "http",
      "url": "http://localhost:8080/mcp",
      "auth": {
        "type": "oauth2",
        "scopes": ["openid"]
      }
    }
  }
}
```

## Connecting to Claude Desktop

Add to `~/Library/Application Support/Claude/claude_desktop_config.json`:

```json
{
  "mcpServers": {
    "software-factory": {
      "type": "http",
      "url": "http://localhost:8080/mcp",
      "headers": {
        "Authorization": "Bearer <your-token>"
      }
    }
  }
}
```

## Testing with MCP Inspector

Launch the inspector and connect to the server with a Bearer token in the Authorization header.

```bash
./gradlew bootRun
npx @modelcontextprotocol/inspector
```

Connect to `http://localhost:8080/mcp`. When prompted for headers, add:

```
Authorization: Bearer <token from the curl command above>
```

### Try it

1. **Tools tab** → `list_services`, leave filters empty → returns all 8 services
2. **Tools tab** → `get_service`, `serviceId = payment-service`
3. **Resources tab** → `service://payment-service/readme`
4. **Prompts tab** → `service-overview`, `serviceId = payment-service`

## Running tests

Tests use **Testcontainers** — no manual Docker Compose setup needed. Testcontainers pulls and starts Keycloak automatically, configures the realm programmatically, then tears it down after the suite.

```bash
./gradlew test
```

Requirements: Docker must be running. The first run pulls `quay.io/keycloak/keycloak:26.0` (~500 MB); subsequent runs use the cached image.

### What the tests cover

| Scope | Tests |
|---|---|
| Authentication | Unauthenticated request is rejected; `tl` user can connect |
| Tools | `list_services` with and without filters; `get_service`, `find_owner`, `get_openapi` — happy and error paths |
| Resources | `listResourceTemplates`; `readResource` happy path; unknown service |
| Prompts | `listPrompts`; all four prompts return a valid MCP user message |

### How the test setup works

```
@Container static KeycloakContainer  ← Testcontainers starts Keycloak
@DynamicPropertySource               ← injects the random Keycloak port into jwk-set-uri
@BeforeAll static setUpKeycloak()    ← creates realm, roles, client, users via admin client
@BeforeEach connect()                ← fetches a Bearer token and opens an MCP session
```

## Tools

### `list_services`

Lists services with optional filters.

| Parameter      | Required | Description |
|----------------|----------|-------------|
| `stackName`    | no       | Technology name, e.g. `Java`, `Spring Boot`, `Angular` |
| `stackVersion` | no       | Technology version, e.g. `24`, `3.4.0`. Only used with `stackName` |
| `team`         | no       | Team name, e.g. `commerce`, `platform`, `identity` |
| `status`       | no       | `stable` or `beta` |

### `get_service`

Returns full details of a service by ID.

| Parameter   | Required | Description |
|-------------|----------|-------------|
| `serviceId` | yes      | e.g. `payment-service` |

### `find_owner`

Resolves the responsible team and contact from a service ID or an API path.

| Parameter            | Required | Description |
|----------------------|----------|-------------|
| `serviceIdOrApiPath` | yes      | e.g. `payment-service` or `/payments/v1/charges` |

### `get_openapi`

Returns the OpenAPI contract (YAML) for a service. Available for: `payment-service`, `order-service`, `user-service`.

| Parameter   | Required | Description |
|-------------|----------|-------------|
| `serviceId` | yes      | e.g. `payment-service` |
| `version`   | no       | Defaults to the current version |

## Resources

### `service://{id}/readme`

Returns the README for a service in Markdown format. Covers responsibilities, endpoints, event contracts, dependencies, and on-call contact.

## Prompts

| Prompt | Arguments | Description |
|--------|-----------|-------------|
| `service-overview` | `serviceId` | Full picture: owner, stack, API surface, dependencies, on-call |
| `migration-plan` | `stackName`, `targetVersion` | Services on a stack grouped by team with migration order and risks |
| `onboarding` | _(none)_ | Platform map for new engineers with a recommended exploration path |
| `impact-analysis` | `serviceId` | Blast radius if a service goes down, with mitigation strategies |

## Mock catalogue

| ID | Team | Key stack | Version | Status |
|----|------|-----------|---------|--------|
| `payment-service` | payments | Java 24, Spring Boot 3.4, PostgreSQL 16 | 2.3.1 | stable |
| `order-service` | commerce | Java 24, Spring Boot 3.4, Kafka 3.7 | 1.8.0 | stable |
| `inventory-service` | commerce | Java 21, Spring Boot 3.1, MongoDB 7 | 1.2.0 | stable |
| `notification-service` | platform | Node.js 22, Express 4.19 | 3.1.0 | stable |
| `user-service` | identity | Java 24, Spring Boot 3.4, Keycloak 24 | 2.0.0 | stable |
| `api-gateway` | platform | Java 24, Spring Boot 3.4, Spring Cloud Gateway 4.1 | 1.5.0 | stable |
| `front-office` | commerce | Angular 19, TypeScript 5.4, Node.js 22 | 4.2.0 | stable |
| `analytics-service` | data | Python 3.12, FastAPI 0.111, Pandas 2.2 | 0.9.0 | beta |

## Project structure

```
src/main/java/com/othmane/sfmcp/
├── catalog/                        # Domain layer
│   ├── service/                    — Service, Technology, ServiceRepository
│   ├── contract/                   — OpenApiSpec, OpenApiRepository
│   ├── ownership/                  — Owner
│   └── readme/                     — Readme, ReadmeRepository
├── mcp/
│   ├── tools/                      # @Tool — list_services, get_service, find_owner, get_openapi
│   ├── resources/                  # @McpResource — service://{id}/readme
│   └── prompts/                    # @McpPrompt — service-overview, migration-plan, onboarding, impact-analysis
└── config/
    ├── McpConfig.java              — registers tool callbacks
    └── SecurityConfig.java         — WebFlux OAuth2 resource server, Keycloak role mapping

docker-compose.yml                  — Keycloak (local dev, started by Spring Boot automatically)
```
