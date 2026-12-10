package com.othmane.sfmcp.config;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.web.bind.annotation.CrossOrigin;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Map;

/**
 * Exposes RFC 8414 OAuth 2.0 discovery metadata for MCP clients (e.g. Inspector).
 *
 * Keycloak serves its metadata at <issuer>/.well-known/openid-configuration, but RFC 8414
 * requires the AS metadata at /.well-known/oauth-authorization-server (no issuer path prefix).
 * We proxy the metadata here so clients can discover Keycloak's endpoints via standard RFC 8414.
 *
 * Flow:
 *   1. Client hits /mcp → 401 + WWW-Authenticate: Bearer resource_metadata=".../.well-known/oauth-protected-resource"
 *   2. Client fetches /.well-known/oauth-protected-resource → authorization_servers: [this server]
 *   3. Client fetches /.well-known/oauth-authorization-server → Keycloak auth/token endpoints
 *   4. PKCE authorization code flow with Keycloak → token → authenticated
 */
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
