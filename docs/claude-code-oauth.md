# Connecting Claude Code to the MCP server (OAuth2)

This guide explains how Claude Code connects to the Software Factory MCP server over Streamable HTTP and signs in with OAuth2 through Keycloak. The steps are the same for the Claude Code desktop app, the CLI and the IDE extensions, because they all read the same configuration.

For the protocol details (discovery endpoints, JWT validation), see [authentication-workflow.md](authentication-workflow.md).

---

## How it fits together

| Piece | Where | Role |
|---|---|---|
| `.mcp.json` | repo root (committed) | Tells Claude Code where the server is and which OAuth client to use |
| Software Factory MCP server | `http://localhost:8080/mcp` | Resource server: requires a valid Bearer JWT |
| Keycloak | `http://localhost:8180`, realm `software-factory` | Authorization server: login page, issues JWTs |
| Keycloak client `claude-code` | `src/test/resources/keycloak/software-factory-realm.json` | Public client, authorization code + PKCE (S256) |
| Local callback | `http://localhost:8765/callback` | Claude Code listens here to receive the authorization code |

```
Claude Code                       MCP server :8080                Keycloak :8180
    |-- POST /mcp (no token) ------->|                                  |
    |<-- 401 WWW-Authenticate: Bearer resource_metadata=... ------------|
    |-- GET /.well-known/oauth-protected-resource -->|                  |
    |-- GET /.well-known/oauth-authorization-server ->|                 |
    |                                                                   |
    |-- open browser: /auth?client_id=claude-code&code_challenge=... -->|
    |                      (user logs in as cto / tl)                   |
    |<-- redirect http://localhost:8765/callback?code=... --------------|
    |-- POST /token (code + code_verifier) ---------------------------->|
    |<-- access_token (JWT) --------------------------------------------|
    |                                                                   |
    |-- POST /mcp  Authorization: Bearer <JWT> -->|                     |
    |<-- 200 MCP response --------------------------|                   |
```

---

## 1. MCP server configuration (`.mcp.json`)

The server is defined at **project scope**, so everyone who clones the repo gets it:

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

| Field | Why it is needed |
|---|---|
| `type: "http"` | Streamable HTTP transport (`spring.ai.mcp.server.protocol=STREAMABLE`) |
| `oauth.clientId` | Keycloak does not support Dynamic Client Registration here, so Claude Code must use a client that already exists in the realm |
| `oauth.callbackPort` | Pins the local callback port so it matches the redirect URI registered in Keycloak. Without it, Claude Code picks a random port and Keycloak rejects the redirect |

To recreate the entry with the CLI:

```bash
claude mcp add --transport http software-factory http://localhost:8080/mcp \
  -s project --client-id claude-code --callback-port 8765
```

---

## 2. Keycloak client (`claude-code`)

Declared in `src/test/resources/keycloak/software-factory-realm.json`:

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

- **Public client:** Claude Code runs on the user's machine and cannot keep a secret, so PKCE takes the place of a client secret.
- **Redirect URIs** must match `callbackPort` in `.mcp.json` exactly.
- **PKCE S256 is enforced**, which matches `code_challenge_methods_supported` advertised by `OAuthMetadataController`.

> **Realm import caveat:** `docker-compose.yml` uses `KC_IMPORT_STRATEGY: IGNORE_EXISTING`, so changes to the realm file are **not** applied to an existing Keycloak container. After editing the realm JSON, recreate the container:
> ```bash
> docker compose down && docker compose up -d
> ```

---

## 3. Start the stack

```bash
docker compose up -d     # Keycloak on :8180 (realm imported on first start)
./gradlew bootRun        # MCP server on :8080
```

Spring Boot's Docker Compose support can also start Keycloak automatically when you run the app.

Check that discovery works:

```bash
curl -i http://localhost:8080/mcp -X POST          # expect 401 + WWW-Authenticate header
curl http://localhost:8080/.well-known/oauth-protected-resource
curl http://localhost:8080/.well-known/oauth-authorization-server
```

---

## 4. Connect from Claude Code

1. Open the project folder in Claude Code (desktop app, or `claude` in a terminal at the repo root).
2. **Approve the project server.** On first use Claude Code asks whether to trust the servers in `.mcp.json`. Accept `software-factory`. To approve it ahead of time, add this to `.claude/settings.local.json`:
   ```json
   { "enabledMcpjsonServers": ["software-factory"] }
   ```
3. Run `/mcp`, select **software-factory** and choose **Authenticate**.
4. A browser opens on the Keycloak login page. Sign in with a realm user:

   | Username | Password |
   |---|---|
   | `cto` | `cto` |
   | `tl` | `tl` |

5. Keycloak redirects to `http://localhost:8765/callback`, Claude Code exchanges the code for a token, and `/mcp` shows **connected**.

Tokens are stored in the OS credential store (the macOS Keychain), not in the repo. Claude Code refreshes or asks you to sign in again when the token expires. To sign out, use `/mcp` → **software-factory** → **Clear authentication**.

Check the connection from a terminal:

```bash
claude mcp get software-factory
# Scope: Project config (shared via .mcp.json)
# Status: ✔ Connected
```

---

## Troubleshooting

| Symptom | Likely cause / fix |
|---|---|
| `Pending approval` in `claude mcp get` | The project server has not been trusted yet. Start Claude Code in the repo and accept it, or use `enabledMcpjsonServers` |
| Keycloak shows *Invalid parameter: redirect_uri* | `callbackPort` does not match the client's `redirectUris`, or the realm was not re-imported (see the caveat above) |
| Keycloak shows *Client not found* | The `claude-code` client is missing from the running realm. Recreate the Keycloak container |
| Browser callback fails / port in use | Something else is listening on `8765`. Free the port, or change it in both `.mcp.json` and the realm |
| `401` after a successful login | The token `iss` does not match `keycloak.issuer-uri`, for example `127.0.0.1` vs `localhost`. Use `localhost` everywhere |
| `Failed to connect` | The MCP server is not running on `:8080` |

---

## Claude Code vs. Claude Desktop (chat app)

This setup is for **Claude Code**: it runs on your machine, so it can reach `localhost` and use a pre-registered client ID. The Claude Desktop chat app and claude.ai add remote MCP servers as *connectors*, and those generally need a publicly reachable HTTPS URL. A `localhost` server with this Keycloak setup is not meant for that path.
