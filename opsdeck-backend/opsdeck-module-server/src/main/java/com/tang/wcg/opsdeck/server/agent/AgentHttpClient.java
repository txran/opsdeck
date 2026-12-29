package com.tang.wcg.opsdeck.server.agent;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.tang.wcg.opsdeck.common.config.OpsdeckProperties;
import com.tang.wcg.opsdeck.common.exception.BizException;
import com.tang.wcg.opsdeck.common.util.CryptoUtil;
import com.tang.wcg.opsdeck.server.channel.ExecResult;
import com.tang.wcg.opsdeck.server.manage.Server;
import com.tang.wcg.opsdeck.server.manage.ServerErrorCode;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.io.InputStream;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.net.http.HttpTimeoutException;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Map;

/**
 * 平台 → Agent 的 HTTP 客户端（技术设计 7.2、7.12）。
 * <p>
 * 请求头携带 X-Agent-Token（库内 SM4 密文，调用前临时解密）；只调用白名单路由：
 * GET /healthz、GET /metrics、POST /exec、PUT /files、POST /token。
 */
@Slf4j
@Component
public class AgentHttpClient {

    public static final String TOKEN_HEADER = "X-Agent-Token";

    private final OpsdeckProperties properties;
    private final ObjectMapper objectMapper;
    private final HttpClient http;

    public AgentHttpClient(OpsdeckProperties properties, ObjectMapper objectMapper) {
        this.properties = properties;
        this.objectMapper = objectMapper;
        this.http = HttpClient.newBuilder()
                .connectTimeout(Duration.ofSeconds(properties.getAgent().getConnectTimeoutSec()))
                .version(HttpClient.Version.HTTP_1_1)
                .build();
    }

    /** 注册回调：服务器记录尚未落库，直接用 IP + 端口 + 新令牌验证可达 */
    public Health healthz(String hostIp, int port, String token) {
        try {
            HttpResponse<String> response = http.send(
                    HttpRequest.newBuilder(URI.create(baseUrl(hostIp, port) + "/healthz"))
                            .timeout(Duration.ofSeconds(properties.getAgent().getConnectTimeoutSec()))
                            .header(TOKEN_HEADER, token)
                            .GET()
                            .build(),
                    HttpResponse.BodyHandlers.ofString());
            if (response.statusCode() != 200) {
                return new Health(false, null, null, null);
            }
            JsonNode body = objectMapper.readTree(response.body());
            return new Health(true, body.path("version").asText(null), body.path("port").asInt(port),
                    body.path("homeDir").asText(null));
        } catch (Exception e) {
            log.warn("Agent 端口探测失败 {}:{} — {}", hostIp, port, e.getMessage());
            return new Health(false, null, null, null);
        }
    }

    /** 探活：GET /healthz */
    public Health healthz(Server server) {
        String token;
        try {
            token = tokenOf(server);
        } catch (Exception e) {
            return new Health(false, null, null, null);
        }
        return healthz(server.getHostIp(), server.getAccessPort(), token);
    }

    /** 指标：GET /metrics，返回原始 JSON */
    public JsonNode metrics(Server server) throws IOException, InterruptedException {
        HttpRequest request = request(server, "/metrics")
                .timeout(Duration.ofSeconds(properties.getAgent().getFileTransferTimeoutSec()))
                .GET()
                .build();
        HttpResponse<String> response = http.send(request, HttpResponse.BodyHandlers.ofString());
        if (response.statusCode() != 200) {
            throw new IOException("Agent /metrics 返回 HTTP " + response.statusCode());
        }
        return objectMapper.readTree(response.body());
    }

