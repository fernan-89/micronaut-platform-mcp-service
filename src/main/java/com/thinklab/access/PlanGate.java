package com.thinklab.access;

import com.thinklab.domain.exception.PlanWithoutAssistantException;
import io.micronaut.context.annotation.Value;
import io.micronaut.http.HttpRequest;
import io.micronaut.http.client.HttpClient;
import io.micronaut.http.client.annotation.Client;
import io.micronaut.serde.annotation.Serdeable;
import jakarta.inject.Singleton;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import reactor.core.publisher.Mono;

/**
 * Whether the plan of a company includes AI assistants (the feature {@code mcp}), as subscription-billing says. The gateway does this for
 * the features that are a whole service (its ADR-026), but it cannot here: a request that comes with a key names no company yet.
 *
 * <p>The same rules as there: off by default, and billing that does not answer lets the request through, because an outage of billing must
 * not take the product down.
 */
@Singleton
public class PlanGate {

    private static final Logger log = LoggerFactory.getLogger(PlanGate.class);
    private static final String EVALUATE = "/subscription-billing/v1/entitlement/evaluate?feature=mcp";

    @Serdeable
    record Entitlement(boolean allowed) {
    }

    private final HttpClient client;
    private final boolean enabled;

    public PlanGate(@Client("mcp-gateway") HttpClient client, @Value("${mcp.plan.enabled}") boolean enabled) {
        this.client = client;
        this.enabled = enabled;
    }

    /** The caller again, or {@link PlanWithoutAssistantException}. */
    Mono<Caller> admit(Caller caller) {
        if (!enabled) {
            return Mono.just(caller);
        }
        return Mono.from(client.retrieve(HttpRequest.GET(EVALUATE).bearerAuth(caller.token()), Entitlement.class))
                .onErrorResume(failure -> {
                    log.warn("[ACTION: CHECK_PLAN] [ORGANISATION: {}] - Billing did not answer; letting the request through: {}", caller.identity().tenantId(), failure.getMessage());
                    return Mono.just(new Entitlement(true));
                })
                .flatMap(entitlement -> entitlement.allowed() ? Mono.just(caller) : Mono.error(new PlanWithoutAssistantException()));
    }
}
