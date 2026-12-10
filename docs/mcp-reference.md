# MCP reference

The server exposes **3 tools**, **1 resource template**, and **4 prompts** over the `/mcp` endpoint.

---

## Tools

Registered via `McpConfig` → `MethodToolCallbackProvider` from `ServiceTools`, `OwnershipTools`, and `ContractTools`.

---

### `list_services`

List all services, with optional filters.

**Parameters**

| Name | Type | Required | Description |
|---|---|---|---|
| `stackName` | string | No | Filter by technology name, e.g. `Java`, `Spring Boot`, `Angular` |
| `stackVersion` | string | No | Filter by technology version, e.g. `24`, `3.4.0`. Only applied when `stackName` is also provided |
| `team` | string | No | Filter by team name, e.g. `commerce`, `platform` |
| `status` | string | No | Filter by status: `stable` or `beta` |

**Returns** `List<Service>` — all matching services with full metadata.

**Example queries**
- All services → no parameters
- All Java services → `stackName=Java`
- Commerce team → `team=commerce`
- Beta services → `status=beta`
- Java 24 services → `stackName=Java`, `stackVersion=24`

---

### `get_service`

Get the full details of a single service by ID.

**Parameters**

| Name | Type | Required | Description |
|---|---|---|---|
| `serviceId` | string | Yes | Service ID, e.g. `payment-service`, `order-service` |

**Returns** `Service` — id, name, owner, team, stack, version, status.

**Throws** `IllegalArgumentException` if the service is not found.

---

### `find_owner`

Find the owner of a service by its ID or by an API path.

**Parameters**

| Name | Type | Required | Description |
|---|---|---|---|
| `serviceIdOrApiPath` | string | Yes | A service ID (e.g. `payment-service`) or an API path (e.g. `/payments/v1/charges`) |

**Returns** `Owner` — serviceId, serviceName, team, contact email.

**Path resolution**: if the input starts with `/`, the repository matches it by prefix against `/{serviceId}` or `/{team}`.

**Throws** `IllegalArgumentException` if no match is found.

---

### `get_openapi`

Get the OpenAPI contract (YAML) for a service.

**Parameters**

| Name | Type | Required | Description |
|---|---|---|---|
| `serviceId` | string | Yes | Service ID, e.g. `payment-service` |
| `version` | string | No | Specific version to retrieve, e.g. `2.3.1`. Omit to get the available version |

**Returns** `OpenApiSpec` — serviceId, version, content (full YAML).

**Throws** `IllegalArgumentException` if no spec is found (or if the requested version doesn't match).

> Only `payment-service`, `order-service`, and `user-service` currently have specs.

---

## Resources

### `service://{id}/readme`

Fetch the Markdown README for a service.

**URI template** `service://{id}/readme`

**Parameters**

| Name | Description |
|---|---|
| `id` | Service ID, e.g. `payment-service` |

**Returns** Markdown string — responsibilities, endpoints, dependencies, and on-call contact.

**MIME type** `text/markdown`

**Throws** `IllegalArgumentException` if no README is found.

---

## Prompts

Prompts are pre-built instructions that inject catalog data into a structured message for Claude to reason over.

---

### `service-overview`

Full picture of a service: owner, tech stack, API surface, dependencies, and on-call contact.

**Arguments**

| Name | Required | Description |
|---|---|---|
| `serviceId` | Yes | e.g. `payment-service` |

**What it injects** — service metadata (id, name, owner, team, version, status, stack) + OpenAPI spec + README.

**Claude is asked to** summarize who owns the service, what it does, what APIs it exposes, its dependencies, and the on-call contact.

---

### `migration-plan`

List all services on a given technology and draft a migration plan to reach a target version.

**Arguments**

| Name | Required | Description |
|---|---|---|
| `stackName` | Yes | Technology name, e.g. `Spring Boot` |
| `targetVersion` | Yes | Target version, e.g. `4.0.0` |

**What it injects** — all services that use `stackName`, with their current version, team, and owner.

**Claude is asked to** group services by team, suggest a migration order considering inter-service dependencies, and outline key steps and risks.

---

### `onboarding`

Platform map for new engineers: all services, teams, stacks, and how they connect.

**Arguments** — none.

**What it injects** — full service list (name, team, owner, stack, status) + all README documents.

**Claude is asked to** explain what each team owns, how services connect, the main data and event flows, the top 3 things a newcomer should understand first, and a recommended exploration order (leaf services → entry points).

---

### `impact-analysis`

Identify all services directly or indirectly impacted if a given service goes down.

**Arguments**

| Name | Required | Description |
|---|---|---|
| `serviceId` | Yes | e.g. `payment-service` |

**What it injects** — the target service + all README documents (Claude reads dependency sections to infer the graph).

**Claude is asked to** identify direct dependants, transitive dependants, broken user-facing functionality, and mitigation strategies (circuit breakers, fallbacks, graceful degradation).
