package com.othmane.sfmcp.config;

import com.othmane.sfmcp.mcp.tools.ContractTools;
import com.othmane.sfmcp.mcp.tools.OwnershipTools;
import com.othmane.sfmcp.mcp.tools.ServiceTools;
import org.springframework.ai.tool.ToolCallbackProvider;
import org.springframework.ai.tool.method.MethodToolCallbackProvider;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
public class McpConfig {

    @Bean
    public ToolCallbackProvider toolCallbackProvider(
            ServiceTools serviceTools,
            OwnershipTools ownershipTools,
            ContractTools contractTools
    ) {
        return MethodToolCallbackProvider.builder()
                .toolObjects(serviceTools, ownershipTools, contractTools)
                .build();
    }
}
