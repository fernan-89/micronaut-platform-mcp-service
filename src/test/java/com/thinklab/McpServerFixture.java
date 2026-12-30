package com.thinklab;

import com.nimbusds.jose.JOSEException;
import com.nimbusds.jose.jwk.Curve;
import com.nimbusds.jose.jwk.ECKey;
import com.nimbusds.jose.jwk.gen.ECKeyGenerator;
import com.thinklab.kit.security.JwtSigner;
import com.thinklab.kit.security.Role;
import io.micronaut.context.ApplicationContext;
import io.micronaut.runtime.server.EmbeddedServer;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.util.HashMap;
import java.util.Map;

/** The whole service, running, with the platform it talks to played by {@link FakePlatform}. Talks to it as an assistant does: JSON-RPC over HTTP. */
public final class McpServerFixture implements AutoCloseable {

    public static final String KEY = "tlk_a-key-that-works";
    public static final String TENANT = "0b6f2f0e-6f4c-4b8e-9d55-0f3f7f1f0a01";
    public static final String USER = "0b6f2f0e-6f4c-4b8e-9d55-0f3f7f1f0a02";
    private static final String EXCHANGE = "/party-authentication/v1/token/access-key";
    private static final ObjectMapper JSON = new ObjectMapper();

    public final FakePlatform platform = new FakePlatform();
    public final EmbeddedServer server;
    private final ECKey signingKey = newKey();
    private final HttpClient http = HttpClient.newHttpClient();

    public McpServerFixture(Map<String, Object> more) {
        Map<String, Object> properties = new HashMap<>(Map.of(
                "thinklab.security.enabled", "true",
                "thinklab.security.public-key", signingKey.toPublicJWK().toJSONString(),
                "thinklab.security.revocation-url", platform.url() + "/party-authentication/v1/session/revoked",
                "thinklab.security.token-url", platform.url() + "/party-authentication/v1/token/service",
                "micronaut.http.services.mcp-gateway.url", platform.url(),
                "micronaut.http.services.mcp-audit.url", platform.url(),
                "micronaut.http.services.mcp-party-authentication.url", platform.url()));
        properties.putAll(more);
        server = ApplicationContext.run(EmbeddedServer.class, properties, "test");
        reset();
    }

    public McpServerFixture() {
        this(Map.of());
    }

    /** The key works again and no registry is installed. */
    public void reset() {
        platform.reset();
        keyGives(token(Role.VIEWER));
    }

    public void keyGives(String token) {
        keyGives(200, "{\"accessToken\":\"" + token + "\",\"tokenType\":\"Bearer\",\"expiresIn\":600}");
    }

    public void keyGives(int status, String body) {
        platform.answers(EXCHANGE, status, body);
    }

    public int exchanges() {
        return platform.askedOf(EXCHANGE).size();
    }

    public String token(Role role) {
        return token(role, signingKey);
    }

    /** A token signed by somebody the platform does not trust. */
    public String forgedToken() {
        return token(Role.VIEWER, newKey());
    }

    private static ECKey newKey() {
        try {
            return new ECKeyGenerator(Curve.P_256).keyID("test").generate();
        } catch (JOSEException e) {
            throw new IllegalStateException(e);
        }
    }

    private static String token(Role role, ECKey key) {
        try (ApplicationContext signer = ApplicationContext.run(Map.of("thinklab.security.private-key", key.toJSONString()))) {
            return signer.getBean(JwtSigner.class).issue(USER, TENANT, role, "session");
        }
    }

    public HttpResponse<String> send(String key, String body, String... headers) {
        HttpRequest.Builder request = HttpRequest.newBuilder(URI.create(server.getURL() + "/platform-mcp/v1/mcp"))
                .header("Content-Type", "application/json").header("Accept", "application/json, text/event-stream")
                .POST(HttpRequest.BodyPublishers.ofString(body));
        if (key != null) {
            request.header("Authorization", "Bearer " + key);
        }
        if (headers.length > 0) {
            request.headers(headers);
        }
        try {
            return http.send(request.build(), HttpResponse.BodyHandlers.ofString());
        } catch (IOException e) {
            throw new IllegalStateException(e);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException(e);
        }
    }

    /** One JSON-RPC call, and the whole message that came back. */
    public JsonNode rpc(String method, String params) {
        HttpResponse<String> response = send(KEY, "{\"jsonrpc\":\"2.0\",\"id\":1,\"method\":\"" + method + "\",\"params\":" + params + "}");
        return json(response.body());
    }

    public JsonNode call(String tool, String arguments) {
        return rpc("tools/call", "{\"name\":\"" + tool + "\",\"arguments\":" + arguments + "}");
    }

    public static JsonNode json(String text) {
        return JSON.readTree(text);
    }

    @Override
    public void close() {
        server.close();
        platform.close();
    }
}
