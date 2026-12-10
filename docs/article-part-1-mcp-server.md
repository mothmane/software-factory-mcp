# Building an MCP Server with Spring AI: Giving Your AI Access to the Service Catalogue (Part 1)

> This is **Part 1** of a two-part series.
> - **Part 1 (this article):** build an MCP server that exposes a service catalogue as tools, resources and prompts, and explore it with MCP Inspector and Claude Code.
> - **Part 2:** [Securing an MCP Server with Spring AI and OAuth2](article-part-2-securing-mcp-server.md). Put the same server behind Keycloak so only authenticated users can query it.

Modern microservice platforms grow fast. After a few years, navigating dozens of services becomes a full-time job: who owns what, what calls what, what breaks if this goes down. This article shows how to build an MCP server with Spring AI that turns your service catalogue into something an AI agent can reason about.

The source code for this part is at commit [`0f3d37b`](#) of [github.com/othmane/software-factory-mcp](#).

## What You Need

- **Java 25** (JDK): required by the Gradle toolchain; a newer JDK alone is not enough
- **Gradle 9.9.3**: provided by the wrapper (`./gradlew`), so you don't need to install it
- **Node.js 22+**: only needed to run MCP Inspector with `npx`
- **Claude Code CLI**: a recent version, to talk to the server from the terminal (`npm install -g @anthropic-ai/claude-code`)

## What Is an MCP Server?

The [Model Context Protocol](https://modelcontextprotocol.io) (MCP) is an open standard that defines how AI agents discover and invoke capabilities exposed by external systems. Think of it as a structured API contract between a language model and the tools it can use — similar to how OpenAPI describes a REST API, but designed for LLM consumption rather than human clients.

In this demo we will expose  three primitives:

| Primitive    | Invoked by  | Purpose |
|--------------|-------------|---------|
| **Tool**     | The AI      | Execute an action or query — the AI decides when and how to call it |
| **Resource** | The AI      | Read structured data by URI — like a virtual file system for context |
| **Prompt**   | The user    | A pre-built template that embeds live data into a ready-to-use message |

## The Business Problem: Giving Decision Makers an AI That Knows the Platform

Put yourself in the shoes of a CTO. Your organisation already has a **system catalogue**: an internal platform that knows every service in production, who owns it, what it is built with, which APIs it exposes and what it depends on. It comes with an API — you can list services, get the details of one service, look up an owner, download an OpenAPI contract, read a README.

The data is there. Using it is the hard part.

Say a critical vulnerability is announced in Spring Boot 3.1 and you need to know your exposure before the 10 a.m. leadership meeting. Answering that means:

1. Calling the catalogue to list every service running Spring Boot
2. Filtering out the versions that are not affected
3. Calling the ownership API for each remaining service to find the team and on-call contact
4. Reading each service's README to find out what depends on it — a vulnerable service behind the API gateway is not the same risk as an internal batch job
5. Putting all of it together into something you can act on: what is exposed, who fixes it, in what order

None of these steps is hard. But together they take an engineer half a day, and by the time the spreadsheet is ready the question has changed. Impact analysis, migration planning, audits and reorganisations all follow the same pattern: **several API calls, then a person cross-referencing the results by hand.**

A language model is very good at that second part — chaining calls, joining results, reasoning about dependencies and writing a clear summary. What it lacks is access. Claude does not know your services, your teams or your architecture, and it should not have to guess.

That is the gap this series fills. In this part, we wrap the catalogue's capabilities in an MCP server so that any MCP-compatible assistant (Claude Code, Claude Desktop, an internal agent) can call them as **tools**. The catalogue stays the source of truth; the AI becomes the analyst that queries it on demand. The data is internal, so in [Part 2](article-part-2-securing-mcp-server.md) we secure the server with **OAuth2**, so that only authenticated users can reach it.

### What the CTO Can Ask at the End of This Series

Once the server is connected, decision makers ask questions in plain language and Claude decides which tools to call, in which order, and how to combine the results:

**Risk and impact analysis**
- *"If `payment-service` goes down during Black Friday, which services and user journeys are affected, and which teams should be on standby?"*
- *"Which services sit directly behind the API gateway? Rank them by how critical they are to placing an order."*
- *"A CVE was just published for Spring Boot 3.1. Which services are exposed, who owns them, and who should I call first?"*

**Technology governance and migration**
- *"How many services are still on Java 21? Draft a migration plan to Java 24, grouped by team, with the riskiest services last."*
- *"Give me a breakdown of our technology stack: languages, frameworks, databases. Where are we fragmented?"*
- *"Which services are still in beta? Is any production-critical flow relying on them?"*

**Ownership and organisation**
- *"Who owns `/payments/v1/charges`, and how do I reach the on-call engineer?"*
- *"We're merging the commerce and platform teams. What will the new team own, and which services would be the hardest to hand over?"*
- *"Which team owns the most services? Is anyone carrying too much operational load?"*

**APIs and contracts**
- *"Summarise the public API of `order-service`. What would break for consumers if we removed the v1 endpoints?"*
- *"Compare the API contracts of `payment-service` and `order-service`. Are our conventions for errors and pagination consistent?"*

**Onboarding and communication**
- *"I'm presenting the platform architecture to the board tomorrow. Give me a one-page overview of our services, teams and how they connect."*
- *"A new VP of Engineering starts on Monday. Write them a briefing on the platform and its main risks."*

Each of these used to be a ticket for an engineer. With the MCP server, it is one question — answered from live catalogue data, not from memory or an outdated wiki page.

## Project Setup

The project is a Spring Boot 4.2 application on Java 25. Add the WebFlux-based MCP server starter to `build.gradle`:

```groovy
plugins {
    id 'java'
    id 'org.springframework.boot' version '4.2.0'
    id 'io.spring.dependency-management' version '1.1.7'
}

java {
    toolchain {
        languageVersion = JavaLanguageVersion.of(25)
    }
}

dependencies {
    implementation 'org.springframework.ai:spring-ai-starter-mcp-server-webflux'
    testImplementation 'org.springframework.boot:spring-boot-starter-test'
}

dependencyManagement {
    imports {
        mavenBom "org.springframework.ai:spring-ai-bom:2.1.0"
    }
}
```

`spring-ai-starter-mcp-server-webflux` brings in Spring WebFlux and runs the MCP server over Streamable HTTP. That is the recommended transport now: SSE has been deprecated since Spring AI 2.0.0.

Configure the transport in `application.properties`:

```properties
spring.application.name=software-factory-mcp
spring.ai.mcp.server.transport-mode=http
spring.ai.mcp.server.protocol=STREAMABLE
```

You must set `protocol=STREAMABLE` explicitly. There is a known auto-configuration issue: if you leave it unset, the default is not applied correctly.

## Modelling the Catalogue

In a real company, the catalogue from [The Business Problem](#the-business-problem-giving-decision-makers-an-ai-that-knows-the-platform) would be Backstage, a CMDB or an internal platform API. To keep the focus on MCP, this project replaces it with a fictional e-commerce platform held in memory. Each service is a plain Java record:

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

The catalogue has eight services spread across five teams:

| Service                | Team      | Stack                                              | Status |
|------------------------|-----------|----------------------------------------------------|--------|
| `payment-service`      | payments  | Java 24, Spring Boot 3.4, PostgreSQL 16            | stable |
| `order-service`        | commerce  | Java 24, Spring Boot 3.4, Kafka 3.7                | stable |
| `inventory-service`    | commerce  | Java 21, Spring Boot 3.1, MongoDB 7                | stable |
| `notification-service` | platform  | Node.js 22, Express 4.19                           | stable |
| `user-service`         | identity  | Java 24, Spring Boot 3.4, Keycloak 24              | stable |
| `api-gateway`          | platform  | Java 24, Spring Boot 3.4, Spring Cloud Gateway 4.1 | stable |
| `front-office`         | commerce  | Angular 19, TypeScript 5.4, Node.js 22             | stable |
| `analytics-service`    | data      | Python 3.12, FastAPI 0.111, Pandas 2.2             | beta   |

Every service also has a README covering its responsibilities, endpoints, event contracts, dependencies and on-call contact. The three API-first services (`payment-service`, `order-service` and `user-service`) also have an OpenAPI spec.

These are the same capabilities a real catalogue API offers: list services, get one service, find an owner, fetch a contract, read the documentation. The domain layer is deliberately simple, with plain records and in-memory repositories. To move to a real registry, you only change the repository implementations. Everything in the MCP layer stays the same.

## Running the Server

```bash
./gradlew bootRun
```

The server starts on `http://localhost:8080`, with the MCP endpoint at `/mcp`.

> **Note:** in this part the server has no authentication. Anyone who can reach port 8080 can read the whole catalogue. That is fine on your laptop, and it is exactly what Part 2 fixes.

### Connecting MCP Inspector

[MCP Inspector](https://github.com/modelcontextprotocol/inspector) is a browser-based tool for calling an MCP server's tools, resources and prompts directly, with no LLM involved. It is the quickest way to check what your server exposes and what each call returns:

```bash
npx @modelcontextprotocol/inspector
```

Choose the **Streamable HTTP** transport, enter `http://localhost:8080/mcp` and click **Connect**. The **Tools**, **Resources** and **Prompts** tabs list everything the server registers.

<!-- screenshot: MCP Inspector connected to http://localhost:8080/mcp -->

### Connecting Claude Code

```bash
claude mcp add --transport http software-factory http://localhost:8080/mcp
```

Start Claude Code and run `/mcp` to check that **software-factory** is connected.

---

## Tools

Tools are ordinary methods on Spring `@Component` classes, annotated with `@Tool`. Spring AI reads these methods, generates a JSON Schema from their parameters, and registers them with the MCP server. At runtime the AI receives each tool's schema and description, and decides for itself when to call it.

Component scanning alone does not register tools. You have to register them explicitly in a `@Configuration` class, using `MethodToolCallbackProvider`:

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

Each tool maps to one call on the catalogue API. Descriptions matter more than usual here. They are the only documentation the model gets, and the model relies on them to choose the right tool and fill in the right parameters.

### `list_services`

Lists every service, with optional filters for stack, version, team and status. All the parameters are optional: the AI fills in only the ones the user's question implies.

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

The method returns a `List<Service>`. Spring AI serializes it to JSON and passes it back to the model as the tool's output, and the model writes its natural-language answer from that.

**Try it in MCP Inspector:**

<!-- screenshot: Tools tab → list_services, no filters → Run -->

**Try it with Claude Code:**

```
> Which services run on Java 24?
```

<!-- screenshot: Claude calls list_services with stackName=Java, stackVersion=24 and answers from the result -->

---

### `get_service`

Returns the full metadata for one service, looked up by ID. The AI uses it when it needs exact details about a single service rather than a filtered list.

```java
@Tool(description = "Get the full details of a service by its ID (id, name, owner, team, stack, version, status).")
public Service get_service(
        @ToolParam(description = "The service ID, e.g. 'payment-service', 'order-service'.") String serviceId) {
    return serviceRepository.findById(serviceId)
            .orElseThrow(() -> new IllegalArgumentException("Service not found: " + serviceId));
}
```

It is safe to throw an unchecked exception from a tool. Spring AI catches it and returns the message to the model as a tool error (`isError: true`), so the AI can recover. For example, it might call `list_services` to find the correct ID.

**Try it in MCP Inspector:**

<!-- screenshot: Tools tab → get_service, serviceId=payment-service → Run -->

**Try it with Claude Code:**

```
> Tell me about the order service
```

<!-- screenshot: Claude calls get_service with serviceId=order-service -->

---

### `find_owner`

Finds the responsible team and contact, given either a service ID or an API path. One tool handles both kinds of input: if the input starts with `/`, the method looks it up as a path; otherwise it looks it up as an ID. Paths are resolved by a prefix convention, where the first path segment is the service ID or the team name.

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

This tool shines during incident response. When an alert fires on `/payments/v1/charges`, the AI finds the owner, and the engineer doesn't need to know how the services are laid out.

**Try it in MCP Inspector:**

<!-- screenshot: Tools tab → find_owner, serviceIdOrApiPath=/payments/v1/charges → Run -->

**Try it with Claude Code:**

```
> Who do I contact if /payments/v1/refunds is returning 500s?
```

<!-- screenshot: Claude calls find_owner, returns alice.martin@acme.com, payments team -->

---

### `get_openapi`

Returns a service's OpenAPI specification as YAML. If you pass a `version`, the lookup filters on it; otherwise you get the current spec.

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

Specs exist only for `payment-service`, `order-service` and `user-service`.

**Try it in MCP Inspector:**

<!-- screenshot: Tools tab → get_openapi, serviceId=payment-service → Run -->

**Try it with Claude Code:**

```
> What does the POST /payments endpoint expect as a request body?
```

<!-- screenshot: Claude calls get_openapi then answers directly from the spec -->

---

## Resources

Resources are URIs that the AI can read to load structured context into the conversation. You define them with `@McpResource`, and Spring AI picks them up automatically. Unlike tools, they need no registration step.

### `service://{id}/readme`

Returns a service's README in Markdown. The `{id}` in the URI template is filled in from the requested URI when the resource is read.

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

The `mimeType` hint tells the client how to render or interpret the content. With `text/markdown`, the client can show the README formatted instead of as a raw string.

The README is the richest context the server holds for a service: responsibilities, endpoints, event contracts, dependencies and on-call. It is also where the dependency graph lives, and the graph is what impact analysis needs.

**Try it in MCP Inspector:**

<!-- screenshot: Resources tab → service://payment-service/readme → Read -->

**Try it with Claude Code:**

In Claude Code, type `@` to attach a resource to your message:

```
> Summarise @software-factory:service://inventory-service/readme for me
```

<!-- screenshot: Claude reads service://inventory-service/readme then produces a summary -->

---

## Prompts

Prompts are templates the user invokes, annotated with `@McpPrompt`. The AI calls tools on its own in the middle of a conversation. Prompts are different: the user triggers them explicitly, and each one returns a complete `GetPromptResult` that becomes the opening message of the conversation.

The key design pattern is to **embed live data in the prompt at the moment it is invoked**. The method queries the repositories, formats the data into the message body, and gives the AI a self-contained context, so no follow-up tool calls are needed. Prompts are how you turn the analyses decision makers run again and again into one-command workflows.

In Claude Code, prompts show up as slash commands named `/mcp__<server>__<prompt>`. You pass arguments separated by spaces.

### `service-overview`

Gives the full picture of one service: owner, tech stack, API surface, dependencies and on-call contact.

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

The prompt puts the metadata, the full OpenAPI spec and the README into a single message. The AI has everything it needs without making a single tool call.

**Try it in MCP Inspector:**

<!-- screenshot: Prompts tab → service-overview, serviceId=order-service → Run -->

**Try it with Claude Code:**

```
> /mcp__software-factory__service-overview order-service
```

<!-- screenshot: Claude produces a structured overview of order-service -->

---

### `migration-plan`

Lists every service on a given stack and drafts a plan for migrating them to a target version. The plan is grouped by team, with a suggested migration order and the risks involved.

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

The method builds the filtered, formatted list of services right into the prompt body. The AI receives it already shaped for a migration analysis, so the model doesn't have to call `list_services` and work through the versions itself.

**Try it with Claude Code:**

```
> /mcp__software-factory__migration-plan "Spring Boot" 4.0.0
```

<!-- screenshot: Claude produces a migration plan grouped by team with risks and ordering -->

---

### `onboarding`

A map of the platform for new engineers, or for a new VP: all services, teams, stacks and event flows, plus a recommended order for exploring them, from leaf services up to entry points.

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

This prompt takes no arguments and loads the entire catalogue in one go: all the service metadata and all the READMEs. It is the server's most context-heavy prompt. It is meant to be run once, when someone joins, not over and over.

**Try it with Claude Code:**

```
> /mcp__software-factory__onboarding
```

<!-- screenshot: Claude produces a full platform overview with team ownership, service connections, and exploration order -->

---

### `impact-analysis`

This is the CTO's question from the start of this article, turned into a command. It finds every service that would be affected, directly or indirectly, if a given service went down. It also suggests mitigations such as circuit breakers, fallbacks and graceful degradation.

```java
@McpPrompt(name = "impact-analysis",
        description = "Identify all services directly or indirectly impacted if a given service goes down.")
public McpSchema.GetPromptResult impactAnalysis(
        @McpArg(name = "serviceId", description = "The service ID to analyse, e.g. 'payment-service'", required = true)
        String serviceId) {

    Service service = serviceRepository.findById(serviceId)
            .orElseThrow(() -> new IllegalArgumentException("Service not found: " + serviceId));

    String allReadmes = readmeRepository.findAll().stream()
            .map(r -> "### %s\n%s".formatted(r.serviceId(), r.content()))
            .collect(Collectors.joining("\n\n"));

    String prompt = """
            Analyse the blast radius if **%s** becomes unavailable.

            ## All Service Documentation
            %s

            Based on the dependency sections in each README, identify:
            1. Services that directly depend on %s
            2. Services indirectly affected (transitive dependencies)
            3. User-facing functionality that would break
            4. Suggested mitigation strategies (circuit breakers, fallbacks, graceful degradation)
            """.formatted(service.name(), allReadmes, service.name());

    return new McpSchema.GetPromptResult("Impact analysis for " + service.name(),
            List.of(new McpSchema.PromptMessage(McpSchema.Role.USER, new McpSchema.TextContent(prompt))));
}
```

The prompt loads every README so the AI can compare the dependency sections across the whole catalogue and follow the chains of transitive impact. Done by hand, this is exactly the cross-referencing that takes an engineer half a day.

**Try it with Claude Code:**

```
> /mcp__software-factory__impact-analysis order-service
```

<!-- screenshot: Claude traces the blast radius from order-service outward -->

---

## The CTO in Action

With everything connected, let's come back to the scenario from the beginning: a CVE has just been announced for Spring Boot 3.1, and the leadership meeting is in an hour.

```
> A CVE was just published for Spring Boot 3.1. Which of our services are exposed,
  who owns them, what depends on them, and what should we do first?
```

Claude answers by chaining the server's capabilities:

1. **`list_services`** with `stackName=Spring Boot`, `stackVersion=3.1.0` finds `inventory-service`.
2. **`find_owner`** on `inventory-service` returns the commerce team, with bob.dupont@acme.com as the contact.
3. **`service://…/readme`** resources show who depends on inventory: `order-service` uses it to reserve stock, and the `api-gateway` exposes it publicly under `/inventory/**`.
4. Claude writes a short briefing: what is exposed, how big the blast radius is, who should act, and a suggested order of remediation.

<!-- screenshot: Claude chains list_services → find_owner → readme and produces the CVE briefing -->

The process that used to take half a day of manual API calls and spreadsheet work is now one question, answered from live catalogue data.

But there is a problem. The server answered that question for whoever asked. Anyone on the network can connect an MCP client to `http://localhost:8080/mcp` and read the company's whole architecture map: who owns what, which services are fragile, where the critical paths run.

---

## What's Next

In [Part 2: Securing an MCP Server with Spring AI and OAuth2](article-part-2-securing-mcp-server.md), we put this server behind Keycloak:

- turning the server into an OAuth2 resource server that rejects requests without a valid JWT
- implementing the discovery endpoints the MCP authorization spec requires, so Claude Code and MCP Inspector can find the login page by themselves
- signing in from Claude Code with the authorization code flow and PKCE
- testing the secured server with Testcontainers

The tools, resources and prompts from this part stay exactly as they are.

Other directions worth exploring:

- **A real catalogue:** this server keeps its data in memory on purpose. Connect it to Backstage, Consul or an internal CMDB. Only the repository implementations change; the annotations, descriptions and prompt templates stay the same.
- **Write tools:** let the AI update ownership, mark a service as deprecated, or open a ticket in your issue tracker.
- **Graph-aware tools:** expose dependency traversal as a tool, so the AI can answer "what is the full call chain from front-office to the database?" without reading every README.
