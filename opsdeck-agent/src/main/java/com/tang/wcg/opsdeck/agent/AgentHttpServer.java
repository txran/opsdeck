package com.tang.wcg.opsdeck.agent;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Instant;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Agent 的常驻 HTTP 服务（技术设计 7.2、7.12）。
 * <p>
 * 所有路由都校验 X-Agent-Token（常量时间比较）与可选 allowIps：
 * <pre>
 * GET  /healthz   版本、启动时间、端口，不采集指标
 * GET  /metrics   CPU/内存/磁盘/负载/网络
 * POST /exec      白名单任务，未知类型 400
 * PUT  /files     流式写盘，路径必须在 allowRoots 内（为空时接受任意安全绝对路径）
 * POST /token     重置令牌，平台先调这里、成功后才改库
 * </pre>
 */
public final class AgentHttpServer {

    private static final ObjectMapper JSON = new ObjectMapper();
    private static final int MAX_JSON_BYTES = 1024 * 1024;

    private final AgentConfig config;
    private final AgentState state;
    private final String startedAt = Instant.now().toString();
    private final TaskRunner taskRunner = new TaskRunner();

    private HttpServer server;
    private ExecutorService executor;

    public AgentHttpServer(AgentConfig config, AgentState state) {
        this.config = config;
        this.state = state;
    }

    public void start() throws IOException {
        server = HttpServer.create(new InetSocketAddress("0.0.0.0", config.port()), 0);
        // healthz 在未注册窗口（state.token 为空）放行：平台注册回调要在 Agent 拿到令牌前探测端口
        server.createContext("/healthz", exchange -> handle(exchange, "GET", this::healthz, true, true));
        server.createContext("/metrics", exchange -> handle(exchange, "GET", this::metrics, true, false));
        server.createContext("/exec", exchange -> handle(exchange, "POST", this::exec, true, false));
        server.createContext("/files", exchange -> handle(exchange, "PUT", this::putFile, false, false));
        server.createContext("/token", exchange -> handle(exchange, "POST", this::resetToken, true, false));
        executor = Executors.newFixedThreadPool(8, runnable -> {
            Thread thread = new Thread(runnable, "opsdeck-agent-http");
            thread.setDaemon(true);
            return thread;
        });
        server.setExecutor(executor);
        server.start();
        Log.info("Agent HTTP 服务已启动，监听 0.0.0.0:" + config.port());
    }

    public void stop() {
        if (server != null) {
            server.stop(0);
        }
        if (executor != null) {
            executor.shutdownNow();
        }
    }

    // ---------------- 路由 ----------------

    private void healthz(HttpExchange exchange, JsonNode body) throws IOException {
        ObjectNode result = JSON.createObjectNode();
        result.put("version", HostInfo.VERSION);
        result.put("startedAt", startedAt);
        result.put("port", config.port());
        result.put("homeDir", HostInfo.homeDir());
        sendJson(exchange, 200, result);
    }

    private void metrics(HttpExchange exchange, JsonNode body) throws IOException {
        sendJson(exchange, 200, MetricsCollector.collect());
    }

    private void exec(HttpExchange exchange, JsonNode body) throws IOException {
        String type = body.path("type").asText("");
        JsonNode params = body.path("params");
        if (type.isBlank()) {
            sendError(exchange, 400, "缺少 type");
            return;
        }
        if (!execPathsAllowed(type, params)) {
            sendError(exchange, 400, "路径不允许：" + params);
            return;
        }
        try {
            TaskRunner.ExecResult result = taskRunner.execute(type, params);
            ObjectNode out = JSON.createObjectNode();
            out.put("exitStatus", result.exitStatus());
            out.put("stdout", result.stdout() == null ? "" : result.stdout());
            out.put("stderr", result.stderr() == null ? "" : result.stderr());
            sendJson(exchange, 200, out);
        } catch (IllegalArgumentException e) {
            sendError(exchange, 400, e.getMessage());
        } catch (Exception e) {
            Log.warn("任务 " + type + " 执行失败：" + e.getMessage());
            sendError(exchange, 500, e.getMessage() == null ? "执行失败" : e.getMessage());
        }
    }

    private void putFile(HttpExchange exchange, JsonNode body) throws IOException {
        String path = queryParam(exchange, "path");
        if (!pathAllowed(path)) {
            sendError(exchange, 400, "路径不允许：" + path);
            return;
        }
        long size = parseLong(exchange.getRequestHeaders().getFirst("Content-Length"), -1);
        String md5;
        try (InputStream in = exchange.getRequestBody()) {
            md5 = FileOps.writeStream(in, path, size);
        }
        ObjectNode result = JSON.createObjectNode();
        result.put("md5", md5);
        result.put("size", size);
        sendJson(exchange, 200, result);
    }

