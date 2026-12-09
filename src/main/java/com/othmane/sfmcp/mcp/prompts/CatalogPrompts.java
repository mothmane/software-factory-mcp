package com.othmane.sfmcp.mcp.prompts;

import com.othmane.sfmcp.catalog.contract.OpenApiRepository;
import com.othmane.sfmcp.catalog.readme.ReadmeRepository;
import com.othmane.sfmcp.catalog.service.Service;
import com.othmane.sfmcp.catalog.service.ServiceRepository;
import io.modelcontextprotocol.spec.McpSchema;
import org.springframework.ai.mcp.annotation.McpArg;
import org.springframework.ai.mcp.annotation.McpPrompt;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.stream.Collectors;

@Component
public class CatalogPrompts {

    private final ServiceRepository serviceRepository;
    private final OpenApiRepository openApiRepository;
    private final ReadmeRepository readmeRepository;

    public CatalogPrompts(ServiceRepository serviceRepository,
                          OpenApiRepository openApiRepository,
                          ReadmeRepository readmeRepository) {
        this.serviceRepository = serviceRepository;
        this.openApiRepository = openApiRepository;
        this.readmeRepository = readmeRepository;
    }

    @McpPrompt(name = "service-overview",
            description = "Full picture of a service: owner, tech stack, API surface, dependencies, and on-call contact.")
    public McpSchema.GetPromptResult serviceOverview(
            @McpArg(name = "serviceId", description = "The service ID, e.g. 'payment-service'", required = true)
            String serviceId) {

        Service service = serviceRepository.findById(serviceId)
                .orElseThrow(() -> new IllegalArgumentException("Service not found: " + serviceId));

        String stack = service.stack().stream()
                .map(t -> t.name() + " " + t.version())
                .collect(Collectors.joining(", "));

        String openApi = openApiRepository.findByServiceId(serviceId)
                .map(spec -> spec.content())
                .orElse("No OpenAPI spec available for this service.");

        String readme = readmeRepository.findByServiceId(serviceId)
                .map(r -> r.content())
                .orElse("No README available for this service.");

        String prompt = """
                Provide a comprehensive overview of the following service.

                ## Service Metadata
                - ID: %s
                - Name: %s
                - Owner: %s
                - Team: %s
                - Version: %s
                - Status: %s
                - Stack: %s

                ## OpenAPI Specification
                %s

                ## README
                %s

                Summarize: who owns it, what it does, what APIs it exposes, its dependencies, and on-call contact.
                """.formatted(service.id(), service.name(), service.owner(), service.team(),
                service.version(), service.status(), stack, openApi, readme);

        return new McpSchema.GetPromptResult("Overview of " + service.name(),
                List.of(new McpSchema.PromptMessage(McpSchema.Role.USER, new McpSchema.TextContent(prompt))));
    }

    @McpPrompt(name = "migration-plan",
            description = "List all services on a given stack and draft a migration plan to reach the target version.")
    public McpSchema.GetPromptResult migrationPlan(
            @McpArg(name = "stackName", description = "Technology name, e.g. 'Spring Boot'", required = true)
            String stackName,
            @McpArg(name = "targetVersion", description = "Target version to migrate to, e.g. '4.0.0'", required = true)
            String targetVersion) {

        String serviceList = serviceRepository.findAll().stream()
                .filter(s -> s.stack().stream().anyMatch(t -> t.name().equalsIgnoreCase(stackName)))
                .map(s -> {
                    String current = s.stack().stream()
                            .filter(t -> t.name().equalsIgnoreCase(stackName))
                            .map(t -> t.version())
                            .findFirst().orElse("unknown");
                    return "- %s (team: %s, owner: %s, current: %s %s)".formatted(
                            s.name(), s.team(), s.owner(), stackName, current);
                })
                .collect(Collectors.joining("\n"));

        String prompt = """
                Draft a migration plan for all services that need to upgrade to %s %s.

                ## Services currently using %s
                %s

                Group them by team, suggest a migration order considering inter-service dependencies, \
                and outline the key steps and risks for the upgrade.
                """.formatted(stackName, targetVersion, stackName, serviceList);

        return new McpSchema.GetPromptResult("Migration plan for " + stackName + " → " + targetVersion,
                List.of(new McpSchema.PromptMessage(McpSchema.Role.USER, new McpSchema.TextContent(prompt))));
    }

    @McpPrompt(name = "onboarding",
            description = "Platform map for new engineers: all services, teams, stacks, and how they connect.")
    public McpSchema.GetPromptResult onboarding() {

        List<Service> services = serviceRepository.findAll();

        String serviceList = services.stream()
                .map(s -> {
                    String stack = s.stack().stream()
                            .map(t -> t.name() + " " + t.version())
                            .collect(Collectors.joining(", "));
                    return "- **%s** | team: %s | owner: %s | stack: %s | status: %s"
                            .formatted(s.name(), s.team(), s.owner(), stack, s.status());
                })
                .collect(Collectors.joining("\n"));

        String readmes = services.stream()
                .flatMap(s -> readmeRepository.findByServiceId(s.id()).stream())
                .map(r -> "### %s\n%s".formatted(r.serviceId(), r.content()))
                .collect(Collectors.joining("\n\n"));

        String prompt = """
                I'm a new engineer joining the platform. Give me a friendly, structured onboarding overview.

                ## All Services
                %s

                ## Service Details (READMEs)
                %s

                Explain: what each team owns, how the services connect, the main data and event flows, \
                and the top 3 things a newcomer should understand first.

                ## Progression Path
                Finally, suggest a recommended exploration order for a newcomer. Number each service (1 to N) \
                based on: leaf services with no inbound dependencies first, then services that depend on those, \
                ending with the entry points (gateway, frontend). For each step include: service name, \
                why to explore it at this stage, and one concrete first task (e.g. read the README, \
                run the service locally, call an endpoint).
                """.formatted(serviceList, readmes);

        return new McpSchema.GetPromptResult("Platform onboarding guide",
                List.of(new McpSchema.PromptMessage(McpSchema.Role.USER, new McpSchema.TextContent(prompt))));
    }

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
}
