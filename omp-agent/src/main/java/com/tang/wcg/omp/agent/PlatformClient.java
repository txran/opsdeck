package com.tang.wcg.omp.agent;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;

import java.io.IOException;
import java.io.InputStream;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.security.MessageDigest;
import java.time.Duration;
import java.util.HexFormat;

/**
 * 与平台通信的客户端（技术设计 7.2）。
 * <p>
 * 只用 JDK 自带的 HttpClient，不引入 HTTP 框架；所有接口统一走 Result 结构，code 非 0 视为失败。
 */
public final class PlatformClient {

    private static final ObjectMapper JSON = new ObjectMapper();
    private static final String TOKEN_HEADER = "X-Agent-Token";

    private final String baseUrl;
    private final HttpClient http;

    public PlatformClient(String baseUrl) {
        this.baseUrl = baseUrl;
        this.http = HttpClient.newBuilder()
                .connectTimeout(Duration.ofSeconds(10))
                .version(HttpClient.Version.HTTP_1_1)
                .build();
    }

    /** 注册；注册码一次性，成功后平台返回 agentId 与令牌 */
    public JsonNode register(String code, JsonNode hostInfo) throws IOException, InterruptedException {
        ObjectNode body = JSON.createObjectNode();
        body.put("code", code);
        body.setAll((ObjectNode) hostInfo);
        JsonNode data = post("/api/agent/v1/register", null, body, Duration.ofSeconds(30));
        if (data == null) {
            throw new IOException("注册返回为空");
        }
        return data;
    }

    public JsonNode heartbeat(String token, JsonNode body) throws IOException, InterruptedException {
        return post("/api/agent/v1/heartbeat", token, body, Duration.ofSeconds(30));
    }

    /** 长轮询领任务；没有任务时平台返回空 data（即 null） */
    public JsonNode poll(String token, int hangSec) throws IOException, InterruptedException {
        return get("/api/agent/v1/tasks/poll", token, Duration.ofSeconds(hangSec + 15L));
    }

    public void submitResult(String token, long taskId, String status, String resultJson, String errorMsg)
            throws IOException, InterruptedException {
        ObjectNode body = JSON.createObjectNode();
        body.put("status", status);
        body.put("result", resultJson);
        if (errorMsg != null) {
            body.put("errorMsg", errorMsg);
        }
        post("/api/agent/v1/tasks/" + taskId + "/result", token, body, Duration.ofSeconds(30));
    }

    /**
     * 下载平台上的文件（部署时拉取 jar）。先写临时文件再改名，避免中断留下半个文件。
     *
     * @return 实际计算的 MD5，供调用方校验
     */
    public String download(String fileId, String targetPath, String token) throws IOException, InterruptedException {
        HttpRequest request = HttpRequest.newBuilder(URI.create(baseUrl + "/api/agent/v1/files/" + fileId))
                .timeout(Duration.ofMinutes(30))
                .header(TOKEN_HEADER, token)
                .GET()
                .build();
        Path target = Path.of(targetPath);
        Path parent = target.getParent();
        if (parent != null) {
            Files.createDirectories(parent);
        }
        Path temp = Files.createTempFile(parent == null ? Path.of(".") : parent, ".omp-download-", ".tmp");
        try {
            HttpResponse<InputStream> response = http.send(request, HttpResponse.BodyHandlers.ofInputStream());
            if (response.statusCode() != 200) {
                throw new IOException("下载失败，HTTP " + response.statusCode());
            }
            MessageDigest digest;
            try {
                digest = MessageDigest.getInstance("MD5");
            } catch (Exception e) {
                throw new IOException("MD5 不可用", e);
            }
            try (InputStream in = response.body(); var out = Files.newOutputStream(temp)) {
                byte[] buffer = new byte[128 * 1024];
                int read;
                while ((read = in.read(buffer)) > 0) {
                    digest.update(buffer, 0, read);
                    out.write(buffer, 0, read);
                }
            }
            Files.move(temp, target, StandardCopyOption.REPLACE_EXISTING);
            return HexFormat.of().formatHex(digest.digest());
        } finally {
            Files.deleteIfExists(temp);
        }
    }

    // ---------------- 内部 ----------------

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

    private JsonNode get(String path, String token, Duration timeout) throws IOException, InterruptedException {
        HttpRequest.Builder builder = HttpRequest.newBuilder(URI.create(baseUrl + path))
                .timeout(timeout)
                .GET();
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
