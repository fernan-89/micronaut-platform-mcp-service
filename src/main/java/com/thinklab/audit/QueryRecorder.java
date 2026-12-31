package com.thinklab.audit;

import com.thinklab.access.Caller;
import com.thinklab.kit.security.ServiceTokenProvider;
import io.micrometer.core.instrument.MeterRegistry;
import io.micronaut.context.BeanProvider;
import io.micronaut.context.annotation.Value;
import io.micronaut.core.annotation.Nullable;
import io.micronaut.http.HttpRequest;
import io.micronaut.http.client.HttpClient;
import io.micronaut.http.client.annotation.Client;
import io.micronaut.serde.annotation.Serdeable;
import jakarta.inject.Singleton;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import reactor.core.publisher.Mono;

import java.util.function.Supplier;

/**
 * Records every query of an assistant: whose key it came with, which tool it was and, when the tool is about one thing, the id of that
 * thing. What somebody typed in a search is never recorded, here or in the log (ADR-001).
 *
 * <p>It goes to the log of this service always, and to the compliance ledger where the edition has one. The answer waits for the ledger,
 * so the entries of a person are in the order of the questions; a ledger that fails takes nothing from the person, and is counted
 * ({@code mcp.audit.dropped}), as at the gateway (its ADR-023).
 */
@Singleton
public class QueryRecorder {

    private static final Logger log = LoggerFactory.getLogger(QueryRecorder.class);
    private static final String LEDGER_INITIATE = "/compliance-audit-ledger/v1/initiate";
    private static final String SOURCE = "platform-mcp";

    @Serdeable
    record Entry(String source, String actor, String action, String resourceType, @Nullable String resourceId, String detail) {
    }

    private final HttpClient ledger;
    private final BeanProvider<ServiceTokenProvider> serviceToken;
    private final MeterRegistry meters;
    private final boolean enabled;

    public QueryRecorder(@Client("mcp-audit") HttpClient ledger, BeanProvider<ServiceTokenProvider> serviceToken, MeterRegistry meters, @Value("${mcp.audit.enabled}") boolean enabled) {
        this.ledger = ledger;
        this.serviceToken = serviceToken;
        this.meters = meters;
        this.enabled = enabled;
    }

    /** Runs the query and records it, whether it was answered or not. {@code about} is the id of the one thing it is about, if any. */
    public <T> T recording(Caller caller, String tool, @Nullable String about, Supplier<T> query) {
        String outcome = "refused";
        try {
            T answer = query.get();
            outcome = "answered";
            return answer;
        } finally {
            record(caller, tool, about, outcome);
        }
    }

    private void record(Caller caller, String tool, String about, String outcome) {
        String person = caller.identity().subject();
        String organisation = caller.identity().tenantId();
        String key = caller.identity().sessionId();
        log.info("[ACTION: MCP_QUERY] [TOOL: {}] [ORGANISATION: {}] [EXECUTOR: {}] [KEY: {}] [ABOUT: {}] - {}", tool, organisation, person, key, about, outcome);
        if (!enabled) {
            return;
        }
        try {
            // The person's token only reads, so this service writes as itself.
            HttpRequest<Entry> request = HttpRequest.POST(LEDGER_INITIATE, new Entry(SOURCE, person, "MCP " + tool, SOURCE, about, "key=" + key + " outcome=" + outcome))
                    .header("X-Tenant-Id", organisation).header("X-Executor", SOURCE).bearerAuth(serviceToken.get().token());
            Mono.from(ledger.exchange(request)).block();
        } catch (RuntimeException e) {
            meters.counter("mcp.audit.dropped").increment();
            log.error("[ACTION: MCP_QUERY] [TOOL: {}] [KEY: {}] - The ledger did not take this query; it is only in this log: {}", tool, key, e.getMessage());
        }
    }
}
