package com.thinklab.access;

import com.thinklab.domain.exception.AccessKeyRejectedException;
import com.thinklab.kit.client.DependencyFailures;
import com.thinklab.kit.security.AuthenticatedPrincipal;
import com.thinklab.kit.security.AuthenticationFailedException;
import com.thinklab.kit.security.JwtVerifier;
import com.thinklab.kit.security.Role;
import io.micronaut.context.annotation.Value;
import io.micronaut.http.HttpRequest;
import io.micronaut.http.HttpStatus;
import io.micronaut.http.client.HttpClient;
import io.micronaut.http.client.annotation.Client;
import io.micronaut.http.client.exceptions.HttpClientResponseException;
import io.micronaut.serde.annotation.Serdeable;
import jakarta.inject.Inject;
import jakarta.inject.Singleton;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import reactor.core.publisher.Mono;
import reactor.core.scheduler.Schedulers;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Duration;
import java.util.HexFormat;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.LongSupplier;

/**
 * Exchanges an access key for a token of its owner that only reads, at party-authentication ({@code token/access-key}). The key goes
 * to that service and to no other, and the registries only ever see the token (ADR-001).
 *
 * <p>The answer is used again for a short time, kept by the digest of the key and never by the key, so that a question that makes
 * several calls asks once. A refusal is never kept.
 */
@Singleton
public class AccessKeyExchange {

    static final int MAX_KEPT = 10_000;
    private static final Logger log = LoggerFactory.getLogger(AccessKeyExchange.class);
    private static final String EXCHANGE = "/party-authentication/v1/token/access-key";
    private static final String KEY_PREFIX = "tlk_";

    @Serdeable
    record Exchange(String accessKey) {
    }

    @Serdeable
    record Exchanged(String accessToken) {
    }

    private record Kept(Caller caller, long untilNanos) {
    }

    private final HttpClient client;
    private final JwtVerifier verifier;
    private final PlanGate plan;
    private final Duration recheckAfter;
    private final LongSupplier nanoClock;
    private final Map<String, Kept> kept = new ConcurrentHashMap<>();

    @Inject
    public AccessKeyExchange(@Client("mcp-party-authentication") HttpClient client, JwtVerifier verifier, PlanGate plan,
                             @Value("${mcp.access.recheck-after}") Duration recheckAfter) {
        this(client, verifier, plan, recheckAfter, System::nanoTime);
    }

    AccessKeyExchange(HttpClient client, JwtVerifier verifier, PlanGate plan, Duration recheckAfter, LongSupplier nanoClock) {
        this.client = client;
        this.verifier = verifier;
        this.plan = plan;
        this.recheckAfter = recheckAfter;
        this.nanoClock = nanoClock;
    }

    /** The owner of the key, {@link AccessKeyRejectedException} when it does not open anything, or a 503 when nobody can say. */
    public Mono<Caller> callerOf(String accessKey) {
        if (accessKey == null || !accessKey.startsWith(KEY_PREFIX)) {
            return Mono.error(new AccessKeyRejectedException());
        }
        String digest = digest(accessKey, "SHA-256");
        long now = nanoClock.getAsLong();
        Kept known = kept.get(digest);
        if (known != null && known.untilNanos() - now > 0) {
            return Mono.just(known.caller());
        }
        return Mono.from(client.retrieve(HttpRequest.POST(EXCHANGE, new Exchange(accessKey)), Exchanged.class))
                .onErrorMap(AccessKeyExchange::refusal)
                // The first token of a key id makes the verifier fetch the public keys, which must not hold the event loop.
                .publishOn(Schedulers.boundedElastic())
                .map(answer -> verified(answer.accessToken()))
                .flatMap(plan::admit)
                .doOnNext(caller -> keep(digest, caller, now));
    }

    private static Throwable refusal(Throwable failure) {
        if (failure instanceof HttpClientResponseException answered
                && (answered.getStatus() == HttpStatus.UNAUTHORIZED || answered.getStatus() == HttpStatus.BAD_REQUEST)) {
            return new AccessKeyRejectedException();
        }
        return DependencyFailures.translate("The sign-in service", failure);
    }

    /** Trusts the token only as every service does, and only one that reads: whatever the issuer answers, nothing here can write. */
    private Caller verified(String token) {
        AuthenticatedPrincipal principal;
        try {
            principal = verifier.verify(token);
        } catch (AuthenticationFailedException e) {
            log.warn("[ACTION: EXCHANGE_ACCESS_KEY] - The token of the key was not accepted: {}", e.getMessage());
            throw new AccessKeyRejectedException();
        }
        if (principal.role() != Role.VIEWER) {
            log.error("[ACTION: EXCHANGE_ACCESS_KEY] - The token of the key carries the role {}, which does more than read. Refused.", principal.role());
            throw new AccessKeyRejectedException();
        }
        return new Caller(principal, token);
    }

    private void keep(String digest, Caller caller, long now) {
        if (kept.size() >= MAX_KEPT) {
            kept.clear();
        }
        kept.put(digest, new Kept(caller, now + recheckAfter.toNanos()));
    }

    static String digest(String accessKey, String algorithm) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance(algorithm).digest(accessKey.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(algorithm + " is missing from this JVM.", e);
        }
    }
}
