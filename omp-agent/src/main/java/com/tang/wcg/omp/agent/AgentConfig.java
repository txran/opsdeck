package com.tang.wcg.omp.agent;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Properties;

/**
 * Agent 配置。来自安装时写入的 agent.properties：
 * <pre>
 * omp.agent.server=http://platform:80
 * omp.agent.code=XXXX
 * omp.agent.workDir=/opt/omp-agent/.work
 * </pre>
 */
public final class AgentConfig {

    private final String server;
    private final String code;
    private final Path workDir;

    private AgentConfig(String server, String code, Path workDir) {
        this.server = server;
        this.code = code;
        this.workDir = workDir;
    }

    public static AgentConfig load(Path file) throws IOException {
        Properties props = new Properties();
        try (InputStream in = Files.newInputStream(file)) {
            props.load(in);
        }
        String server = trimTrailingSlash(props.getProperty("omp.agent.server"));
        String code = props.getProperty("omp.agent.code", "");
        String workDir = props.getProperty("omp.agent.workDir", ".work");
        if (server == null || server.isBlank()) {
            throw new IllegalArgumentException("缺少配置 omp.agent.server");
        }
        Path work = Path.of(workDir).toAbsolutePath().normalize();
        Files.createDirectories(work);
        return new AgentConfig(server, code, work);
    }

    public String server() {
        return server;
    }

    public String code() {
        return code;
    }

    public Path workDir() {
        return workDir;
    }

    public Path stateFile() {
        return workDir.resolve("agent.state");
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
