package com.othmane.sfmcp.mcp.resources;

import com.othmane.sfmcp.catalog.readme.ReadmeRepository;
import org.springframework.ai.mcp.annotation.McpResource;
import org.springframework.stereotype.Component;

@Component
public class ReadmeResource {

    private final ReadmeRepository readmeRepository;

    public ReadmeResource(ReadmeRepository readmeRepository) {
        this.readmeRepository = readmeRepository;
    }

    @McpResource(
            uri = "service://{id}/readme",
            name = "Service README",
            description = "README documentation for a service: responsibilities, endpoints, dependencies and on-call contact.",
            mimeType = "text/markdown"
    )
    public String readme(String id) {
        return readmeRepository.findByServiceId(id)
                .map(readme -> readme.content())
                .orElseThrow(() -> new IllegalArgumentException("No README found for service: " + id));
    }
}
