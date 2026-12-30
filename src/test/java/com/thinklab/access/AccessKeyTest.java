package com.thinklab.access;

import com.thinklab.McpServerFixture;
import com.thinklab.domain.exception.AccessKeyRejectedException;
import com.thinklab.kit.security.Role;
import io.micronaut.mcp.server.context.MicronautMcpTransportContext;
import io.modelcontextprotocol.common.McpTransportContext;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.net.http.HttpResponse;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;

/** Who gets in, over HTTP, with the whole service running. */
class AccessKeyTest {

    private static final String LIST = "{\"jsonrpc\":\"2.0\",\"id\":1,\"method\":\"tools/list\",\"params\":{}}";
    private static final String EVALUATE = "/subscription-billing/v1/entitlement/evaluate";
    private static McpServerFixture mcp;

    @BeforeAll
    static void start() {
        mcp = new McpServerFixture(Map.of("mcp.access.recheck-after", "0s"));
    }

    @AfterAll
    static void stop() {
        mcp.close();
    }

    @BeforeEach
    void reset() {
        mcp.reset();
    }

    @Test
    void aValidKeyOpensTheServerAndIsAskedAboutAtTheSignInServiceAlone() {
        assertEquals(200, mcp.send(McpServerFixture.KEY, LIST).statusCode());

        assertEquals(1, mcp.platform.askedOf("/party-authentication/v1/token/access-key").size());
        assertEquals("{\"accessKey\":\"" + McpServerFixture.KEY + "\"}", mcp.platform.askedOf("/party-authentication/v1/token/access-key").getFirst().body());
    }

    @Test
    void theAssistantIsAnsweredInTheVersionOfTheProtocolItAsksFor() {
        assertEquals("2025-11-25", mcp.rpc("initialize", "{\"protocolVersion\":\"2025-11-25\",\"capabilities\":{},\"clientInfo\":{\"name\":\"t\",\"version\":\"1\"}}").at("/result/protocolVersion").asString());
    }

    /** What Claude Code does: it asks in the version that has no {@code initialize}, and only a refusal makes it go back to the one spoken here. */
    @Test
    void anAssistantThatPrefersTheNextVersionIsRefusedSoItGoesBack() {
        HttpResponse<String> response = mcp.send(McpServerFixture.KEY, "{\"jsonrpc\":\"2.0\",\"id\":1,\"method\":\"server/discover\",\"params\":{}}", "MCP-Protocol-Version", "2026-07-28");

        assertEquals(400, response.statusCode());
        assertTrue(McpServerFixture.json(response.body()).has("error"));
    }

    @Test
    void withoutAKeyNobodyIsAskedAnything() {
        assertRejected(mcp.send(null, LIST));
        assertRejected(mcp.send("eyJhbGciOiJFUzI1NiJ9.a-token-is-not.a-key", LIST));
        assertRejected(mcp.send(null, LIST, "Authorization", "Basic dGxrXzp0bGtf"));

        assertEquals(0, mcp.exchanges());
    }

    @Test
    void aKeyThatIsUnknownExpiredOrCancelledIsTheSame401() {
        mcp.keyGives(401, "{}");
        assertRejected(mcp.send(McpServerFixture.KEY, LIST));

        mcp.keyGives(400, "{}");
        assertRejected(mcp.send(McpServerFixture.KEY, LIST));
    }

    @Test
    void aCancelledKeyStopsWorking() {
        assertEquals(200, mcp.send(McpServerFixture.KEY, LIST).statusCode());

        mcp.keyGives(401, "{}");

        assertRejected(mcp.send(McpServerFixture.KEY, LIST));
    }

    @Test
    void aTokenThatCanWriteIsNotUsedWhoeverIssuedIt() {
        mcp.keyGives(mcp.token(Role.ADMIN));

        assertRejected(mcp.send(McpServerFixture.KEY, LIST));
    }

    @Test
    void aTokenSignedByAnybodyElseIsNotUsed() {
        mcp.keyGives(mcp.forgedToken());

        assertRejected(mcp.send(McpServerFixture.KEY, LIST));
    }

    @Test
    void whenTheSignInServiceIsDownTheKeyIsNotCalledInvalid() {
        mcp.keyGives(500, "{}");

        HttpResponse<String> response = mcp.send(McpServerFixture.KEY, LIST);

        assertEquals(503, response.statusCode());
        assertTrue(response.headers().firstValue("Retry-After").isPresent());
        assertFalse(response.body().contains(McpServerFixture.KEY));
    }

    @Test
    void whenTheSignInServiceCannotBeReachedTheAnswerIsTheSame() {
        try (McpServerFixture alone = new McpServerFixture(Map.of("micronaut.http.services.mcp-party-authentication.url", "http://127.0.0.1:1"))) {
            assertEquals(503, alone.send(McpServerFixture.KEY, LIST).statusCode());
        }
    }

    @Test
    void aPageInABrowserIsRefusedEvenWithAKey() {
        assertEquals(403, mcp.send(McpServerFixture.KEY, LIST, "Origin", "https://evil.example").statusCode());

        // Micronaut itself lets a page of this same machine through; the server does not.
        HttpResponse<String> local = mcp.send(McpServerFixture.KEY, LIST, "Origin", "http://localhost:3000");
        assertEquals(403, local.statusCode());
        assertTrue(local.body().contains("ERR-MCP-00403"));
        assertEquals(0, mcp.exchanges());
    }

    @Test
    void withTheSecurityOffNobodyIsAnswered() {
        try (McpServerFixture open = new McpServerFixture(Map.of("thinklab.security.enabled", "false"))) {
            HttpResponse<String> response = open.send(McpServerFixture.KEY, LIST);

            assertEquals(503, response.statusCode());
            assertTrue(response.body().contains("ERR-MCP-00503"));
            assertEquals(0, open.exchanges());
        }
    }

    @Test
    void aCompanyWhosePlanDoesNotIncludeAssistantsIsTurnedAwayWithTheReason() {
        try (McpServerFixture planned = new McpServerFixture(Map.of("mcp.plan.enabled", "true"))) {
            planned.platform.answers(EVALUATE, 200, "{\"feature\":\"mcp\",\"allowed\":false}");
            HttpResponse<String> refused = planned.send(McpServerFixture.KEY, LIST);
            assertEquals(403, refused.statusCode());
            assertTrue(refused.body().contains("ERR-PLAN-00403"));

            planned.platform.answers(EVALUATE, 200, "{\"feature\":\"mcp\",\"allowed\":true}");
            assertEquals(200, planned.send(McpServerFixture.KEY, LIST).statusCode());
            assertEquals("feature=mcp", planned.platform.askedOf(EVALUATE).getFirst().query());
        }
    }

    @Test
    void withoutBillingNobodyIsTurnedAway() {
        try (McpServerFixture planned = new McpServerFixture(Map.of("mcp.plan.enabled", "true"))) {
            assertEquals(200, planned.send(McpServerFixture.KEY, LIST).statusCode());
        }
    }

    @Test
    void aToolCalledWithoutACallerRefuses() {
        assertThrows(AccessKeyRejectedException.class, () -> Caller.of(McpTransportContext.EMPTY));
        assertThrows(AccessKeyRejectedException.class, () -> Caller.of(mock(MicronautMcpTransportContext.class)));
    }

    private static void assertRejected(HttpResponse<String> response) {
        assertEquals(401, response.statusCode());
        assertEquals("Bearer", response.headers().firstValue("WWW-Authenticate").orElseThrow());
        assertEquals("ERR-MCP-00401", McpServerFixture.json(response.body()).path("error_code").asString());
    }
}
