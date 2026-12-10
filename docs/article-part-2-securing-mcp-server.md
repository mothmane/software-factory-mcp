# Securing an MCP Server with Spring AI and OAuth2 (Part 2)

> This is **Part 2** of a two-part series.
> - **Part 1:** [Building an MCP Server with Spring AI](article-part-1-mcp-server.md). Expose a service catalogue as MCP tools, resources and prompts, and explore it with MCP Inspector and Claude Code.
> - **Part 2 (this article):** put that server behind OAuth2 with Keycloak, so only authenticated users can query it.

In [Part 1](article-part-1-mcp-server.md) we built an MCP server that gives an AI assistant access to a company's service catalogue. It has four tools (`list_services`, `get_service`, `find_owner`, `get_openapi`), a README resource, and four prompts (`service-overview`, `migration-plan`, `onboarding`, `impact-analysis`). A CTO can ask Claude *"which services are exposed to this CVE, and who owns them?"* and get an answer in seconds.

The server also answers that question for anyone else who asks.

The catalogue describes the company's whole architecture: who owns what, which services are fragile, and where the critical paths run. That is internal information. An MCP server that hands it to anyone who can reach `/mcp` is a data leak waiting to happen. In this part we fix that with OAuth2, without changing a single tool.

The full source code is available at [github.com/othmane/software-factory-mcp](#).

## What You Need

- **The server from [Part 1](article-part-1-mcp-server.md)**
- **Java 25** (JDK) and **Gradle 9.9.3** (via `./gradlew`), as in Part 1
- **Docker** with **Compose v2**: to run Keycloak 26.0.8, and Testcontainers in the tests
- **Claude Code CLI**: a recent version with HTTP MCP and OAuth support (`--client-id`, `--callback-port`)
- **Node.js 22+** (optional): for MCP Inspector

## How MCP Authorization Works

The [MCP authorization specification](https://modelcontextprotocol.io/specification/2026-07-28/basic/authorization) builds on standard OAuth 2.0. There are three actors:

| Actor | Role in this project |
|---|---|
| **MCP client** (Claude Code, MCP Inspector) | Runs the login flow and sends the access token with every request |
| **MCP server** (this app, `:8080`) | *Resource server*: it protects `/mcp` and validates JWTs |
| **Authorization server** (Keycloak, `:8180`) | Shows the login page and issues signed JWTs |

The MCP server never sees a password and never issues a token. Its only job is to check them. Everything we add in this part lives in the configuration layer: two classes, a few properties and a Docker Compose file. The tools, resources and prompts from Part 1 don't change at all.

## Adding the Dependencies

Add three dependencies to `build.gradle`, alongside the MCP starter from Part 1:

```groovy
dependencies {
    implementation 'org.springframework.ai:spring-ai-starter-mcp-server-webflux'
    // Validates the JWTs issued by Keycloak
    implementation 'org.springframework.boot:spring-boot-starter-oauth2-resource-server'
    // Starts Keycloak from docker-compose.yml during development
    developmentOnly 'org.springframework.boot:spring-boot-docker-compose'

    testImplementation 'org.springframework.boot:spring-boot-starter-test'
    // A disposable Keycloak for integration tests
    testImplementation 'com.github.dasniko:testcontainers-keycloak:3.6.0'
    testImplementation 'org.testcontainers:testcontainers-junit-jupiter'
}
```

- **`spring-boot-starter-oauth2-resource-server`** turns the application into an OAuth2 *resource server*. It accepts requests that carry a valid JWT and rejects all others. It never issues tokens itself.
- **`spring-boot-docker-compose`** finds `docker-compose.yml` at startup and brings Keycloak up for you. It is used in development only.
- **`testcontainers-keycloak`** starts a throwaway Keycloak for the integration tests.

## The Authorization Server: Keycloak

Keycloak runs in Docker. The `software-factory` realm is imported on first start:

```yaml
services:
  keycloak:
    image: quay.io/keycloak/keycloak:26.0.8
    command: start-dev --import-realm
    environment:
      KC_BOOTSTRAP_ADMIN_USERNAME: admin
      KC_BOOTSTRAP_ADMIN_PASSWORD: admin
      KC_HTTP_PORT: 8180
      KC_HEALTH_ENABLED: "true"
      KC_IMPORT_STRATEGY: IGNORE_EXISTING
    ports:
      - "8180:8180"
      - "9000:9000"
    volumes:
      - ./src/test/resources/keycloak:/opt/keycloak/data/import:ro
```

The realm file (`src/test/resources/keycloak/software-factory-realm.json`) defines two users who match the people from our business scenario:

| Username | Password | Role |
|---|---|---|
| `cto` | `cto` | CTO |
| `tl` | `tl` | Tech Lead |

It also defines one client per kind of consumer:

| Client | Flow | Used by |
|---|---|---|
| `claude-code` | Authorization code + PKCE (S256), redirect `http://localhost:8765/callback` | Claude Code |
| `mcp-inspector` | Authorization code + PKCE, redirect `http://localhost:6274/oauth/callback` | MCP Inspector |
| `mcp-test-client` | Resource owner password grant | Integration tests only |

Here is the Claude Code client:

```json
{
  "clientId": "claude-code",
  "enabled": true,
  "publicClient": true,
  "standardFlowEnabled": true,
  "directAccessGrantsEnabled": false,
  "redirectUris": ["http://localhost:8765/callback", "http://127.0.0.1:8765/callback"],
  "attributes": { "pkce.code.challenge.method": "S256" }
}
```

Claude Code runs on the user's machine and cannot keep a secret, so `claude-code` is a **public client**. PKCE does the job a client secret would otherwise do. The redirect URI pins the local port that Claude Code listens on to receive the authorization code.

> **Realm import caveat:** because of `KC_IMPORT_STRATEGY: IGNORE_EXISTING`, edits to the realm file are **not** applied to a Keycloak container that already exists. After changing the realm, recreate the container with `docker compose down && docker compose up -d`.

## The Resource Server: Validating Tokens

Add the security properties to `application.properties`:

```properties
app.base-url=http://localhost:8080
keycloak.issuer-uri=http://localhost:8180/realms/software-factory
spring.security.oauth2.resourceserver.jwt.jwk-set-uri=${keycloak.issuer-uri}/protocol/openid-connect/certs
```

We set `jwk-set-uri` rather than `issuer-uri` on purpose. `issuer-uri` makes Spring call Keycloak's OIDC discovery endpoint during startup. With Docker Compose, Keycloak is often still starting at that point, so the application fails to boot. `jwk-set-uri` loads Keycloak's public keys lazily, on the first request that carries a token. By then Keycloak is up.

Next comes the security filter chain. Since the MCP server runs on WebFlux, this is a reactive `SecurityWebFilterChain`:

```java
@Configuration
@EnableWebFluxSecurity
public class SecurityConfig {

    @Value("${app.base-url}")
    private String baseUrl;

    @Bean
    public SecurityWebFilterChain springSecurityFilterChain(ServerHttpSecurity http) {
        return http
                .authorizeExchange(auth -> auth
                        .pathMatchers("/.well-known/**").permitAll()
                        .anyExchange().authenticated()
                )
                .oauth2ResourceServer(oauth2 -> oauth2
                        .jwt(Customizer.withDefaults())
                        .authenticationEntryPoint((exchange, ex) -> {
                            var response = exchange.getResponse();
                            response.setStatusCode(HttpStatus.UNAUTHORIZED);
                            response.getHeaders().set("WWW-Authenticate",
                                    "Bearer resource_metadata=\"" + baseUrl + "/.well-known/oauth-protected-resource\"");
                            return response.setComplete();
                        })
                )
                .csrf(ServerHttpSecurity.CsrfSpec::disable)
                .build();
    }
}
```

There are three things to notice:

1. **Everything except `/.well-known/**` requires a valid JWT.** That includes `/mcp`. The discovery endpoints have to stay public, because clients read them *before* they have a token.
2. **The custom entry point is what makes discovery work.** When a request has no token, the server answers `401` with a `WWW-Authenticate` header that points at the protected resource metadata. From that header, an MCP client works out where to log in without being configured by hand.
3. **CSRF is disabled.** MCP clients authenticate with a bearer token in a header, not with a cookie, so there is no browser session for an attacker to hijack.

On every authenticated request, Spring checks the JWT's RS256 signature against Keycloak's public keys. It also checks the `exp` claim (expiry) and the `iss` claim (issuer).

## Discovery: Telling Clients Where to Log In

The MCP spec expects the client to find the authorization server through two well-known documents:

- **`/.well-known/oauth-protected-resource`** ([RFC 9728](https://datatracker.ietf.org/doc/html/rfc9728)) says which authorization server protects this resource.
- **`/.well-known/oauth-authorization-server`** ([RFC 8414](https://datatracker.ietf.org/doc/html/rfc8414)) gives that authorization server's endpoints.

Keycloak publishes its metadata under `<issuer>/.well-known/openid-configuration`, not at the root path that RFC 8414 expects. So the MCP server serves both documents itself and fills in Keycloak's endpoints:

```java
@CrossOrigin(origins = "*")
@RestController
public class OAuthMetadataController {

    @Value("${app.base-url}")
    private String baseUrl;

    @Value("${keycloak.issuer-uri}")
    private String issuerUri;

    @GetMapping("/.well-known/oauth-protected-resource")
    public Map<String, Object> protectedResourceMetadata() {
        return Map.of(
                "resource", baseUrl,
                "authorization_servers", List.of(baseUrl)
        );
    }

    @GetMapping("/.well-known/oauth-authorization-server")
    public Map<String, Object> authorizationServerMetadata() {
        String oidcBase = issuerUri + "/protocol/openid-connect";
        return Map.of(
                "issuer", issuerUri,
                "authorization_endpoint", oidcBase + "/auth",
                "token_endpoint", oidcBase + "/token",
                "response_types_supported", List.of("code"),
                "grant_types_supported", List.of("authorization_code"),
                "code_challenge_methods_supported", List.of("S256")
        );
    }
}
```

The `@CrossOrigin` annotation is needed because MCP Inspector runs in the browser and fetches these documents from another origin.

## The Complete Flow

```
MCP Client                    MCP Server :8080                  Keycloak :8180
    |-- POST /mcp (no token) ------->|                                  |
    |<-- 401 WWW-Authenticate: Bearer resource_metadata=... ------------|
    |-- GET /.well-known/oauth-protected-resource -->|                  |
    |-- GET /.well-known/oauth-authorization-server ->|                 |
    |                                                                   |
    |-- open browser: /auth?client_id=...&code_challenge=... ---------->|
    |                      (user logs in as cto / tl)                   |
    |<-- redirect to local callback with ?code=... ---------------------|
    |-- POST /token (code + code_verifier) ---------------------------->|
    |<-- access_token (JWT) --------------------------------------------|
    |                                                                   |
    |-- POST /mcp  Authorization: Bearer <JWT> -->|                     |
    |                         (signature checked against Keycloak JWKS) |
    |<-- 200 MCP response --------------------------|                   |
```

Discovery and login happen only once. Every later request goes straight to the last step, until the token expires.

## Running the Secured Server

Make sure Docker is running, then start Keycloak and the server:

```bash
docker compose up -d     # Keycloak on :8180, realm imported on first start
./gradlew bootRun        # MCP server on :8080, endpoint /mcp
```

Spring Boot's Docker Compose support will also start Keycloak on its own if you skip the first command.

Check that the server is protected and that discovery works:

```bash
curl -i -X POST http://localhost:8080/mcp
# HTTP/1.1 401 Unauthorized
# WWW-Authenticate: Bearer resource_metadata="http://localhost:8080/.well-known/oauth-protected-resource"

curl http://localhost:8080/.well-known/oauth-authorization-server
```

### Connecting Claude Code

In Part 1, `claude mcp add` only needed a URL. Now Claude Code also needs to know how to log in. Keycloak is not set up for Dynamic Client Registration, so Claude Code has to use the `claude-code` client that already exists in the realm. It also has to listen on the port registered as that client's redirect URI. Declare the server in a `.mcp.json` file at the project root. Because the file is committed, everyone who clones the repository gets the same configuration:

```json
{
  "mcpServers": {
    "software-factory": {
      "type": "http",
      "url": "http://localhost:8080/mcp",
      "oauth": {
        "clientId": "claude-code",
        "callbackPort": 8765
      }
    }
  }
}
```

You can also create the same entry from the CLI:

```bash
claude mcp add --transport http software-factory http://localhost:8080/mcp \
  -s project --client-id claude-code --callback-port 8765
```

Then sign in:

1. Start Claude Code in the project folder and accept the `software-factory` server when it asks.
2. Run `/mcp`, select **software-factory** and choose **Authenticate**.
3. A browser opens on the Keycloak login page. Sign in as `cto` / `cto`.
4. Keycloak redirects to `http://localhost:8765/callback`. Claude Code exchanges the code for a token, and `/mcp` shows **connected**.

<!-- screenshot: Keycloak login page opened by Claude Code -->
<!-- screenshot: /mcp showing software-factory connected -->

Claude Code keeps the token in the operating system's credential store (the Keychain on macOS), never in the repository. When the token expires, Claude Code refreshes it or asks you to sign in again.

### Connecting MCP Inspector

Inspector needs the same information as Claude Code: which client to log in with.

```bash
npx @modelcontextprotocol/inspector
```

Choose the **Streamable HTTP** transport, enter `http://localhost:8080/mcp`, and set the OAuth client ID to `mcp-inspector`. Inspector runs the same discovery and PKCE flow as Claude Code. Once you are logged in, the Tools, Resources and Prompts tabs work exactly as they did in Part 1.

<!-- screenshot: MCP Inspector authentication settings with client ID mcp-inspector -->

---

## Testing the Secured Server

The integration tests run the real MCP client from the MCP Java SDK against the running application. A Keycloak instance started by Testcontainers handles authentication. The `@DynamicPropertySource` method points the resource server at that container instead of the Keycloak from Docker Compose:

```java
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@Testcontainers
class McpClientIntegrationTest {

    @Container
    static KeycloakContainer keycloak = new KeycloakContainer("quay.io/keycloak/keycloak:26.0.8")
            .withRealmImportFile("/keycloak/software-factory-realm.json");

    @DynamicPropertySource
    static void keycloakProperties(DynamicPropertyRegistry registry) {
        registry.add("spring.security.oauth2.resourceserver.jwt.jwk-set-uri",
                () -> keycloak.getAuthServerUrl() + "/realms/software-factory/protocol/openid-connect/certs");
    }
    // ...
}
```

A browser login isn't practical in a test. Instead, the test gets a token with the password grant on the `mcp-test-client` client, then attaches it as a default header on the MCP transport:

```java
private void connectAs(String username, String password) {
    String token = fetchBearerToken(username, password); // grant_type=password, client_id=mcp-test-client
    var transport = WebClientStreamableHttpTransport
            .builder(WebClient.builder()
                    .baseUrl("http://localhost:" + port)
                    .defaultHeader(HttpHeaders.AUTHORIZATION, "Bearer " + token))
            .build();
    mcpClient = McpClient.sync(transport)
            .clientInfo(new McpSchema.Implementation("test-client", "1.0.0"))
            .build();
    mcpClient.initialize();
}
```

With that in place, the tests cover both the security and the MCP surface:

```java
@Test
void connect_withoutToken_isRejected() {
    var transport = WebClientStreamableHttpTransport
            .builder(WebClient.builder().baseUrl("http://localhost:" + port))
            .build();
    var unauthClient = McpClient.sync(transport)
            .clientInfo(new McpSchema.Implementation("unauth-client", "1.0.0"))
            .build();
    assertThatThrownBy(unauthClient::initialize).isInstanceOf(Exception.class);
}

@Test
void listTools_returnsAllExpectedTools() {
    var names = mcpClient.listTools().tools().stream().map(McpSchema.Tool::name).toList();
    assertThat(names).containsExactlyInAnyOrder(
            "list_services", "get_service", "find_owner", "get_openapi");
}
```

Run the tests with `./gradlew test`. Docker has to be running for Testcontainers.

---

---

## The CTO in Action, Securely

Sign in as `cto` and ask the question from Part 1 again:

```
> A CVE was just published for Spring Boot 3.1. Which of our services are exposed,
  who owns them, what depends on them, and what should we do first?
```

From the user's side nothing has changed. Claude chains `list_services`, `find_owner` and the README resources, then writes the same briefing. The difference is underneath: every one of those calls now carries the CTO's JWT, and the server validates it on every request. An anonymous client gets a `401`.

<!-- screenshot: the same CVE briefing, produced over an authenticated connection -->

---

## What's Next

Authentication answers *who* is asking. The next steps are about *what* each user is allowed to see and do:

- **Role-based access:** the realm already gives `cto` and `tl` different roles. Map the Keycloak roles to Spring authorities and use them to restrict sensitive tools, or to filter results by team.
- **Audit logging:** the JWT says who asked. Log every tool call with the caller's identity so you can see which decisions were based on which data.
- **Write tools:** let the AI update ownership, mark a service as deprecated, or open a ticket in your issue tracker. These are good candidates for a stricter role check.
- **Production deployment:** serve the MCP server and Keycloak over HTTPS at public URLs. That is a prerequisite for adding the server as a remote connector in Claude Desktop or claude.ai.
