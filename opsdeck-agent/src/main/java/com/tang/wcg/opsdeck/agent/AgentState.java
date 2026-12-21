package com.tang.wcg.opsdeck.agent;

import java.io.IOException;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;

/**
 * Agent 的本地状态：注册后拿到的 agentId 与令牌。
 * <p>
 * 存在 .work/agent.state 里，重启不用重新注册（注册码是一次性的）。
 * 令牌由平台重置时通过 POST /token 改写，平台随后更新库。
 */
public final class AgentState {

    private String agentId;
    private String token;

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
        Path target = file.toAbsolutePath();
        Path parent = target.getParent();
        Files.createDirectories(parent);
        String content = "agentId=" + nullToEmpty(agentId) + "\n"
                + "token=" + nullToEmpty(token) + "\n";
        // 先写临时文件再原子替换：进程在写盘中途被杀时，旧 state 仍然完整可读
        Path temp = Files.createTempFile(parent, target.getFileName().toString(), ".tmp");
        try {
            Files.writeString(temp, content);
            // 令牌属于敏感信息，只给属主读写
            try {
                Files.setPosixFilePermissions(temp,
                        java.nio.file.attribute.PosixFilePermissions.fromString("rw-------"));
            } catch (Exception ignored) {
                // 非 POSIX 文件系统忽略
            }
            try {
                Files.move(temp, target, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
            } catch (AtomicMoveNotSupportedException e) {
                Files.move(temp, target, StandardCopyOption.REPLACE_EXISTING);
            }
        } finally {
            Files.deleteIfExists(temp);
        }
    }

    /**
     * 内存与磁盘一起替换令牌。写盘失败时回滚内存，避免 Agent 认新令牌而平台库还是旧的。
     */
    public boolean replaceToken(Path file, String newToken) {
        String oldToken = token;
        update(agentId, newToken);
        try {
            save(file);
            return true;
        } catch (IOException e) {
            update(agentId, oldToken);
            Log.warn("写入令牌失败，已回滚：" + e.getMessage());
            return false;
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

    public void update(String agentId, String token) {
        this.agentId = agentId;
        this.token = token;
    }

    private static String nullToEmpty(String value) {
        return value == null ? "" : value;
    }
}
