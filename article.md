# Building an Architecture Copilot with Spring AI MCP

Modern microservice platforms grow fast. After a few years, navigating dozens of services — who owns what, what calls what, what breaks if this goes down — becomes a full-time job. This article shows how to build an MCP server with Spring AI that turns your service catalogue into something an AI agent can reason about.

The full source code is available at [github.com/othmane/software-factory-mcp](#).

## What You Need

- **Java 21+** — the project uses Java 25; Java 21 is the minimum
- **Gradle 8+** — the wrapper is included, no installation required
- **Node.js 18+** — only needed to run MCP Inspector via `npx`
- **Claude Code CLI** — to interact with the server from the terminal (`npm install -g @anthropic-ai/claude-code`)

## What Is an MCP Server?

The [Model Context Protocol](https://modelcontextprotocol.io) (MCP) is an open standard that defines how AI agents discover and invoke capabilities exposed by external systems. Think of it as a structured API contract between a language model and the tools it can use — similar to how OpenAPI describes a REST API, but designed for LLM consumption rather than human clients.

An MCP server exposes three primitives:

| Primitive    | Invoked by  | Purpose |
|--------------|-------------|---------|
| **Tool**     | The AI      | Execute an action or query — the AI decides when and how to call it |
| **Resource** | The AI      | Read structured data by URI — like a virtual file system for context |
| **Prompt**   | The user    | A pre-built template that embeds live data into a ready-to-use message |

The key difference from a plain REST API: **the AI drives the invocation**. You describe what each tool does in natural language inside the annotation, and the model decides when to call it based on the conversation. Your descriptions are part of your contract.

## Project Setup

Add the WebFlux-based MCP server starter to `build.gradle`:

```groovy
dependencies {
    implementation 'org.springframework.ai:spring-ai-starter-mcp-server-webflux'
}

dependencyManagement {
    imports {
        mavenBom "org.springframework.ai:spring-ai-bom:2.1.0"
    }
}
```

`spring-ai-starter-mcp-server-webflux` brings in Spring WebFlux and wires the MCP server over Streamable HTTP — the current recommended transport (SSE is deprecated since Spring AI 2.0.0).

Configure the transport in `application.properties`:

```properties
spring.application.name=software-factory-mcp
spring.ai.mcp.server.transport-mode=http
spring.ai.mcp.server.protocol=STREAMABLE
```

`protocol=STREAMABLE` must be set explicitly — there is a known auto-configuration issue where the default does not apply correctly if left unset.

## The Domain: A Microservice Catalogue

The server models a fictional but realistic e-commerce platform. Each service is a plain Java record:

```java
public record Service(
        String id,
        String name,
        String owner,
        String team,
        List<Technology> stack,
        String version,
        String status
) {}
```

Eight services across five teams, backed by in-memory repositories:

| Service                | Team      | Stack                                              |
|------------------------|-----------|----------------------------------------------------|
| `payment-service`      | payments  | Java 24, Spring Boot 3.4, PostgreSQL 16            |
| `order-service`        | commerce  | Java 24, Spring Boot 3.4, Kafka 3.7                |
| `inventory-service`    | commerce  | Java 21, Spring Boot 3.1, MongoDB 7                |
| `notification-service` | platform  | Node.js 22, Express 4.19                           |
| `user-service`         | identity  | Java 24, Spring Boot 3.4, Keycloak 24              |
| `api-gateway`          | platform  | Java 24, Spring Boot 3.4, Spring Cloud Gateway 4.1 |
| `front-office`         | commerce  | Angular 19, TypeScript 5.4, Node.js 22             |
| `analytics-service`    | data      | Python 3.12, FastAPI 0.111, Pandas 2.2             |

Each service also has a README (responsibilities, endpoints, event contracts, dependencies, on-call) and an OpenAPI spec for the three API-first services.

The domain layer is intentionally simple — plain records and in-memory repositories. The interesting part is what the MCP layer does with that data.

## Running the Server

```bash
./gradlew bootRun
```

The server starts on `http://localhost:8080`. The MCP endpoint is at `/mcp`.

Connect Claude Code to the running server:

```bash
claude mcp add --transport http software-factory http://localhost:8080/mcp
```

---

## Tools

Tools are regular Spring `@Component` methods annotated with `@Tool`. Spring AI reflects over them, generates a JSON Schema from their parameters, and registers them with the MCP server. The AI receives the schema and description at runtime and decides when to call each tool.

Tools must be explicitly registered — they are not picked up by component scan alone. Register them in a `@Configuration` class using `MethodToolCallbackProvider`:

```java
@Configuration
public class McpConfig {

    @Bean
    public ToolCallbackProvider toolCallbackProvider(
            ServiceTools serviceTools,
            OwnershipTools ownershipTools,
            ContractTools contractTools) {
        return MethodToolCallbackProvider.builder()
                .toolObjects(serviceTools, ownershipTools, contractTools)
                .build();
    }
}
```

### `list_services`

Lists all services with optional filters by stack, version, team, or status. All parameters are optional — the AI fills in only what the user's question implies.

```java
@Tool(description = """
        List all services in the catalogue.
        Optional filters:
        - stackName: technology name, e.g. 'Java', 'Spring Boot', 'Angular'.
        - stackVersion: technology version, e.g. '24', '3.4.0'. Only applied when stackName is also provided.
        - team: team name, e.g. 'commerce', 'platform'.
        - status: 'stable' or 'beta'.
        """)
public List<Service> list_services(
        @ToolParam(description = "Filter by technology name. Leave null for no filter.", required = false) String stackName,
        @ToolParam(description = "Filter by technology version. Only used when stackName is provided.", required = false) String stackVersion,
        @ToolParam(description = "Filter by team name. Leave null for no filter.", required = false) String team,
        @ToolParam(description = "Filter by status: 'stable' or 'beta'. Leave null for no filter.", required = false) String status) {
    return serviceRepository.findAll().stream()
            .filter(s -> stackName == null || matchesStack(s, stackName, stackVersion))
            .filter(s -> team      == null || s.team().equalsIgnoreCase(team))
            .filter(s -> status    == null || s.status().equalsIgnoreCase(status))
            .toList();
}
```

The return value — a `List<Service>` — is serialized to JSON and passed back to the model as tool output. The model then synthesizes a natural-language answer from it.

**Try it in MCP Inspector:**

<!-- screenshot: Tools tab → list_services, no filters → Run -->

**Try it with Claude Code:**

```
> Which services run on Java 24?
```

<!-- screenshot: Claude calls list_services with stackName=Java, stackVersion=24 and answers from the result -->

---

### `get_service`

Returns full metadata for a single service by ID. Useful when the AI needs precise details rather than a filtered list.

```java
@Tool(description = "Get the full details of a service by its ID (id, name, owner, team, stack, version, status).")
public Service get_service(
        @ToolParam(description = "The service ID, e.g. 'payment-service', 'order-service'.") String serviceId) {
    return serviceRepository.findById(serviceId)
            .orElseThrow(() -> new IllegalArgumentException("Service not found: " + serviceId));
}
```

Throwing an unchecked exception from a tool is safe — Spring AI catches it, serializes the message, and returns it to the model as a tool error so the AI can handle it gracefully.

**Try it in MCP Inspector:**

<!-- screenshot: Tools tab → get_service, serviceId=payment-service → Run -->

**Try it with Claude Code:**

```
> Tell me about the order service
```

<!-- screenshot: Claude calls get_service with serviceId=order-service -->

---

### `find_owner`

Resolves the responsible team and contact from either a service ID or an API path prefix. The same tool handles both input shapes — the method inspects whether the input starts with `/` to pick the lookup strategy.

```java
@Tool(description = """
        Find the owner of a service by its ID or by an API path.
        - serviceId: e.g. 'payment-service'
        - apiPath: e.g. '/payments/v1/charges' — resolved by path prefix convention.
        Returns the responsible team and contact email.
        """)
public Owner find_owner(
        @ToolParam(description = "A service ID (e.g. 'payment-service') or an API path (e.g. '/payments/v1/charges').") String serviceIdOrApiPath) {
    Optional<Service> service = serviceIdOrApiPath.startsWith("/")
            ? serviceRepository.findByApiPath(serviceIdOrApiPath)
            : serviceRepository.findById(serviceIdOrApiPath);

    return service
            .map(s -> new Owner(s.id(), s.name(), s.team(), s.owner()))
            .orElseThrow(() -> new IllegalArgumentException("No owner found for: " + serviceIdOrApiPath));
}
```

This is the kind of tool that shines in incident response. When an alert fires on `/payments/v1/charges`, the AI resolves the owner without the engineer needing to know the service topology.

**Try it in MCP Inspector:**

<!-- screenshot: Tools tab → find_owner, serviceIdOrApiPath=/payments/v1/charges → Run -->

**Try it with Claude Code:**

```
> Who do I contact if /orders/v2/checkout is down?
```

<!-- screenshot: Claude calls find_owner, returns bob.dupont@acme.com, commerce team -->

---

### `get_openapi`

Returns the OpenAPI specification (YAML) for a service. When a `version` is provided the lookup filters by it; otherwise it returns the current spec.

```java
@Tool(description = "Get the OpenAPI contract (YAML) for a service. Returns the spec for the current version if no version is specified.")
public OpenApiSpec get_openapi(
        @ToolParam(description = "The service ID, e.g. 'payment-service', 'order-service'.") String serviceId,
        @ToolParam(description = "The API version, e.g. '2.3.1'. Leave null to get the current version.", required = false) String version) {
    return openApiRepository.findByServiceId(serviceId)
            .filter(spec -> version == null || spec.version().equals(version))
            .orElseThrow(() -> new IllegalArgumentException(
                    version == null
                            ? "No OpenAPI spec found for service: " + serviceId
                            : "No OpenAPI spec found for service: " + serviceId + " version: " + version));
}
```

Available for `payment-service`, `order-service`, and `user-service`.

**Try it in MCP Inspector:**

<!-- screenshot: Tools tab → get_openapi, serviceId=payment-service → Run -->

**Try it with Claude Code:**

```
> What does the POST /payments endpoint expect as a request body?
```

<!-- screenshot: Claude calls get_openapi then answers directly from the spec -->

---

## Resources

Resources are URIs the AI can read to load structured context into the conversation. They are defined with `@McpResource` and scanned automatically — no registration step needed, unlike tools.

### `service://{id}/readme`

Returns the README for a service in Markdown format. The URI template `{id}` is resolved from the requested URI at call time.

```java
@McpResource(
        uri = "service://{id}/readme",
        name = "Service README",
        description = "README documentation for a service: responsibilities, endpoints, dependencies and on-call contact.",
        mimeType = "text/markdown"
)
public String readme(String id) {
    return readmeRepository.findByServiceId(id)
            .map(readme -> readme.content())
            .orElseThrow(() -> new IllegalArgumentException("No README found for service: " + id));
}
```

The `mimeType` hint tells the AI client how to render or interpret the content. Using `text/markdown` lets the client display it formatted rather than as a raw string.

The README is the richest context available for a service — responsibilities, endpoints, event contracts, dependencies, and on-call. The AI reads this resource when it needs deep understanding of a service rather than just its metadata fields.

**Try it in MCP Inspector:**

<!-- screenshot: Resources tab → service://payment-service/readme → Read -->

**Try it with Claude Code:**

```
> Summarise the inventory service for me
```

<!-- screenshot: Claude reads service://inventory-service/readme then produces a summary -->

---

## Prompts

Prompts are user-invocable templates annotated with `@McpPrompt`. Unlike tools — which the AI calls autonomously mid-conversation — prompts are triggered explicitly by the user and return a fully loaded `GetPromptResult` that becomes the opening message of the conversation.

The key design pattern: **embed live data into the prompt at invocation time**. The method queries the repositories, formats the data into the message body, and hands the AI a self-contained context. No follow-up tool calls needed.

### `service-overview`

Full picture of a single service: owner, tech stack, API surface, dependencies, and on-call contact.

```java
@McpPrompt(name = "service-overview",
        description = "Full picture of a service: owner, tech stack, API surface, dependencies, and on-call contact.")
public McpSchema.GetPromptResult serviceOverview(
        @McpArg(name = "serviceId", description = "The service ID, e.g. 'payment-service'", required = true) String serviceId) {

    Service service = serviceRepository.findById(serviceId)
            .orElseThrow(() -> new IllegalArgumentException("Service not found: " + serviceId));

    String stack   = service.stack().stream().map(t -> t.name() + " " + t.version()).collect(joining(", "));
    String openApi = openApiRepository.findByServiceId(serviceId).map(OpenApiSpec::content).orElse("N/A");
    String readme  = readmeRepository.findByServiceId(serviceId).map(Readme::content).orElse("N/A");

    String prompt = """
            Provide a comprehensive overview of the following service.
            ## Service Metadata
            - ID: %s / Name: %s / Owner: %s / Team: %s / Stack: %s / Status: %s
            ## OpenAPI Specification
            %s
            ## README
            %s
            Summarize: who owns it, what it does, what APIs it exposes, its dependencies, and on-call contact.
            """.formatted(service.id(), service.name(), service.owner(), service.team(), stack,
                          service.status(), openApi, readme);

    return new McpSchema.GetPromptResult("Overview of " + service.name(),
            List.of(new McpSchema.PromptMessage(McpSchema.Role.USER, new McpSchema.TextContent(prompt))));
}
```

The prompt embeds metadata + full OpenAPI spec + README in a single message. The AI has everything it needs without issuing a single tool call.

**Try it in MCP Inspector:**

<!-- screenshot: Prompts tab → service-overview, serviceId=order-service → Run -->

**Try it with Claude Code:**

```
> /mcp__software-factory-mcp__service-overview serviceId=order-service
```

<!-- screenshot: Claude produces a structured overview of order-service -->

---

### `migration-plan`

Lists all services on a given stack and drafts a migration plan to reach the target version, grouped by team, with suggested migration order and risks.

```java
@McpPrompt(name = "migration-plan",
        description = "List all services on a given stack and draft a migration plan to reach the target version.")
public McpSchema.GetPromptResult migrationPlan(
        @McpArg(name = "stackName",     description = "Technology name, e.g. 'Spring Boot'", required = true) String stackName,
        @McpArg(name = "targetVersion", description = "Target version, e.g. '4.0.0'",         required = true) String targetVersion) {

    String serviceList = serviceRepository.findAll().stream()
            .filter(s -> s.stack().stream().anyMatch(t -> t.name().equalsIgnoreCase(stackName)))
            .map(s -> {
                String current = s.stack().stream()
                        .filter(t -> t.name().equalsIgnoreCase(stackName))
                        .map(Technology::version).findFirst().orElse("unknown");
                return "- %s (team: %s, owner: %s, current: %s %s)"
                        .formatted(s.name(), s.team(), s.owner(), stackName, current);
            })
            .collect(joining("\n"));
    // ...
}
```

The method builds a filtered, formatted service list directly in the prompt body. The AI receives it already shaped for a migration analysis — no need for the model to call `list_services` and reason about versions itself.

**Try it with Claude Code:**

```
> /mcp__software-factory-mcp__migration-plan stackName="Spring Boot" targetVersion="4.0.0"
```

<!-- screenshot: Claude produces a migration plan grouped by team with risks and ordering -->

---

### `onboarding`

Platform map for new engineers: all services, teams, stacks, event flows, and a recommended exploration order from leaf services to entry points.

```java
@McpPrompt(name = "onboarding",
        description = "Platform map for new engineers: all services, teams, stacks, and how they connect.")
public McpSchema.GetPromptResult onboarding() {

    List<Service> services = serviceRepository.findAll();

    String serviceList = services.stream()
            .map(s -> {
                String stack = s.stack().stream()
                        .map(t -> t.name() + " " + t.version())
                        .collect(joining(", "));
                return "- **%s** | team: %s | owner: %s | stack: %s | status: %s"
                        .formatted(s.name(), s.team(), s.owner(), stack, s.status());
            })
            .collect(joining("\n"));

    String readmes = services.stream()
            .flatMap(s -> readmeRepository.findByServiceId(s.id()).stream())
            .map(r -> "### %s\n%s".formatted(r.serviceId(), r.content()))
            .collect(joining("\n\n"));
    // ...
}
```

This prompt takes no arguments and loads the entire catalogue — all service metadata and all READMEs — in one shot. It is the most context-heavy prompt in the server, designed to be run once when joining a team rather than repeatedly.

**Try it with Claude Code:**

```
> /mcp__software-factory-mcp__onboarding
```

<!-- screenshot: Claude produces a full platform overview with team ownership, service connections, and exploration order -->

---

### `impact-analysis`

Identifies all services directly or indirectly impacted if a given service goes down, and suggests mitigation strategies — circuit breakers, fallbacks, graceful degradation.

It loads all READMEs into the prompt so the AI can cross-reference dependency sections across the entire catalogue and trace transitive impact chains.

**Try it with Claude Code:**

```
> /mcp__software-factory-mcp__impact-analysis serviceId=order-service
```

<!-- screenshot: Claude traces the blast radius from order-service outward -->

---

## What's Next

This server is backed by in-memory data intentionally — the MCP layer is the focus. Connecting it to a real service registry (Backstage, Consul, an internal CMDB) is the natural next step: the annotations, descriptions, and prompt templates stay the same; only the repository implementations change.

Other directions worth exploring:

- **Write tools** — allow the AI to update ownership, flag a service as deprecated, or open a ticket in your issue tracker
- **Graph-aware tools** — expose dependency traversal so the AI can answer "what is the full call chain from front-office to the database?"
- **Multi-tenant resources** — scope the catalogue by team so each engineer's context window only loads what they own
