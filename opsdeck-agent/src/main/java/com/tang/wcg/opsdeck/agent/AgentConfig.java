package com.tang.wcg.opsdeck.agent;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Properties;

/**
 * Agent 配置。来自安装时写入的 agent.properties：
 * <pre>
 * opsdeck.agent.server=http://platform:80
 * opsdeck.agent.code=XXXX
 * opsdeck.agent.port=9781
 * opsdeck.agent.allowIps=192.168.5.10          # 可选，逗号分隔
 * opsdeck.agent.allowRoots=/data,/opt/opsdeck-agent # 可选，/files 与文件任务允许的根目录
 * opsdeck.agent.workDir=/opt/opsdeck-agent/.work
 * </pre>
 */
public final class AgentConfig {

    public static final int DEFAULT_PORT = 9781;

    private final String server;
    private final String code;
    private final int port;
    private final List<String> allowIps;
    private final List<String> allowRoots;
    private final Path workDir;

    private AgentConfig(String server, String code, int port, List<String> allowIps,
                        List<String> allowRoots, Path workDir) {
        this.server = server;
        this.code = code;
        this.port = port;
        this.allowIps = allowIps;
        this.allowRoots = allowRoots;
        this.workDir = workDir;
    }

    public static AgentConfig load(Path file) throws IOException {
        Properties props = new Properties();
        try (InputStream in = Files.newInputStream(file)) {
            props.load(in);
        }
        String server = trimTrailingSlash(props.getProperty("opsdeck.agent.server"));
        String code = props.getProperty("opsdeck.agent.code", "");
        int port = parseInt(props.getProperty("opsdeck.agent.port"), DEFAULT_PORT);
        if (port < 1 || port > 65535) {
            throw new IllegalArgumentException("opsdeck.agent.port 必须在 1~65535 之间：" + port);
        }
        String workDir = props.getProperty("opsdeck.agent.workDir", ".work");
        if (server == null || server.isBlank()) {
            throw new IllegalArgumentException("缺少配置 opsdeck.agent.server");
        }
        Path work = Path.of(workDir).toAbsolutePath().normalize();
        Files.createDirectories(work);
        return new AgentConfig(server, code, port,
                splitList(props.getProperty("opsdeck.agent.allowIps")),
                splitList(props.getProperty("opsdeck.agent.allowRoots")),
                work);
    }

    public String server() {
        return server;
    }

    public String code() {
        return code;
    }

    public int port() {
        return port;
    }

    public List<String> allowIps() {
        return allowIps;
    }

    public List<String> allowRoots() {
        return allowRoots;
    }

    public Path workDir() {
        return workDir;
    }

    public Path stateFile() {
        return workDir.resolve("agent.state");
    }

    private static int parseInt(String value, int fallback) {
        if (value == null || value.isBlank()) {
            return fallback;
        }
        try {
            return Integer.parseInt(value.trim());
        } catch (NumberFormatException e) {
            throw new IllegalArgumentException("opsdeck.agent.port 不是合法端口：" + value);
        }
    }

    private static List<String> splitList(String value) {
        if (value == null || value.isBlank()) {
            return List.of();
        }
        List<String> result = new ArrayList<>();
        Arrays.stream(value.split(","))
                .map(String::trim)
                .filter(s -> !s.isBlank())
                .forEach(result::add);
        return List.copyOf(result);
    }

    private static String trimTrailingSlash(String url) {
        if (url == null) {
            return null;
        }
        String result = url.trim();
        while (result.endsWith("/")) {
            result = result.substring(0, result.length() - 1);
        }
        return result;
    }
}
