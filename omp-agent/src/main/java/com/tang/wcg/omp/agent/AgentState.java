package com.tang.wcg.omp.agent;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

/**
 * Agent 的本地状态：注册后拿到的 agentId 与令牌。
 * <p>
 * 存在 .work/agent.state 里，重启不用重新注册（注册码是一次性的）。
 */
public final class AgentState {

    private String agentId;
    private String token;
    private int heartbeatIntervalSec = 60;
    private int pollHangSec = 25;

    public static AgentState load(Path file) {
        AgentState state = new AgentState();
        if (!Files.isRegularFile(file)) {
            return state;
        }
        try {
            for (String line : Files.readAllLines(file)) {
                int idx = line.indexOf('=');
                if (idx <= 0) {
                    continue;
                }
                String key = line.substring(0, idx).trim();
                String value = line.substring(idx + 1).trim();
                switch (key) {
                    case "agentId" -> state.agentId = value;
                    case "token" -> state.token = value;
                    case "heartbeatIntervalSec" -> state.heartbeatIntervalSec = parseInt(value, 60);
                    case "pollHangSec" -> state.pollHangSec = parseInt(value, 25);
                    default -> {
                        // 未知键忽略，便于以后扩展
                    }
                }
            }
        } catch (IOException e) {
            Log.warn("读取状态文件失败，将重新注册：" + e.getMessage());
        }
        return state;
    }

    public void save(Path file) throws IOException {
        Files.createDirectories(file.getParent());
        String content = "agentId=" + nullToEmpty(agentId) + "\n"
                + "token=" + nullToEmpty(token) + "\n"
                + "heartbeatIntervalSec=" + heartbeatIntervalSec + "\n"
                + "pollHangSec=" + pollHangSec + "\n";
        Files.writeString(file, content);
        // 令牌属于敏感信息，只给属主读写
        try {
            Files.setPosixFilePermissions(file, java.nio.file.attribute.PosixFilePermissions.fromString("rw-------"));
        } catch (Exception ignored) {
            // 非 POSIX 文件系统忽略
        }
    }

    public boolean registered() {
        return agentId != null && !agentId.isBlank() && token != null && !token.isBlank();
    }

    public String agentId() {
        return agentId;
    }

    public String token() {
        return token;
    }

    public int heartbeatIntervalSec() {
        return heartbeatIntervalSec;
    }

    public int pollHangSec() {
        return pollHangSec;
    }

    public void update(String agentId, String token, int heartbeatIntervalSec, int pollHangSec) {
        this.agentId = agentId;
        this.token = token;
        if (heartbeatIntervalSec > 0) {
            this.heartbeatIntervalSec = heartbeatIntervalSec;
        }
        if (pollHangSec > 0) {
            this.pollHangSec = pollHangSec;
        }
    }

    private static int parseInt(String value, int fallback) {
        try {
            return Integer.parseInt(value);
        } catch (NumberFormatException e) {
            return fallback;
        }
    }

    private static String nullToEmpty(String value) {
        return value == null ? "" : value;
    }
}
