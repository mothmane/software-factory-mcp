package com.othmane.sfmcp;

import dasniko.testcontainers.keycloak.KeycloakContainer;
import io.modelcontextprotocol.client.McpClient;
import io.modelcontextprotocol.client.McpSyncClient;
import io.modelcontextprotocol.spec.McpSchema;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.ai.mcp.client.webflux.transport.WebClientStreamableHttpTransport;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.TestPropertySource;
import org.springframework.util.LinkedMultiValueMap;
import org.springframework.util.MultiValueMap;
import org.springframework.web.reactive.function.BodyInserters;
import org.springframework.web.reactive.function.client.WebClient;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@Testcontainers
@TestPropertySource(properties = "spring.ai.anthropic.api-key=test-dummy")
class McpClientIntegrationTest {

    @Container
    static KeycloakContainer keycloak = new KeycloakContainer("quay.io/keycloak/keycloak:26.0.8")
            .withRealmImportFile("/keycloak/software-factory-realm.json");

    private static String keycloakBaseUrl;

    @LocalServerPort
    private int port;

    private McpSyncClient mcpClient;

    // ── Keycloak dynamic config ───────────────────────────────────────────────

    @DynamicPropertySource
    static void keycloakProperties(DynamicPropertyRegistry registry) {
        registry.add(
                "spring.security.oauth2.resourceserver.jwt.jwk-set-uri",
                () -> keycloak.getAuthServerUrl() + "/realms/software-factory/protocol/openid-connect/certs"
        );
    }

    @BeforeAll
    static void setKeycloakBaseUrl() {
        keycloakBaseUrl = keycloak.getAuthServerUrl();
    }

    // ── MCP lifecycle ────────────────────────────────────────────────────────

    @BeforeEach
    void connect() {
        connectAs("cto", "cto");
    }

    @AfterEach
    void disconnect() {
        if (mcpClient != null) {
            mcpClient.close();
        }
    }

    // ── Authentication ────────────────────────────────────────────────────────

    @Test
    void connect_withoutToken_isRejected() {
        var transport = WebClientStreamableHttpTransport
                .builder(WebClient.builder().baseUrl("http://localhost:" + port))
                .build();
        var unauthClient = McpClient.sync(transport)
                .clientInfo(new McpSchema.Implementation("unauth-client", "1.0.0"))
                .build();
        try {
            assertThatThrownBy(unauthClient::initialize).isInstanceOf(Exception.class);
        } finally {
            unauthClient.close();
        }
    }

    @Test
    void connect_asTlUser_canListTools() {
        connectAs("tl", "tl");
        assertThat(mcpClient.listTools().tools()).isNotEmpty();
    }

    // ── Tools ─────────────────────────────────────────────────────────────────

    @Test
    void listTools_returnsAllExpectedTools() {
        var names = mcpClient.listTools().tools().stream().map(McpSchema.Tool::name).toList();
        assertThat(names).containsExactlyInAnyOrder(
                "list_services", "get_service", "find_owner", "get_openapi"
        );
    }

    @Test
    void callTool_listServices_noFilters_returnsAllServices() {
        var result = mcpClient.callTool(new McpSchema.CallToolRequest("list_services", Map.of()));
        assertThat(result.isError()).isFalse();
        assertThat(extractText(result.content())).contains("payment-service");
    }

    @Test
    void callTool_listServices_filterByTeam_returnsSubset() {
        var result = mcpClient.callTool(new McpSchema.CallToolRequest("list_services", Map.of("team", "payments")));
        assertThat(result.isError()).isFalse();
        String text = extractText(result.content());
        assertThat(text).contains("payment-service");
        assertThat(text).doesNotContain("order-service");
    }

    @Test
    void callTool_listServices_filterByStatus_returnsBetaOnly() {
        var result = mcpClient.callTool(new McpSchema.CallToolRequest("list_services", Map.of("status", "beta")));
        assertThat(result.isError()).isFalse();
        String text = extractText(result.content());
        assertThat(text).contains("analytics-service");
        assertThat(text).doesNotContain("payment-service");
    }

    @Test
    void callTool_getService_knownId_returnsServiceDetails() {
        var result = mcpClient.callTool(new McpSchema.CallToolRequest("get_service", Map.of("serviceId", "payment-service")));
        assertThat(result.isError()).isFalse();
        assertThat(extractText(result.content())).contains("payment-service");
    }

    @Test
    void callTool_getService_unknownId_returnsError() {
        var result = mcpClient.callTool(new McpSchema.CallToolRequest("get_service", Map.of("serviceId", "ghost-service")));
        assertThat(result.isError()).isTrue();
    }

    @Test
    void callTool_findOwner_byServiceId_returnsOwner() {
        var result = mcpClient.callTool(new McpSchema.CallToolRequest("find_owner", Map.of("serviceIdOrApiPath", "payment-service")));
        assertThat(result.isError()).isFalse();
    }

