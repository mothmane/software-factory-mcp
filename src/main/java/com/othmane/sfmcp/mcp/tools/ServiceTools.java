package com.othmane.sfmcp.mcp.tools;

import com.othmane.sfmcp.catalog.service.Service;
import com.othmane.sfmcp.catalog.service.ServiceRepository;
import org.springframework.ai.tool.annotation.Tool;
import org.springframework.ai.tool.annotation.ToolParam;
import org.springframework.stereotype.Component;

import java.util.List;

@Component
public class ServiceTools {

    private final ServiceRepository serviceRepository;

    public ServiceTools(ServiceRepository serviceRepository) {
        this.serviceRepository = serviceRepository;
    }

    @Tool(description = """
            List all services in the catalogue.
            Optional filters:
            - stackName: technology name, e.g. 'Java', 'Spring Boot', 'Angular'.
            - stackVersion: technology version, e.g. '24', '3.4.0'. Only applied when stackName is also provided.
            - team: team name, e.g. 'commerce', 'platform'.
            - status: 'stable' or 'beta'.
            """)
    public List<Service> list_services(
            @ToolParam(description = "Filter by technology name, e.g. 'Java', 'Spring Boot', 'Angular', 'Node.js'. Leave null for no filter.", required = false) String stackName,
            @ToolParam(description = "Filter by technology version, e.g. '24', '3.4.0', '19'. Only used when stackName is provided. Leave null to match any version.", required = false) String stackVersion,
            @ToolParam(description = "Filter by team name, e.g. 'commerce', 'platform', 'identity'. Leave null for no filter.", required = false) String team,
            @ToolParam(description = "Filter by status: 'stable' or 'beta'. Leave null for no filter.", required = false) String status
    ) {
        return serviceRepository.findAll().stream()
                .filter(s -> stackName == null || matchesStack(s, stackName, stackVersion))
                .filter(s -> team      == null || s.team().equalsIgnoreCase(team))
                .filter(s -> status    == null || s.status().equalsIgnoreCase(status))
                .toList();
    }

    @Tool(description = "Get the full details of a service by its ID (id, name, owner, team, stack, version, status).")
    public Service get_service(
            @ToolParam(description = "The service ID, e.g. 'payment-service', 'order-service'.") String serviceId
    ) {
        return serviceRepository.findById(serviceId)
                .orElseThrow(() -> new IllegalArgumentException("Service not found: " + serviceId));
    }

    private boolean matchesStack(Service service, String name, String version) {
        return service.stack().stream().anyMatch(tech -> {
            if (!tech.name().equalsIgnoreCase(name)) return false;
            return version == null || tech.version().equalsIgnoreCase(version);
        });
    }
}
