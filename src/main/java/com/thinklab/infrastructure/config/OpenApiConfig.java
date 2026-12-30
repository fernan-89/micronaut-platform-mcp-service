package com.thinklab.infrastructure.config;

import io.swagger.v3.oas.annotations.OpenAPIDefinition;
import io.swagger.v3.oas.annotations.info.Info;

/** The head of the OpenAPI document. It has no route to describe: the endpoint is the one of the protocol, and a client asks it for the tools. */
@OpenAPIDefinition(info = @Info(
        title = "ThinkLab Platform MCP",
        version = "v1",
        description = "Lets an AI assistant ask the registries, for reading only, at /platform-mcp/v1/mcp (Model Context Protocol, tools/list says what it can ask). An error before the protocol is an RFC 7807 problem document."))
public final class OpenApiConfig {

    private OpenApiConfig() {
    }
}