    @Test
    void callTool_getOpenApi_serviceWithSpec_returnsYaml() {
        var result = mcpClient.callTool(new McpSchema.CallToolRequest("get_openapi", Map.of("serviceId", "payment-service")));
        assertThat(result.isError()).isFalse();
        assertThat(extractText(result.content())).contains("openapi");
    }

    @Test
    void callTool_getOpenApi_serviceWithoutSpec_returnsError() {
        var result = mcpClient.callTool(new McpSchema.CallToolRequest("get_openapi", Map.of("serviceId", "analytics-service")));
        assertThat(result.isError()).isTrue();
    }

    // ── Resources ────────────────────────────────────────────────────────────

    @Test
    void listResourceTemplates_returnsReadmeTemplate() {
        var uris = mcpClient.listResourceTemplates().resourceTemplates().stream()
                .map(McpSchema.ResourceTemplate::uriTemplate).toList();
        assertThat(uris).anyMatch(u -> u.contains("service://") && u.contains("readme"));
    }

    @Test
    void readResource_knownService_returnsMarkdown() {
        var result = mcpClient.readResource(new McpSchema.ReadResourceRequest("service://payment-service/readme"));
        assertThat(result.contents()).isNotEmpty();
        var content = (McpSchema.TextResourceContents) result.contents().get(0);
        assertThat(content.text()).isNotBlank();
        assertThat(content.mimeType()).isEqualTo("text/markdown");
    }

    @Test
    void readResource_unknownService_returnsError() {
        assertThatThrownBy(() -> mcpClient.readResource(new McpSchema.ReadResourceRequest("service://ghost-service/readme")))
                .isInstanceOf(Exception.class);
    }

    // ── Prompts ───────────────────────────────────────────────────────────────

    @Test
    void listPrompts_returnsFourPrompts() {
        var names = mcpClient.listPrompts().prompts().stream().map(McpSchema.Prompt::name).toList();
        assertThat(names).containsExactlyInAnyOrder(
                "service-overview", "migration-plan", "onboarding", "impact-analysis"
        );
    }

    @Test
    void getPrompt_serviceOverview_returnsUserMessage() {
        var result = mcpClient.getPrompt(new McpSchema.GetPromptRequest("service-overview", Map.of("serviceId", "payment-service")));
        assertThat(result.messages()).hasSize(1);
        assertThat(result.messages().get(0).role()).isEqualTo(McpSchema.Role.USER);
        assertThat(((McpSchema.TextContent) result.messages().get(0).content()).text()).contains("payment-service");
    }

    @Test
    void getPrompt_migrationPlan_returnsUserMessage() {
        var result = mcpClient.getPrompt(new McpSchema.GetPromptRequest("migration-plan",
                Map.of("stackName", "Spring Boot", "targetVersion", "4.0.0")));
        assertThat(result.messages()).hasSize(1);
        assertThat(((McpSchema.TextContent) result.messages().get(0).content()).text()).contains("Spring Boot");
    }

    @Test
    void getPrompt_onboarding_returnsUserMessage() {
        var result = mcpClient.getPrompt(new McpSchema.GetPromptRequest("onboarding", Map.of()));
        assertThat(result.messages()).hasSize(1);
        assertThat(((McpSchema.TextContent) result.messages().get(0).content()).text()).isNotBlank();
    }

    @Test
    void getPrompt_impactAnalysis_returnsUserMessage() {
        var result = mcpClient.getPrompt(new McpSchema.GetPromptRequest("impact-analysis", Map.of("serviceId", "payment-service")));
        assertThat(result.messages()).hasSize(1);
    }

    // ── Helpers ───────────────────────────────────────────────────────────────

    private void connectAs(String username, String password) {
        if (mcpClient != null) {
            mcpClient.close();
        }
        String token = fetchBearerToken(username, password);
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

    private String fetchBearerToken(String username, String password) {
        MultiValueMap<String, String> form = new LinkedMultiValueMap<>();
        form.add("grant_type", "password");
        form.add("client_id", "mcp-test-client");
        form.add("username", username);
        form.add("password", password);

        @SuppressWarnings("unchecked")
        Map<String, Object> body = (Map<String, Object>) WebClient
                .create(keycloakBaseUrl + "/realms/software-factory/protocol/openid-connect/token")
                .post()
                .contentType(MediaType.APPLICATION_FORM_URLENCODED)
                .body(BodyInserters.fromFormData(form))
                .retrieve()
                .bodyToMono(Map.class)
                .block();

        assertThat(body).as("token response").isNotNull().containsKey("access_token");
        return (String) body.get("access_token");
    }

    private String extractText(List<McpSchema.Content> contents) {
        return contents.stream()
                .filter(c -> c instanceof McpSchema.TextContent)
                .map(c -> ((McpSchema.TextContent) c).text())
                .findFirst()
                .orElse("");
    }
}
