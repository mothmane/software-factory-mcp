# Software Factory MCP

An MCP (Model Context Protocol) server that acts as an architecture copilot for microservice ecosystems. It exposes tools, resources, and prompts so an AI agent can navigate and reason about your service catalogue.

## Build

```bash
./gradlew bootJar
```

The jar is produced at `build/libs/software-factory-mcp-0.0.1-SNAPSHOT.jar`.

## Transport

The server uses **HTTP/SSE** transport. Start it as a regular Spring Boot application and connect MCP clients to it over HTTP.

```bash
./gradlew bootRun
```

The server listens on `http://localhost:8080` by default. The MCP endpoint is at `/mcp`.

## Connecting to Claude Desktop

Add the server to `~/Library/Application Support/Claude/claude_desktop_config.json`:

```json
{
  "mcpServers": {
    "software-factory": {
      "type": "http",
      "url": "http://localhost:8080/mcp"
    }
  }
}
```

Restart Claude Desktop. The tools, resources, and prompts will appear automatically.

## Connecting to Claude Code (CLI)

```bash
claude mcp add --transport http software-factory http://localhost:8080/mcp
```

Or edit `~/.claude/settings.json` manually:

```json
{
  "mcpServers": {
    "software-factory": {
      "type": "http",
      "url": "http://localhost:8080/mcp"
    }
  }
}
```

## Testing with MCP Inspector