    private void resetToken(HttpExchange exchange, JsonNode body) throws IOException {
        String newToken = body.path("token").asText("");
        if (newToken.isBlank()) {
            sendError(exchange, 400, "缺少 token");
            return;
        }
        if (!state.replaceToken(config.stateFile(), newToken)) {
            sendError(exchange, 500, "令牌写入失败，未生效");
            return;
        }
        ObjectNode result = JSON.createObjectNode();
        result.put("ok", true);
        sendJson(exchange, 200, result);
    }

    // ---------------- 公共处理 ----------------

    private interface Handler {
        void handle(HttpExchange exchange, JsonNode body) throws IOException;
    }

    private void handle(HttpExchange exchange, String method, Handler handler,
                        boolean readBody, boolean allowUnregistered) {
        try {
            if (!method.equalsIgnoreCase(exchange.getRequestMethod())) {
                sendError(exchange, 405, "只支持 " + method);
                return;
            }
            if (!authorized(exchange, allowUnregistered)) {
                sendError(exchange, 401, "令牌无效或来源 IP 不允许");
                return;
            }
            JsonNode body = readBody ? readJsonBody(exchange) : JSON.createObjectNode();
            handler.handle(exchange, body);
        } catch (JsonProcessingException e) {
            try {
                sendError(exchange, 400, "请求体不是合法 JSON");
            } catch (IOException ignored) {
                // 连接可能已断开
            }
        } catch (Exception e) {
            Log.warn("HTTP 请求处理失败：" + e.getMessage());
            try {
                sendError(exchange, 500, "内部错误");
            } catch (IOException ignored) {
                // 连接可能已断开
            }
        } finally {
            exchange.close();
        }
    }

    private boolean authorized(HttpExchange exchange, boolean allowUnregistered) {
        String remote = exchange.getRemoteAddress().getAddress().getHostAddress();
        List<String> allowIps = config.allowIps();
        if (!allowIps.isEmpty() && allowIps.stream().noneMatch(ip -> ip.equals(remote))) {
            return false;
        }
        String expected = state.token();
        // 注册回调窗口：Agent 刚起 HTTP 服务、还没拿到令牌，只允许 healthz 放行
        if (expected == null || expected.isBlank()) {
            return allowUnregistered;
        }
        String provided = exchange.getRequestHeaders().getFirst(PlatformClient.TOKEN_HEADER);
        if (provided == null) {
            return false;
        }
        return MessageDigest.isEqual(provided.getBytes(StandardCharsets.UTF_8),
                expected.getBytes(StandardCharsets.UTF_8));
    }

    private JsonNode readJsonBody(HttpExchange exchange) throws IOException {
        byte[] bytes = exchange.getRequestBody().readNBytes(MAX_JSON_BYTES);
        if (bytes.length == 0) {
            return JSON.createObjectNode();
        }
        return JSON.readTree(bytes);
    }

    private boolean pathAllowed(String path) {
        return PathGuard.allowed(path, config.allowRoots());
    }

    /** allowRoots 不只管 /files：文件类 /exec 任务也必须受同一个根目录约束。 */
    private boolean execPathsAllowed(String type, JsonNode params) {
        return switch (type) {
            case "FILE_WRITE", "FILE_MD5", "DIR_LIST", "DIR_CREATE" ->
                    pathAllowed(params.path("path").asText(null));
            case "FILE_COPY" -> pathAllowed(params.path("from").asText(null))
                    && pathAllowed(params.path("to").asText(null));
            default -> true;
        };
    }

    private static String queryParam(HttpExchange exchange, String name) {
        String query = exchange.getRequestURI().getRawQuery();
        if (query == null || query.isBlank()) {
            return null;
        }
        for (String pair : query.split("&")) {
            int idx = pair.indexOf('=');
            if (idx > 0 && name.equals(pair.substring(0, idx))) {
                return URLDecoder.decode(pair.substring(idx + 1), StandardCharsets.UTF_8);
            }
        }
        return null;
    }

    private static long parseLong(String text, long fallback) {
        if (text == null || text.isBlank()) {
            return fallback;
        }
        try {
            return Long.parseLong(text.trim());
        } catch (NumberFormatException e) {
            return fallback;
        }
    }

    private static void sendJson(HttpExchange exchange, int status, JsonNode body) throws IOException {
        byte[] bytes = JSON.writeValueAsBytes(body);
        exchange.getResponseHeaders().set("Content-Type", "application/json; charset=utf-8");
        exchange.sendResponseHeaders(status, bytes.length);
        try (OutputStream out = exchange.getResponseBody()) {
            out.write(bytes);
        }
    }

    private static void sendError(HttpExchange exchange, int status, String message) throws IOException {
        ObjectNode body = JSON.createObjectNode();
        body.put("error", message == null ? "请求失败" : message);
        sendJson(exchange, status, body);
    }
}
