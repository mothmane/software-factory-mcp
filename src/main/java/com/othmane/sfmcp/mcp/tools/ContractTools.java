package com.othmane.sfmcp.mcp.tools;

import com.othmane.sfmcp.catalog.contract.OpenApiRepository;
import com.othmane.sfmcp.catalog.contract.OpenApiSpec;
import org.springframework.ai.tool.annotation.Tool;
import org.springframework.ai.tool.annotation.ToolParam;
import org.springframework.stereotype.Component;

@Component
public class ContractTools {

    private final OpenApiRepository openApiRepository;

    public ContractTools(OpenApiRepository openApiRepository) {
        this.openApiRepository = openApiRepository;
    }

    @Tool(description = "Get the OpenAPI contract (YAML) for a service. Returns the spec for the current version if no version is specified.")
    public OpenApiSpec get_openapi(
            @ToolParam(description = "The service ID, e.g. 'payment-service', 'order-service'.") String serviceId,
            @ToolParam(description = "The API version to retrieve, e.g. '2.3.1'. Leave null to get the current version.", required = false) String version
    ) {
        return openApiRepository.findByServiceId(serviceId)
                .filter(spec -> version == null || spec.version().equals(version))
                .orElseThrow(() -> new IllegalArgumentException(
                        version == null
                                ? "No OpenAPI spec found for service: " + serviceId
                                : "No OpenAPI spec found for service: " + serviceId + " version: " + version
                ));
    }
}
