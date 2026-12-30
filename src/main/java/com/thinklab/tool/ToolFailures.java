package com.thinklab.tool;

import com.thinklab.kit.domain.BusinessException;
import io.micronaut.context.annotation.Factory;
import io.micronaut.core.annotation.Order;
import io.micronaut.core.order.Ordered;
import io.micronaut.mcp.server.exceptions.McpErrorExceptionMapper;
import io.modelcontextprotocol.spec.McpError;
import io.modelcontextprotocol.spec.McpSchema;
import jakarta.inject.Singleton;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.function.Function;

import java.util.UUID;

/** What an assistant is told when a tool refuses. Without this it gets an error with no words, and cannot correct what it asked. */
@Factory
class ToolFailures {

    private static final Logger log = LoggerFactory.getLogger(ToolFailures.class);

    /** An argument the tool does not take. The words are its own: nothing the caller sent is repeated. */
    static final class RefusedArgumentException extends RuntimeException {

        RefusedArgumentException(String message) {
            super(message);
        }

        /** The id an argument holds, or the refusal that says what it should be. */
        static UUID idOf(String what, String value) {
            try {
                return UUID.fromString(value.strip());
            } catch (IllegalArgumentException e) {
                throw new RefusedArgumentException("The id of the " + what + " must be a UUID, as search returns it.");
            }
        }
    }

    @Singleton
    McpErrorExceptionMapper<RefusedArgumentException> refusedArgument() {
        return new Mapper<>(RefusedArgumentException.class, refused -> saying(McpSchema.ErrorCodes.INVALID_PARAMS, refused.getMessage()));
    }

    @Singleton
    McpErrorExceptionMapper<BusinessException> businessRule() {
        return new Mapper<>(BusinessException.class, refused -> saying(McpSchema.ErrorCodes.INVALID_REQUEST, refused.getMessage()));
    }

    /** Anything else is a mistake of this service. The assistant is told that it is not in what was asked, and the log has what it was. */
    @Singleton
    @Order(Ordered.LOWEST_PRECEDENCE)
    McpErrorExceptionMapper<RuntimeException> unexpected() {
        return new Mapper<>(RuntimeException.class, failure -> {
            log.error("[ACTION: MCP_QUERY] - A tool failed in a way it should not.", failure);
            return saying(McpSchema.ErrorCodes.INTERNAL_ERROR, "Something failed inside the server, and not in what was asked.");
        });
    }

    private static McpError saying(int code, String words) {
        return McpError.builder(code).message(words).build();
    }

    private record Mapper<T extends Throwable>(Class<T> type, Function<T, McpError> said) implements McpErrorExceptionMapper<T> {

        @Override
        public boolean canMap(Class<? extends Throwable> thrown) {
            return type.isAssignableFrom(thrown);
        }

        @Override
        public McpError map(T failure) {
            return said.apply(failure);
        }
    }
}
