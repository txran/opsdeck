package com.tang.wcg.opsdeck.agent;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;

/**
 * 与平台通信的客户端（技术设计 7.2）。
 * <p>
 * 只保留两个主动调用：注册一次、IP/端口变化时 announce 一次。其余操作由平台反向调用
 * Agent 的 HTTP 服务（见 {@link AgentHttpServer}）。
 */
public final class PlatformClient {

    public static final String TOKEN_HEADER = "X-Agent-Token";

    private static final ObjectMapper JSON = new ObjectMapper();

    private final String baseUrl;
    private final HttpClient http;

    public PlatformClient(String baseUrl) {
        this.baseUrl = baseUrl;
        this.http = HttpClient.newBuilder()
                .connectTimeout(Duration.ofSeconds(10))
                .version(HttpClient.Version.HTTP_1_1)
                .build();
    }

    /** 注册；注册码一次性，成功后平台返回 agentId 与令牌。（data 内） */
    public JsonNode register(JsonNode body) throws IOException, InterruptedException {
        JsonNode data = post("/api/agent/v1/register", null, body, Duration.ofSeconds(30));
        if (data == null) {
            throw new IOException("注册返回为空");
        }
        return data;
    }

    /** 启动与 IP 变化时上报当前地址；不是轮询 */
    public void announce(String token, String hostIp, int port) throws IOException, InterruptedException {
        ObjectNode body = JSON.createObjectNode();
        body.put("hostIp", hostIp);
        body.put("port", port);
        post("/api/agent/v1/announce", token, body, Duration.ofSeconds(15));
    }

    private JsonNode post(String path, String token, JsonNode body, Duration timeout)
            throws IOException, InterruptedException {
        HttpRequest.Builder builder = HttpRequest.newBuilder(URI.create(baseUrl + path))
                .timeout(timeout)
                .header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(JSON.writeValueAsString(body)));
        if (token != null) {
            builder.header(TOKEN_HEADER, token);
        }
        HttpResponse<String> response = http.send(builder.build(), HttpResponse.BodyHandlers.ofString());
        return unwrap(response);
    }

    /** 解析统一返回结构：code=0 取 data，否则抛带错误码的异常 */
    private JsonNode unwrap(HttpResponse<String> response) throws IOException {
        String body = response.body();
        if (response.statusCode() != 200 || body == null || body.isBlank()) {
            throw new IOException("平台返回 HTTP " + response.statusCode());
        }
        JsonNode root = JSON.readTree(body);
        int code = root.path("code").asInt(-1);
        if (code != 0) {
            throw new PlatformException(code, root.path("message").asText("未知错误"));
        }
        JsonNode data = root.get("data");
        return data == null || data.isNull() ? null : data;
    }

    /** 平台返回的业务错误 */
    public static final class PlatformException extends IOException {
        private final int code;

        public PlatformException(int code, String message) {
            super(message);
            this.code = code;
        }

        public int code() {
            return code;
        }
    }
}
