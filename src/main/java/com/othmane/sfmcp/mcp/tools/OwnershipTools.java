package com.othmane.sfmcp.mcp.tools;

import com.othmane.sfmcp.catalog.ownership.Owner;
import com.othmane.sfmcp.catalog.service.Service;
import com.othmane.sfmcp.catalog.service.ServiceRepository;
import org.springframework.ai.mcp.annotation.McpTool;
import org.springframework.ai.mcp.annotation.McpToolParam;
import org.springframework.stereotype.Component;

import java.util.Optional;

@Component
public class OwnershipTools {

    private final ServiceRepository serviceRepository;

    public OwnershipTools(ServiceRepository serviceRepository) {
        this.serviceRepository = serviceRepository;
    }

    @McpTool(name = "find_owner",
            description = """
            Find the owner of a service by its ID or by an API path.
            - serviceId: e.g. 'payment-service'
            - apiPath: e.g. '/payments/v1/charges' — resolved by path prefix convention.
            Returns the responsible team and contact email.
            """,
            annotations = @McpTool.McpAnnotations(readOnlyHint = true, destructiveHint = false, idempotentHint = true, openWorldHint = false))
    public Owner find_owner(
            @McpToolParam(description = "A service ID (e.g. 'payment-service') or an API path (e.g. '/payments/v1/charges').") String serviceIdOrApiPath
    ) {
        Optional<Service> service = serviceIdOrApiPath.startsWith("/")
                ? serviceRepository.findByApiPath(serviceIdOrApiPath)
                : serviceRepository.findById(serviceIdOrApiPath);

        return service
                .map(s -> new Owner(s.id(), s.name(), s.team(), s.owner()))
                .orElseThrow(() -> new IllegalArgumentException("No owner found for: " + serviceIdOrApiPath));
    }
}
