package com.thinklab.tool;

import com.thinklab.McpServerFixture;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;

import java.util.stream.Collectors;
import java.util.stream.IntStream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class AssetSummaryToolTest {

    private static final String ID = "0b6f2f0e-6f4c-4b8e-9d55-0f3f7f1f0aa1";
    private static final String OTHER = "0b6f2f0e-6f4c-4b8e-9d55-0f3f7f1f0aa2";
    private static final String ASSET = "/it-asset-registry/v1/" + ID + "/retrieve";
    private static McpServerFixture mcp;

    @BeforeAll
    static void start() {
        mcp = new McpServerFixture();
    }

    @AfterAll
    static void stop() {
        mcp.close();
    }

    @BeforeEach
    void theAssetExists() {
        mcp.reset();
        mcp.platform.answers(ASSET, 200, "{\"id\":\"" + ID + "\",\"name\":\"srv-01\",\"category\":\"SERVER\",\"serialNumber\":\"SN1\",\"status\":\"DEPLOYED\","
                + "\"specifications\":{\"password\":\"s3cret\"},\"assignedToUserId\":\"" + OTHER + "\",\"updatedAt\":\"2026-12-01T00:00:00Z\"}");
    }

    @Test
    void whatEveryRegistryKnowsComesInOneAnswer() {
        answers("it-incident-management/v1", "\"title\":\"It is down\",\"priority\":\"P1\",\"status\":\"OPEN\",\"createdAt\":\"2026-12-02T00:00:00Z\",\"description\":\"internal\",\"comments\":[{\"text\":\"internal\"}]");
        answers("it-problem-management/v1", "\"title\":\"It keeps falling\",\"priority\":\"P2\",\"status\":\"INVESTIGATING\",\"createdAt\":\"2026-12-03T00:00:00Z\",\"rootCause\":\"internal\"");
        answers("it-health-monitoring/v1", "\"name\":\"ping\",\"health\":\"DOWN\",\"status\":\"ACTIVE\",\"lastCheckedAt\":\"2026-12-04T00:00:00Z\",\"target\":\"https://internal.example\"");
        answers("it-ipam/v1/allocation", "\"ip\":\"10.0.0.1\",\"hostname\":\"srv-01\",\"status\":\"ASSIGNED\"");
        answers("it-backup-registry/v1", "\"name\":\"Nightly\",\"protection\":\"NEVER\",\"status\":\"ACTIVE\"");
        answers("it-dr-registry/v1", "\"name\":\"Plan\",\"readiness\":\"READY\",\"status\":\"ACTIVE\"");
        answers("it-patch-registry/v1", "\"name\":\"Servers\",\"compliance\":\"OVERDUE\",\"status\":\"ACTIVE\"");
        answers("it-capacity-registry/v1", "\"name\":\"Disk\",\"level\":\"CRITICAL\",\"status\":\"PAUSED\"");
        answers("it-vendor-registry/v1/agreement", "\"reference\":\"C-1\",\"standing\":\"ENDING\",\"status\":\"ACTIVE\"");

        JsonNode answer = answerOf();

        assertEquals("{\"id\":\"" + ID + "\",\"name\":\"srv-01\",\"category\":\"SERVER\",\"serialNumber\":\"SN1\",\"status\":\"DEPLOYED\",\"updatedAt\":\"2026-12-01T00:00:00Z\"}", answer.path("asset").toString());
        assertEquals("[{\"id\":\"" + OTHER + "\",\"title\":\"It is down\",\"priority\":\"P1\",\"status\":\"OPEN\",\"createdAt\":\"2026-12-02T00:00:00Z\"}]", answer.path("openIncidents").toString());
        assertEquals("It keeps falling", answer.at("/openProblems/0/title").asString());
        assertEquals("[{\"id\":\"" + OTHER + "\",\"name\":\"ping\",\"health\":\"DOWN\",\"status\":\"ACTIVE\",\"lastCheckedAt\":\"2026-12-04T00:00:00Z\"}]", answer.path("healthChecks").toString());
        assertEquals("[{\"ip\":\"10.0.0.1\",\"hostname\":\"srv-01\",\"status\":\"ASSIGNED\"}]", answer.path("addresses").toString());
        assertEquals("it-backup-registry Nightly NEVER ACTIVE; it-dr-registry Plan READY ACTIVE; it-patch-registry Servers OVERDUE ACTIVE; it-capacity-registry Disk CRITICAL PAUSED; it-vendor-registry C-1 ENDING ACTIVE",
                answer.path("promises").valueStream().map(one -> String.join(" ", one.path("registry").asString(), one.path("name").asString(), one.path("verdict").asString(), one.path("status").asString())).collect(Collectors.joining("; ")));
        assertTrue(answer.path("more").isEmpty() && answer.path("notAnswering").isEmpty());
        assertFalse(answer.toString().contains("internal") || answer.toString().contains("s3cret"), "only the fields of the list");
        assertEquals("openOnly=true&limit=21&assetId=" + ID, mcp.platform.askedOf("/it-incident-management/v1/retrieve").getFirst().query());
        assertEquals("assetId=" + ID, mcp.platform.askedOf("/it-vendor-registry/v1/agreement/retrieve").getFirst().query());
    }

    @Test
    void aListThatIsLongIsCutAndARegistryThatFailsIsNamed() {
        mcp.platform.answers("/it-health-monitoring/v1/retrieve", 200, "[" + IntStream.range(0, 21)
                .mapToObj(n -> "{\"id\":\"" + OTHER + "\",\"name\":\"c" + n + "\",\"health\":\"UP\",\"status\":\"ACTIVE\"}").collect(Collectors.joining(",")) + "]");
        mcp.platform.answers("/it-backup-registry/v1/retrieve", 503, "{}");

        JsonNode answer = answerOf();

        assertEquals(20, answer.path("healthChecks").size());
        assertEquals("[\"it-health-monitoring\"]", answer.path("more").toString());
        assertEquals("[\"it-backup-registry\"]", answer.path("notAnswering").toString());
    }

    @Test
    void anAssetThatIsNotThereIsSaidSo() {
        assertEquals("There is no asset with this id.", messageOf(OTHER));
        assertEquals("The id of the asset must be a UUID, as search returns it.", messageOf("srv-01"));
    }

    @Test
    void withoutTheAssetRegistryThereIsNoSummary() {
        mcp.platform.answers(ASSET, 503, "{}");

        assertTrue(messageOf(ID).startsWith("The asset registry is not answering"), messageOf(ID));
    }

    private static JsonNode answerOf() {
        JsonNode result = mcp.call("asset_summary", "{\"assetId\":\"" + ID + "\"}").path("result");
        assertFalse(result.path("isError").asBoolean(), result.toString());
        return result.path("structuredContent");
    }

    private static String messageOf(String id) {
        return mcp.call("asset_summary", "{\"assetId\":\"" + id + "\"}").at("/error/message").asString();
    }

    private static void answers(String path, String fields) {
        mcp.platform.answers("/" + path + "/retrieve", 200, "[{\"id\":\"" + OTHER + "\"," + fields + "}]");
    }
}
