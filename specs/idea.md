# Architecture Copilot — MCP Server Spec

## Tools

### Catalogue & Ownership

| Tool | Parameters | Description |
|------|-----------|-------------|
| `list_services` | `stack?`, `team?`, `status?` | List services with owner, stack, and version |
| `get_service` | `serviceId` | Full service details (repo, team, SLA, dependencies, endpoints) |
| `find_owner` | `serviceId \| apiPath` | Responsible team and contact |

### Dependencies & Impact

| Tool | Parameters | Description |
|------|-----------|-------------|
| `get_dependencies` | `serviceId`, `direction: upstream\|downstream`, `depth?` | Call graph |
| `find_api_consumers` | `serviceId`, `endpoint` | Who consumes a specific endpoint |
| `find_event_subscribers` | `topic`, `eventType` | Who listens to a Kafka/PubSub event |
| `analyze_contract_change` | `serviceId`, `openApiDiff` | Breaking change or not, impacted consumers |

### Contracts

| Tool | Parameters | Description |
|------|-----------|-------------|
| `get_openapi` | `serviceId`, `version?` | API contract |
| `diff_contracts` | `serviceId`, `fromVersion`, `toVersion` | Diff between two versions |
| `search_field_usage` | `fieldName` | Where a field is used (APIs, events, schemas) |

### Quality & Technical State

| Tool | Parameters | Description |
|------|-----------|-------------|
| `get_build_status` | `serviceId` | Latest CI/CD pipeline |
| `get_quality_metrics` | `serviceId` | Coverage, tech debt, vulnerabilities (Sonar) |
| `find_outdated_dependencies` | `library`, `belowVersion` | e.g. all services below Spring Boot 3 |

### Governance

| Tool | Parameters | Description |
|------|-----------|-------------|
| `check_adr_compliance` | `serviceId` | Gaps against ADRs |
| `search_adrs` | `query` | Search architecture decisions |

---

## Resources

| URI | Description |
|-----|-------------|
| `adr://{id}` | An architecture decision record (e.g. `adr://007-error-handling`) |
| `standards://api-guidelines` | Company REST rules (naming, versioning, errors) |
| `standards://security` | Authentication and secrets management rules |
| `service://{id}/readme` | Service documentation |
| `service://{id}/openapi` | Exposed API contract as a readable resource |
| `catalog://teams` | Team org chart and scopes |
| `catalog://tech-radar` | Adopted, trial, or deprecated technologies |

---

## Prompts

| Prompt | Parameters | Description |
|--------|-----------|-------------|
| `impact_analysis` | `serviceId`, `change` | Impacted services, owners, risk, migration plan |
| `new_service_review` | `serviceId` | Check ADRs, API guidelines, security, observability |
| `migration_plan` | `library`, `targetVersion` | Affected services, migration order by dependency, estimated effort |
| `onboarding_brief` | `team` | Summary for a new joiner (services, main flows, key ADRs) |
| `deprecation_notice` | `serviceId`, `endpoint`, `date` | Draft announcement to consumer teams |

---

## Demo scope

Highlight **4 tools**, **2 resources**, and **1 prompt** for a complete and readable scenario:

- Tools: `get_service`, `find_api_consumers`, `analyze_contract_change`, `check_adr_compliance`
- Resources: one ADR, the API guidelines
- Prompt: `impact_analysis`

---

## Roadmap

### Iteration 1 — Read-only Foundation

> **Goal:** prove the agent understands the information system.

- Monorepo of 6–8 fictional microservices with their OpenAPI specs and a `catalog.yaml` (owner, team, stack)
- Spring Boot MCP server with stdio transport, running locally
- Tools: `list_services`, `get_service`, `get_openapi`, `find_owner`
- Resources: `service://{id}/readme`, `catalog://teams`

**Demo:** "Who manages the payment service and what APIs does it expose?"

---

### Iteration 2 — Dependency Graph & Impact Analysis

> **Goal:** deliver the core value — answer "who breaks if I change this?"

- Dependency graph built from REST clients and event topics
- Tools: `get_dependencies`, `find_api_consumers`, `find_event_subscribers`, `diff_contracts`, `analyze_contract_change`
- Prompt: `impact_analysis`

**Demo:** Remove a field from the order API → impacted services, owners, risk level, migration plan.

---

### Iteration 3 — Governance

> **Goal:** move from a consultation tool to a steering tool.

- Resources: `adr://{id}`, `standards://api-guidelines`, `catalog://tech-radar`
- Tools: `search_adrs`, `check_adr_compliance`, `get_quality_metrics`, `find_outdated_dependencies`
- Prompts: `new_service_review`, `migration_plan`

**Demo:** "Plan the Spring Boot 3 migration" → list of services, migration order by dependency, ADR gaps to fix along the way.

---

### Iteration 4 — Enterprise-Ready

> **Goal:** address a CTO's objections.

- Streamable HTTP transport, deployed on Cloud Run
- OAuth with scopes: a developer sees the catalogue, only an architect can run compliance reviews
- Audit log for every tool call
- One write tool with human validation: `create_deprecation_issue` opens a ticket with each consumer team after confirmation
- Prompt: `deprecation_notice`

**Demo:** two users with different permissions, then a full deprecation flow end-to-end through to created tickets.
