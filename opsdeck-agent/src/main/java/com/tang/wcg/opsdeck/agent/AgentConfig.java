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

    private static final String PREFIX = "opsdeck.agent.";
    /** 兼容旧安装机上的 agent.properties，新安装统一写 opsdeck.agent.* */
    private static final String LEGACY_PREFIX = "omp.agent.";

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
        String server = trimTrailingSlash(property(props, "server"));
        String code = property(props, "code", "");
        int port = parseInt(property(props, "port"), DEFAULT_PORT);
        if (port < 1 || port > 65535) {
            throw new IllegalArgumentException("opsdeck.agent.port 必须在 1~65535 之间：" + port);
        }
        String workDir = property(props, "workDir", ".work");
        if (server == null || server.isBlank()) {
            throw new IllegalArgumentException("缺少配置 opsdeck.agent.server");
        }
        Path work = Path.of(workDir).toAbsolutePath().normalize();
        Files.createDirectories(work);
        return new AgentConfig(server, code, port,
                splitList(property(props, "allowIps")),
                splitList(property(props, "allowRoots")),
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

    private static String property(Properties props, String name) {
        String value = props.getProperty(PREFIX + name);
        return value != null ? value : props.getProperty(LEGACY_PREFIX + name);
    }

    private static String property(Properties props, String name, String fallback) {
        String value = property(props, name);
        return value != null ? value : fallback;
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
