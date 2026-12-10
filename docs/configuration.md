# Configuration

## application.properties

```properties
spring.application.name=software-factory-mcp

# MCP Server - Streamable HTTP transport
spring.ai.mcp.server.transport-mode=http
spring.ai.mcp.server.protocol=STREAMABLE

# OAuth2 Resource Server
# jwk-set-uri (not issuer-uri) avoids startup-time discovery calls while Keycloak warms up
app.base-url=http://localhost:8080
keycloak.issuer-uri=http://localhost:8180/realms/software-factory
spring.security.oauth2.resourceserver.jwt.jwk-set-uri=${keycloak.issuer-uri}/protocol/openid-connect/certs
```

### Properties reference

| Property | Default | Description |
|---|---|---|
| `app.base-url` | `http://localhost:8080` | Public base URL of this server. Used in `WWW-Authenticate` headers and OAuth discovery responses |
| `keycloak.issuer-uri` | `http://localhost:8180/realms/software-factory` | Keycloak realm issuer URI. Used to build OIDC endpoints in `OAuthMetadataController` |
| `spring.security.oauth2.resourceserver.jwt.jwk-set-uri` | derived from `keycloak.issuer-uri` | JWKS endpoint for JWT signature validation. Fetched lazily (not at startup) |
| `spring.ai.mcp.server.transport-mode` | `http` | MCP transport. `http` = Streamable HTTP |
| `spring.ai.mcp.server.protocol` | `STREAMABLE` | MCP protocol variant |

### Why `jwk-set-uri` instead of `issuer-uri`

`spring.security.oauth2.resourceserver.jwt.issuer-uri` triggers an OIDC discovery HTTP call at startup. If Keycloak hasn't finished starting (common with Docker Compose), the app fails to boot. `jwk-set-uri` skips that — the JWKS is fetched lazily on the first incoming token, by which time Keycloak is ready.

---

## Docker Compose

`docker-compose.yml` starts Keycloak with the `software-factory` realm pre-imported.

```
Keycloak
  image : quay.io/keycloak/keycloak:26.0.8
  port  : 8180
  mode  : start-dev
  import: src/test/resources/keycloak/software-factory-realm.json
```

Spring Boot's `spring-boot-docker-compose` dependency detects `docker-compose.yml` at startup and brings Keycloak up automatically in development.

---

## Keycloak realm

File: `src/test/resources/keycloak/software-factory-realm.json`

### Realm roles

| Role | Assigned to |
|---|---|
| `cto` | `cto` user |
| `tl` | `tl` user |

### Clients

| Client ID | Type | Flow | Redirect URIs |
|---|---|---|---|
| `mcp-inspector` | Public | Authorization code + PKCE | `http://localhost:6274/oauth/callback` |
| `mcp-test-client` | Public | Resource owner password grant only | — |
| `claude-code` | Public | Authorization code + PKCE (S256 enforced) | `http://localhost:8765/callback` (see [claude-code-oauth.md](claude-code-oauth.md)) |

### Users

| Username | Password | Email | Role |
|---|---|---|---|
| `cto` | `cto` | cto@software-factory.local | `cto` |
| `tl` | `tl` | tl@software-factory.local | `tl` |