[MCP Inspector](https://github.com/modelcontextprotocol/inspector) is a visual tool to explore and invoke your MCP server without an AI client. No Node.js installation required — just use `npx`.

### Launch

Start the server first, then open the inspector pointing at the SSE endpoint:

```bash
./gradlew bootRun
npx @modelcontextprotocol/inspector
```

Connect to `http://localhost:8080/mcp` in the inspector UI (default: `http://localhost:5173`).

### What you can do

- **Tools tab** — browse all registered tools, fill in parameters via a form, and invoke them directly
- **Resources tab** — list and read exposed resources (e.g. README for a service)
- **Prompts tab** — browse and invoke registered prompts with their arguments

### Try it

1. Start the server: `./gradlew bootRun`
2. Run the inspector and connect to `http://localhost:8080/mcp`
3. **Tools tab** → select `list_services`, leave all fields empty, click **Run**
4. **Tools tab** → select `get_service`, set `serviceId` to `payment-service`, click **Run**
5. **Resources tab** → select `service://payment-service/readme`, click **Read**
6. **Prompts tab** → select `service-overview`, set `serviceId` to `payment-service`, click **Run**

## Tools

Tools are split by responsibility under `mcp/tools/`.

### `list_services` — `ServiceTools`

Lists services with optional filters.

| Parameter      | Type   | Required | Description |
|----------------|--------|----------|-------------|
| `stackName`    | string | no       | Technology name, e.g. `Java`, `Spring Boot`, `Angular` |
| `stackVersion` | string | no       | Technology version, e.g. `24`, `3.4.0`. Only used with `stackName` |
| `team`         | string | no       | Team name, e.g. `commerce`, `platform`, `identity` |
| `status`       | string | no       | `stable` or `beta` |

**Examples:**
- "List all services" → no filters
- "Which services run on Java 24?" → `stackName=Java`, `stackVersion=24`
- "Show me all beta services" → `status=beta`
- "What does the commerce team own?" → `team=commerce`

---

### `get_service` — `ServiceTools`

Returns full details of a service by ID.

| Parameter   | Type   | Required | Description |
|-------------|--------|----------|-------------|
| `serviceId` | string | yes      | e.g. `payment-service`, `order-service` |

---

### `find_owner` — `OwnershipTools`

Resolves the responsible team and contact from a service ID or an API path.

| Parameter            | Type   | Required | Description |
|----------------------|--------|----------|-------------|
| `serviceIdOrApiPath` | string | yes      | Service ID (e.g. `payment-service`) or API path (e.g. `/payments/v1/charges`) |

**Examples:**
- `payment-service` → alice.martin@acme.com, payments team
- `/payments/v1/charges` → resolved by path prefix to the same owner

---

### `get_openapi` — `ContractTools`

Returns the OpenAPI contract (YAML) for a service.

| Parameter   | Type   | Required | Description |
|-------------|--------|----------|-------------|
| `serviceId` | string | yes      | e.g. `payment-service`, `order-service` |
| `version`   | string | no       | e.g. `2.3.1`. Defaults to the current version |

OpenAPI specs are available for: `payment-service`, `order-service`, `user-service`.

---

## Resources

Resources are defined using `@McpResource` annotations under `mcp/resources/`.

### `service://{id}/readme`

Returns the README for a service in Markdown format.

| Variable | Description |
|----------|-------------|
| `{id}`   | Service ID, e.g. `payment-service`, `order-service` |

**Examples:**
- `service://payment-service/readme`
- `service://order-service/readme`
- `service://api-gateway/readme`

Each README covers: responsibilities, endpoints, event contracts, dependencies, and on-call contact.

---

## Prompts

Prompts are pre-built templates defined under `mcp/prompts/`. They embed live catalog data into a ready-to-use message, so the AI has full context without manual tool chaining.

### `service-overview`

Full picture of a single service: owner, tech stack, API surface, dependencies, and on-call contact.

| Argument    | Required | Description |
|-------------|----------|-------------|
| `serviceId` | yes      | e.g. `payment-service` |

Embeds: service metadata + OpenAPI spec + README.

---

### `migration-plan`

Lists all services on a given stack and drafts a migration plan to reach the target version, grouped by team with suggested order and risks.

| Argument        | Required | Description |
|-----------------|----------|-------------|
| `stackName`     | yes      | e.g. `Spring Boot` |
| `targetVersion` | yes      | e.g. `4.0.0` |

Embeds: filtered service list with current versions per team.

---

### `onboarding`

Platform map for new engineers: all services, teams, stacks, data flows, and event contracts — with a friendly entry-point summary.

| Argument | Required | Description |
|----------|----------|-------------|
| _(none)_ | —        | No arguments needed |

Embeds: full service catalog + all READMEs.

---

### `impact-analysis`

Identifies all services directly or indirectly impacted if a given service goes down, and suggests mitigations.

| Argument    | Required | Description |
|-------------|----------|-------------|
| `serviceId` | yes      | e.g. `payment-service` |

Embeds: all READMEs for cross-referencing dependency chains.

---

## Mock catalogue

The server ships with 8 fictional services:

| ID                     | Team      | Key stack                                          | Version | Status |
|------------------------|-----------|----------------------------------------------------|---------|--------|
| `payment-service`      | payments  | Java 24, Spring Boot 3.4, PostgreSQL 16            | 2.3.1   | stable |
| `order-service`        | commerce  | Java 24, Spring Boot 3.4, Kafka 3.7                | 1.8.0   | stable |
| `inventory-service`    | commerce  | Java 21, Spring Boot 3.1, MongoDB 7                | 1.2.0   | stable |
| `notification-service` | platform  | Node.js 22, Express 4.19                           | 3.1.0   | stable |
| `user-service`         | identity  | Java 24, Spring Boot 3.4, Keycloak 24              | 2.0.0   | stable |
| `api-gateway`          | platform  | Java 24, Spring Boot 3.4, Spring Cloud Gateway 4.1 | 1.5.0   | stable |
| `front-office`         | commerce  | Angular 19, TypeScript 5.4, Node.js 22             | 4.2.0   | stable |
| `analytics-service`    | data      | Python 3.12, FastAPI 0.111, Pandas 2.2             | 0.9.0   | beta   |

## Project structure

```
src/main/java/com/othmane/sfmcp/
├── catalog/                        # Domain layer — split by subdomain
│   ├── service/
│   │   ├── Technology.java
│   │   ├── Service.java
│   │   └── ServiceRepository.java
│   ├── contract/
│   │   ├── OpenApiSpec.java
│   │   └── OpenApiRepository.java
│   ├── ownership/
│   │   └── Owner.java
│   └── readme/
│       ├── Readme.java
│       └── ReadmeRepository.java
├── mcp/
│   ├── tools/                      # MCP tools (@Tool)
│   │   ├── ServiceTools.java       — list_services, get_service
│   │   ├── OwnershipTools.java     — find_owner
│   │   └── ContractTools.java      — get_openapi
│   ├── resources/                  # MCP resources (@McpResource)
│   │   └── ReadmeResource.java     — service://{id}/readme
│   └── prompts/                    # MCP prompts (@McpPrompt)
│       └── CatalogPrompts.java     — service-overview, migration-plan, onboarding, impact-analysis
└── config/
    └── McpConfig.java              # Registers all tool classes
```
