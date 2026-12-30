package com.thinklab.access;

import com.thinklab.domain.exception.AccessKeyRejectedException;
import com.thinklab.kit.security.AuthenticatedPrincipal;
import io.micronaut.mcp.server.context.MicronautMcpTransportContext;
import io.modelcontextprotocol.common.McpTransportContext;

import java.security.Principal;

/** Whose key it is, and the token that reads the registries as that person. {@link AccessKeyFilter} leaves it in the request, where a tool finds it. */
public record Caller(AuthenticatedPrincipal identity, String token) implements Principal {

    /** The owner of the key a tool was called with. Nothing reaches a tool without one. */
    public static Caller of(McpTransportContext context) {
        if (context instanceof MicronautMcpTransportContext request && request.principal() instanceof Caller caller) {
            return caller;
        }
        throw new AccessKeyRejectedException();
    }

    @Override
    public String getName() {
        return identity.subject();
    }

    /** A record prints its fields, and the token must never reach a log. */
    @Override
    public String toString() {
        return "Caller[identity=" + identity + ", token=***]";
    }
}
