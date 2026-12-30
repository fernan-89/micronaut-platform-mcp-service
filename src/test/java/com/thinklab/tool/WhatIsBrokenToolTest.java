package com.thinklab.tool;

import com.thinklab.FakePlatform.Asked;
import com.thinklab.McpServerFixture;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import tools.jackson.databind.JsonNode;

import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import java.util.stream.IntStream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class WhatIsBrokenToolTest {

    private static final String ASSET = "0b6f2f0e-6f4c-4b8e-9d55-0f3f7f1f0aa1";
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
    void reset() {
        mcp.reset();
    }

    @Test
    void theToolIsListedAsOneThatOnlyReads() {
        JsonNode tool = mcp.rpc("tools/list", "{}").at("/result/tools").valueStream().filter(one -> one.path("name").asString().equals("what_is_broken")).findFirst().orElseThrow();

        assertTrue(tool.at("/annotations/readOnlyHint").asBoolean());
        assertFalse(tool.at("/annotations/destructiveHint").asBoolean());
        assertTrue(tool.at("/inputSchema/required").isEmpty());
        assertEquals("object", tool.at("/outputSchema/type").asString());
        assertFalse(tool.toString().contains("$ref"), "an assistant cannot follow a reference to a schema of this machine");
    }

    @Test
    void theBrokenPromisesOfEveryRegistryComeInOneAnswerTheOldestFirst() {
        registryAnswers("it-patch-registry", broken("Servers", "PATCH_OVERDUE", "2026-12-20T00:00:00Z", ASSET));
        registryAnswers("it-backup-registry", broken("Nightly", "BACKUP_LATE", "2026-12-01T00:00:00Z", null), kept("Weekly"));

        JsonNode answer = answerOf("{}");

        assertEquals(2, answer.path("total").asInt());
        assertFalse(answer.path("totalAtLeast").asBoolean());
        assertEquals(List.of("Nightly", "Servers"), texts(answer.path("promises"), "name"));
        JsonNode servers = answer.at("/promises/1");
        assertEquals("it-patch-registry", servers.path("registry").asString());
        assertEquals("PATCH_OVERDUE", servers.path("reason").asString());
        assertEquals("ACTIVE", servers.path("status").asString());
        assertEquals("2026-12-20T00:00:00Z", servers.path("changedAt").asString());
        assertEquals(ASSET, servers.path("assetId").asString());
        assertTrue(answer.at("/promises/0/assetId").isMissingNode());
    }

    @Test
    void aRegistryTheEditionDoesNotHaveIsLeftOutAndOneThatFailsIsNamed() {
        registryAnswers("it-capacity-registry");
        mcp.platform.answers("/it-dr-registry/v1/promises/retrieve", 503, "{}");

        JsonNode answer = answerOf("{}");

        assertEquals("[\"it-capacity-registry\"]", answer.path("answered").toString());
        assertEquals("[\"it-dr-registry\"]", answer.path("notAnswering").toString());
        assertEquals(0, answer.path("total").asInt());
    }

    @Test
    void overTheRateLimitTheRegistryIsAskedAgainBeforeItCountsAsNotAnswering() {
        registryAnswers("it-backup-registry", broken("Nightly", "BACKUP_LATE", "2026-12-01T00:00:00Z", null));
        mcp.platform.isBusy("/it-backup-registry/v1/promises/retrieve", 1);
        mcp.platform.isBusy("/it-dr-registry/v1/promises/retrieve", 3);

        JsonNode answer = answerOf("{}");

        assertEquals("[\"it-backup-registry\"]", answer.path("answered").toString());
        assertEquals("[\"it-dr-registry\"]", answer.path("notAnswering").toString());
    }

    @Test
    void theRegistriesAreOnlyReadAndNeverSeeTheKey() {
        registryAnswers("it-backup-registry");

        answerOf("{}");

        List<Asked> toRegistries = mcp.platform.asked.stream().filter(one -> one.path().endsWith("/promises/retrieve")).toList();
        assertEquals(WhatIsBrokenTool.REGISTRIES.size(), toRegistries.size());
        assertTrue(toRegistries.stream().allMatch(one -> one.method().equals("GET") && one.query().equals("changedWithinDays=1&limit=500")));
        assertTrue(toRegistries.stream().allMatch(one -> one.authorization().startsWith("Bearer ey")));
        assertTrue(toRegistries.stream().noneMatch(one -> one.authorization().contains(McpServerFixture.KEY)));
    }

    @Test
    void oneRegistryCanBeAskedAlone() {
        registryAnswers("it-backup-registry", broken("Nightly", "BACKUP_LATE", "2026-12-01T00:00:00Z", null));
        registryAnswers("it-patch-registry", broken("Servers", "PATCH_OVERDUE", "2026-12-20T00:00:00Z", null));

        assertEquals(List.of("Servers"), texts(answerOf("{\"registry\":\"it-patch-registry\"}").path("promises"), "name"));
        assertTrue(mcp.platform.askedOf("/it-backup-registry/v1/promises/retrieve").isEmpty());
    }

    @Test
    void theLimitCutsTheListAndNotTheTotal() {
        registryAnswers("it-backup-registry", IntStream.range(0, 500).mapToObj(n -> broken("B" + n, "BACKUP_LATE", "2026-12-01T00:00:00Z", null)).toArray(String[]::new));

        JsonNode few = answerOf("{\"limit\":3}");

        assertEquals(3, few.path("promises").size());
        assertEquals(500, few.path("total").asInt());
        assertTrue(few.path("totalAtLeast").asBoolean(), "the registry answers 500 at most, so there may be more");
        assertEquals(50, answerOf("{}").path("promises").size());
        assertEquals(200, answerOf("{\"limit\":200}").path("promises").size());
    }

    @ParameterizedTest
    @ValueSource(strings = {"{\"limit\":0}", "{\"limit\":201}", "{\"registry\":\"it-asset-registry\"}"})
    void anArgumentThatDoesNotServeIsRefusedWithWords(String arguments) {
        JsonNode error = mcp.call("what_is_broken", arguments).path("error");

        assertEquals(-32602, error.path("code").asInt());
        assertTrue(error.path("message").asString().contains(" must be "), error.toString());
        assertTrue(mcp.platform.asked.stream().noneMatch(one -> one.path().endsWith("/promises/retrieve")));
    }

    @Test
    void aKeyCancelledSinceItsTokenWasIssuedSaysSoInsteadOfNothingBroken() {
        mcp.platform.answers("/it-backup-registry/v1/promises/retrieve", 401, "{}");

        assertTrue(mcp.call("what_is_broken", "{}").at("/error/message").asString().startsWith("A valid access key is required"));
    }

    @Test
    void aFailureNobodyThoughtOfHasWordsAndTellsNothingOfTheInside() {
        registryAnswers("it-backup-registry", "{\"name\":\"A promise with no verdict\"}");

        JsonNode error = mcp.call("what_is_broken", "{}").path("error");

        assertEquals(-32603, error.path("code").asInt());
        assertEquals("Something failed inside the server, and not in what was asked.", error.path("message").asString());
    }

    @Test
    void withoutTheGatewayNoRegistryAnswersAndTheAnswerSaysIt() {
        try (McpServerFixture alone = new McpServerFixture(Map.of("micronaut.http.services.mcp-gateway.url", "http://127.0.0.1:1"))) {
            JsonNode answer = alone.call("what_is_broken", "{}").at("/result/structuredContent");

            assertEquals(WhatIsBrokenTool.REGISTRIES.size(), answer.path("notAnswering").size());
            assertTrue(answer.path("answered").isEmpty());
        }
    }

    private static JsonNode answerOf(String arguments) {
        JsonNode result = mcp.call("what_is_broken", arguments).path("result");
        assertFalse(result.path("isError").asBoolean(), result.toString());
        assertEquals(McpServerFixture.json(result.at("/content/0/text").asString()), result.path("structuredContent"), "a client that only reads text gets the same");
        return result.path("structuredContent");
    }

    private static void registryAnswers(String registry, String... promises) {
        mcp.platform.answers("/" + registry + "/v1/promises/retrieve", 200, "[" + String.join(",", promises) + "]");
    }

    private static String broken(String name, String code, String changedAt, String assetId) {
        return "{\"id\":\"0b6f2f0e-6f4c-4b8e-9d55-0f3f7f1f0a05\",\"name\":\"" + name + "\",\"verdict\":\"BROKEN\",\"code\":\"" + code + "\",\"status\":\"ACTIVE\",\"changedAt\":\"" + changedAt + "\""
                + (assetId == null ? "" : ",\"assetId\":\"" + assetId + "\"") + "}";
    }

    private static String kept(String name) {
        return broken(name, "", "2026-12-30T00:00:00Z", null).replace("BROKEN", "KEPT");
    }

    private static List<String> texts(JsonNode items, String field) {
        return items.valueStream().map(item -> item.path(field).asString()).collect(Collectors.toList());
    }
}
