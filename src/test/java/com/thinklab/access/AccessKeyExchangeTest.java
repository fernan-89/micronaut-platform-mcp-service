package com.thinklab.access;

import com.thinklab.access.AccessKeyExchange.Exchanged;
import com.thinklab.kit.security.AuthenticatedPrincipal;
import com.thinklab.kit.security.JwtVerifier;
import com.thinklab.kit.security.Role;
import io.micronaut.http.HttpRequest;
import io.micronaut.http.client.HttpClient;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import reactor.core.publisher.Mono;

import java.time.Duration;
import java.util.concurrent.atomic.AtomicLong;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/** For how long, and for how many keys, the answer of the sign-in service is used again. */
class AccessKeyExchangeTest {

    private static final String KEY = "tlk_a-key";

    private final HttpClient client = mock(HttpClient.class);
    private final JwtVerifier verifier = mock(JwtVerifier.class);
    private final AtomicLong clock = new AtomicLong();
    private final AccessKeyExchange exchange = new AccessKeyExchange(client, verifier, new PlanGate(client, false), Duration.ofSeconds(30), clock::get);

    @BeforeEach
    void theKeyWorks() {
        when(client.retrieve(any(HttpRequest.class), eq(Exchanged.class))).thenReturn(Mono.just(new Exchanged("token")));
        when(verifier.verify("token")).thenReturn(new AuthenticatedPrincipal("user", "tenant", Role.VIEWER, "session"));
    }

    @Test
    void theAnswerIsUsedAgainAndThenAskedForAgain() {
        exchange.callerOf(KEY).block();
        clock.set(Duration.ofSeconds(29).toNanos());
        exchange.callerOf(KEY).block();
        asked(1);

        clock.set(Duration.ofSeconds(30).toNanos());
        exchange.callerOf(KEY).block();
        asked(2);
    }

    @Test
    void theAnswersKeptDoNotGrowWithoutEnd() {
        exchange.callerOf(KEY).block();
        for (int n = 1; n < AccessKeyExchange.MAX_KEPT; n++) {
            exchange.callerOf(KEY + n).block();
        }
        exchange.callerOf(KEY).block();
        asked(AccessKeyExchange.MAX_KEPT);

        exchange.callerOf(KEY + "one more").block();
        exchange.callerOf(KEY).block();
        asked(AccessKeyExchange.MAX_KEPT + 2);
    }

    @Test
    void theOwnerIsKnownAndTheTokenIsNeverPrinted() {
        Caller caller = exchange.callerOf(KEY).block();

        assertEquals("user", caller.getName());
        assertEquals("token", caller.token());
        assertFalse(caller.toString().contains("token=token"));
    }

    @Test
    void aJvmWithoutTheDigestIsAFaultOfTheMachine() {
        assertThrows(IllegalStateException.class, () -> AccessKeyExchange.digest(KEY, "NO-SUCH-DIGEST"));
    }

    private void asked(int calls) {
        verify(client, times(calls)).retrieve(any(HttpRequest.class), eq(Exchanged.class));
    }
}
