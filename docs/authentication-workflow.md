# Authentication workflow

## Overview

This server implements the [MCP Authorization spec (2026-07-28)](https://modelcontextprotocol.io/specification/2026-07-28/basic/authorization) on top of OAuth 2.0 / PKCE. It acts as an **OAuth 2.0 Resource Server** — it validates JWTs but never issues them. Token issuance is handled entirely by **Keycloak**.

Three actors are involved:

| Actor | Role |
|---|---|
| **MCP Client** (Claude Code, Inspector, …) | Initiates requests, drives the OAuth flow |
| **Software Factory MCP Server** (this app, port 8080) | Protects `/mcp`, exposes discovery metadata |
| **Keycloak** (port 8180, realm `software-factory`) | Issues and signs JWT access tokens |

---

## Authentication flow

```
MCP Client                MCP Server :8080              Keycloak :8180
    |                           |                            |
    |--- POST /mcp ------------>|                            |
    |<-- 401 WWW-Authenticate --|                            |
    |    Bearer resource_metadata=                           |
    |    http://localhost:8080/.well-known/oauth-protected-resource
    |                           |                            |
    |-- GET /.well-known/oauth-protected-resource --------->|
    |<-- { authorization_servers: ["http://localhost:8080"] }-|
    |                           |                            |
    |-- GET /.well-known/oauth-authorization-server -------->|
    |<-- { authorization_endpoint, token_endpoint, ... } ----|
    |                           |                            |
    |--- Authorization Code + PKCE (code_challenge S256) --->|
    |<-- redirect with code ----------------------------------| (Keycloak login page)
    |                           |                            |
    |--- POST /token (code + code_verifier) ---------------->|
    |<-- { access_token (JWT), ... } ------------------------|
    |                           |                            |
    |--- POST /mcp (Bearer <JWT>) -->|                       |
    |                           |-- validate JWT via JWKS -->|
    |                           |<-- valid -----------------|
    |<-- 200 MCP response ------|                            |
```

> Steps 2–6 (discovery + PKCE flow) only happen once. Subsequent requests skip straight to step 7 until the token expires.

---

## Component roles

### SecurityConfig

Configures the WebFlux security chain:

- Permits `/.well-known/**` without authentication
- Requires authentication for all other paths
- Sets up JWT validation against Keycloak's JWKS endpoint
- Returns `401` with the `WWW-Authenticate: Bearer resource_metadata=...` header on unauthenticated requests — this header is what tells MCP clients where to start the discovery flow

### OAuthMetadataController

Exposes two discovery endpoints required by the MCP spec:

- **`GET /.well-known/oauth-protected-resource`** (RFC 9728) — tells clients which authorization server to use
- **`GET /.well-known/oauth-authorization-server`** (RFC 8414) — tells clients where Keycloak's `authorization_endpoint` and `token_endpoint` are

Keycloak cannot serve the RFC 8414 endpoint directly because its metadata lives at `<issuer>/.well-known/openid-configuration`, not at the root-level `/.well-known/oauth-authorization-server` path that RFC 8414 requires. This controller bridges that gap.

### Keycloak

- Realm: `software-factory`
- Users: `cto` / `tl` (password = username)
- Clients:
  - `mcp-inspector` — public client, authorization code + PKCE (`standardFlowEnabled: true`)
  - `mcp-test-client` — public client, resource owner password grant only (`directAccessGrantsEnabled: true`, no standard flow)
  - `claude-code` — public client, authorization code + PKCE S256, redirect `http://localhost:8765/callback` (see [claude-code-oauth.md](claude-code-oauth.md))
- Signs JWTs with RS256; public keys exposed at `/realms/software-factory/protocol/openid-connect/certs`

---

## Key endpoints

| Endpoint | Server | Auth required | Purpose |
|---|---|---|---|
| `POST /mcp` | MCP Server :8080 | Yes (Bearer JWT) | MCP tool calls |
| `GET /.well-known/oauth-protected-resource` | MCP Server :8080 | No | RFC 9728 — resource metadata |
| `GET /.well-known/oauth-authorization-server` | MCP Server :8080 | No | RFC 8414 — AS metadata (proxied from Keycloak) |
| `GET /realms/software-factory/protocol/openid-connect/auth` | Keycloak :8180 | No | Authorization endpoint (PKCE redirect) |
| `POST /realms/software-factory/protocol/openid-connect/token` | Keycloak :8180 | No | Token endpoint (exchange code for JWT) |
| `GET /realms/software-factory/protocol/openid-connect/certs` | Keycloak :8180 | No | JWKS — public keys for JWT validation |

---

## Token validation

When the MCP server receives a request with a `Bearer` token it:

1. **Fetches the JWKS** from `http://localhost:8180/realms/software-factory/protocol/openid-connect/certs` (cached after first fetch, refreshed on unknown `kid`)
2. **Verifies the signature** — Keycloak signs tokens with RS256; the public key is in the JWKS
3. **Checks standard claims** — `exp` (not expired), `iat`, `iss` must match `http://localhost:8180/realms/software-factory`
4. **Rejects** with `401` if any check fails

### Why `jwk-set-uri` instead of `issuer-uri`

`issuer-uri` triggers an OIDC discovery call at startup (`<issuer>/.well-known/openid-configuration`). If Keycloak hasn't finished starting yet (common with Docker Compose), the app fails to boot. Using `jwk-set-uri` skips that startup call — the JWKS is only fetched lazily on the first token validation request, by which time Keycloak is ready.

### Configured users (Keycloak realm `software-factory`)

| Username | Password | Role |
|---|---|---|
| `cto` | `cto` | CTO |
| `tl` | `tl` | Tech Lead |