    /** 白名单任务：POST /exec */
    public ExecResult exec(Server server, String type, Map<String, Object> params, int timeoutSec) {
        try {
            ObjectNode body = objectMapper.createObjectNode();
            body.put("type", type);
            body.set("params", objectMapper.valueToTree(params == null ? Map.of() : params));
            HttpRequest request = request(server, "/exec")
                    .timeout(Duration.ofSeconds(Math.max(1, timeoutSec)))
                    .header("Content-Type", "application/json")
                    .POST(HttpRequest.BodyPublishers.ofString(objectMapper.writeValueAsString(body)))
                    .build();
            HttpResponse<String> response = http.send(request, HttpResponse.BodyHandlers.ofString());
            if (response.statusCode() != 200) {
                JsonNode error = objectMapper.readTree(response.body());
                return new ExecResult(null, "", error.path("error").asText("Agent 执行失败"), false);
            }
            JsonNode result = objectMapper.readTree(response.body());
            Integer exit = result.path("exitStatus").isNumber() ? result.path("exitStatus").asInt() : null;
            return new ExecResult(exit, result.path("stdout").asText(""),
                    result.path("stderr").asText(""), false);
        } catch (HttpTimeoutException e) {
            log.warn("Agent 任务超时 serverId={} type={}", server.getId(), type);
            return ExecResult.timeout();
        } catch (Exception e) {
            log.warn("Agent 任务失败 serverId={} type={} — {}", server.getId(), type, e.getMessage());
            return new ExecResult(null, "", e.getMessage() == null ? "Agent 调用失败" : e.getMessage(), false);
        }
    }

    /** 推送文件：PUT /files?path=...，返回 Agent 落盘后的 MD5 */
    public String pushFile(Server server, String remotePath, InputStream in) throws IOException, InterruptedException {
        String path = URLEncoder.encode(remotePath, StandardCharsets.UTF_8).replace("+", "%20");
        HttpRequest request = request(server, "/files?path=" + path)
                .timeout(Duration.ofSeconds(properties.getAgent().getFileTransferTimeoutSec()))
                .header("Content-Type", "application/octet-stream")
                .PUT(HttpRequest.BodyPublishers.ofInputStream(() -> in))
                .build();
        HttpResponse<String> response = http.send(request, HttpResponse.BodyHandlers.ofString());
        if (response.statusCode() != 200) {
            throw new IOException("Agent 写入文件失败，HTTP " + response.statusCode()
                    + "：" + response.body());
        }
        JsonNode result = objectMapper.readTree(response.body());
        return result.path("md5").asText("");
    }

    /** 重置令牌：POST /token（平台先调这里，成功后才改库） */
    public void resetToken(Server server, String oldToken, String newToken) throws IOException, InterruptedException {
        ObjectNode body = objectMapper.createObjectNode();
        body.put("token", newToken);
        HttpRequest request = HttpRequest.newBuilder(URI.create(baseUrl(server) + "/token"))
                .timeout(Duration.ofSeconds(properties.getAgent().getConnectTimeoutSec()))
                .header(TOKEN_HEADER, oldToken)
                .header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(objectMapper.writeValueAsString(body)))
                .build();
        HttpResponse<String> response = http.send(request, HttpResponse.BodyHandlers.ofString());
        if (response.statusCode() != 200) {
            throw new IOException("Agent 重置令牌失败，HTTP " + response.statusCode());
        }
    }

    /** 平台要带令牌调 Agent，令牌必须能从 SM4 密文还原 */
    public String tokenOf(Server server) {
        if (server.getAgentToken() == null || server.getAgentToken().isBlank()) {
            throw new BizException(ServerErrorCode.AGENT_TOKEN_INVALID);
        }
        String token = CryptoUtil.decrypt(server.getAgentToken());
        if (token == null || token.isBlank()) {
            throw new BizException(ServerErrorCode.AGENT_TOKEN_INVALID);
        }
        return token;
    }

    private HttpRequest.Builder request(Server server, String suffix) {
        return HttpRequest.newBuilder(URI.create(baseUrl(server) + suffix))
                .header(TOKEN_HEADER, tokenOf(server));
    }

    private static String baseUrl(Server server) {
        return baseUrl(server.getHostIp(), server.getAccessPort());
    }

    private static String baseUrl(String hostIp, int port) {
        return "http://" + hostIp + ":" + port;
    }

    /** 探活结果；version/port 在失败时为 null */
    public record Health(boolean ok, String version, Integer port, String homeDir) {
    }
}
