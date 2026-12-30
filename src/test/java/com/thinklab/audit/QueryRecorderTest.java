package com.thinklab.audit;

import com.thinklab.FakePlatform.Asked;
import com.thinklab.McpServerFixture;
import io.micrometer.core.instrument.MeterRegistry;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;

import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** What the ledger is told about each query, with the whole service running. */
class QueryRecorderTest {

    private static final String LEDGER = "/compliance-audit-ledger/v1/initiate";
    private static final String TOKEN = "/party-authentication/v1/token/service";
    private static final String ASSET = "0b6f2f0e-6f4c-4b8e-9d55-0f3f7f1f0aa1";
    private static McpServerFixture mcp;

    @BeforeAll
    static void start() {
        mcp = new McpServerFixture(Map.of("mcp.audit.enabled", "true"));
    }

    @AfterAll
    static void stop() {
        mcp.close();
    }

    @BeforeEach
    void theLedgerWorks() {
        mcp.reset();
        mcp.platform.answers(TOKEN, 200, "{\"accessToken\":\"a-service-token\",\"expiresIn\":600}");
        mcp.platform.answers(LEDGER, 201, "{}");
    }

    @Test
    void aQueryIsRecordedWithWhoseKeyItWasAndNeverWithWhatWasTyped() {
        mcp.call("search", "{\"text\":\"a private word\"}");

        assertEquals("{\"source\":\"platform-mcp\",\"actor\":\"" + McpServerFixture.USER + "\",\"action\":\"MCP search\",\"resourceType\":\"platform-mcp\",\"detail\":\"key=session outcome=answered\"}", recorded().body());
        assertEquals(McpServerFixture.TENANT, recorded().tenant());
    }

    @Test
    void aQueryAboutAnAssetSaysWhichAndOneThatWasRefusedSaysSo() {
        mcp.call("asset_summary", "{\"assetId\":\"" + ASSET + "\"}");

        JsonNode entry = McpServerFixture.json(recorded().body());
        assertEquals("MCP asset_summary", entry.path("action").asString());
        assertEquals(ASSET, entry.path("resourceId").asString());
        assertEquals("key=session outcome=refused", entry.path("detail").asString());
    }

    @Test
    void theServiceWritesOnTheLedgerAsItself() {
        mcp.call("what_is_broken", "{}");

        assertEquals("Bearer a-service-token", recorded().authorization());
    }

    @Test
    void aLedgerThatFailsTakesNothingFromThePersonAndIsCounted() {
        mcp.platform.answers(LEDGER, 503, "{}");
        var dropped = mcp.server.getApplicationContext().getBean(MeterRegistry.class).counter("mcp.audit.dropped");
        double before = dropped.count();

        assertFalse(mcp.call("what_a_failure_affects", "{\"assetId\":\"" + ASSET + "\"}").isEmpty());
        assertFalse(mcp.call("what_is_broken", "{}").at("/result/isError").asBoolean(true));

        assertEquals(before + 2, dropped.count());
    }

    @Test
    void anEditionWithoutLedgerIsNotAskedForOne() {
        try (McpServerFixture small = new McpServerFixture()) {
            small.call("what_is_broken", "{}");

            assertTrue(small.platform.askedOf(LEDGER).isEmpty());
        }
    }

    private static Asked recorded() {
        assertEquals(1, mcp.platform.askedOf(LEDGER).size());
        return mcp.platform.askedOf(LEDGER).getFirst();
    }
}
