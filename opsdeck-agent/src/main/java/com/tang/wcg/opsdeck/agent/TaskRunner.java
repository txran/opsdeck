package com.tang.wcg.opsdeck.agent;

import com.fasterxml.jackson.databind.JsonNode;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

/**
 * 白名单任务执行器（技术设计 7.2、15.7）。
 * <p>
 * 只认白名单中的 type（FILE_DOWNLOAD 已废弃，平台改用 PUT /files）；
 * 参数只包含路径与数字，不接受任何命令串。返回值统一为
 * {"exitStatus":0,"stdout":"...","stderr":""}，与平台 SSH 通道结果形态一致。
 */
public final class TaskRunner {

    /** 执行结果；exitStatus 为 0 表示成功 */
    public record ExecResult(int exitStatus, String stdout, String stderr) {
    }

    public ExecResult execute(String type, JsonNode payload) throws Exception {
        JsonNode params = payload == null ? com.fasterxml.jackson.databind.node.JsonNodeFactory.instance.objectNode()
                : payload;
        String stdout = switch (type) {
            case "DIR_TEST" -> dirTest(params);
            case "PORT_CHECK" -> portCheck(params);
            case "DISK_FREE" -> diskFree(params);
            case "PROC_CHECK" -> procCheck(params);
            case "PROC_START" -> procStart(params);
            case "PROC_STOP" -> procStop(params);
            case "FILE_WRITE" -> fileWrite(params);
            case "FILE_COPY" -> fileCopy(params);
            case "FILE_MD5" -> FileOps.md5(requireText(params, "path"));
            case "JDK_SCAN" -> JdkScanner.scan(params.path("timeoutSec").asLong(270));
            case "LOG_TAIL" -> ProcessManager.tailLog(requireText(params, "installDir"),
                    params.path("lines").asInt(500));
            case "DIR_LIST" -> dirList(params);
            case "DIR_CREATE" -> dirCreate(params);
            case "FILE_DOWNLOAD" -> throw new IllegalArgumentException(
                    "FILE_DOWNLOAD 已废弃，平台改用 PUT /files");
            default -> throw new IllegalArgumentException("不支持的任务类型：" + type);
        };
        return new ExecResult(0, stdout == null ? "" : stdout, "");
    }

    private String dirTest(JsonNode payload) throws IOException {
        FileOps.ensureWritable(requireText(payload, "dir"));
        return "OK";
    }

    /**
     * 端口是否被监听：直接解析 /proc/net/tcp 与 tcp6，状态 0A 表示 LISTEN。
     * 不依赖 ss 命令，最小化系统上也能用。
     */
    private String portCheck(JsonNode payload) throws IOException {
        int port = payload.path("port").asInt(0);
        if (port <= 0) {
            throw new IOException("端口参数不合法");
        }
        String hexPort = String.format("%04X", port);
        for (String file : List.of("/proc/net/tcp", "/proc/net/tcp6")) {
            Path path = Path.of(file);
            if (!Files.isReadable(path)) {
                continue;
            }
            for (String line : Files.readAllLines(path)) {
                String trimmed = line.trim();
                if (trimmed.startsWith("sl") || trimmed.isEmpty()) {
                    continue;
                }
                String[] parts = trimmed.split("\\s+");
                if (parts.length < 4) {
                    continue;
                }
                String local = parts[1];
                String state = parts[3];
                int idx = local.lastIndexOf(':');
                if (idx > 0 && "0A".equalsIgnoreCase(state)
                        && hexPort.equalsIgnoreCase(local.substring(idx + 1))) {
                    return "OCCUPIED";
                }
            }
        }
        return "FREE";
    }

    private String diskFree(JsonNode payload) {
        // 安装目录可能还没建，逐级向上找到第一个存在的祖先，取它所在分区的剩余空间
        Path probe = Path.of(requireText(payload, "path")).toAbsolutePath().normalize();
        while (probe != null && !Files.exists(probe)) {
            probe = probe.getParent();
        }
        Path target = probe == null ? Path.of("/") : probe;
        long usableMb = target.toFile().getUsableSpace() / 1024 / 1024;
        return String.valueOf(usableMb);
    }

    private String procCheck(JsonNode payload) throws IOException {
        JsonNode dirs = payload.get("installDirs");
        if (dirs != null && dirs.isArray()) {
            List<String> lines = new ArrayList<>();
            for (JsonNode node : dirs) {
                String dir = node.asText();
                lines.add(dir + "|" + (ProcessManager.isRunning(dir) ? "RUNNING" : "STOPPED"));
            }
            return String.join("\n", lines);
        }
        String dir = requireText(payload, "installDir");
        return ProcessManager.isRunning(dir) ? "RUNNING" : "STOPPED";
    }

    private String procStart(JsonNode payload) throws IOException {
        Integer pid = ProcessManager.start(requireText(payload, "installDir"));
        return pid == null ? "" : String.valueOf(pid);
    }

    private String procStop(JsonNode payload) {
        boolean forced = ProcessManager.stop(requireText(payload, "installDir"),
                payload.path("graceSec").asInt(30));
        return forced ? "FORCED" : "STOPPED";
    }

    private String dirList(JsonNode payload) throws IOException {
        Path dir = Path.of(requireText(payload, "path"));
        if (!Files.isDirectory(dir)) {
            throw new IOException("目录不存在：" + dir);
        }
        StringBuilder sb = new StringBuilder();
        try (var stream = Files.list(dir)) {
            for (Path entry : stream.sorted().toList()) {
                String name = entry.getFileName().toString();
                sb.append(Files.isDirectory(entry) ? "D" : "F").append('\t').append(name).append('\n');
            }
        }
        return sb.toString();
    }

    private String dirCreate(JsonNode payload) throws IOException {
        Files.createDirectory(Path.of(requireText(payload, "path")));
        return "OK";
    }

    private String fileWrite(JsonNode payload) throws IOException {
        FileOps.write(requireText(payload, "path"), requireText(payload, "contentBase64"),
                payload.path("executable").asBoolean(false));
        return "OK";
    }

    private String fileCopy(JsonNode payload) throws IOException {
        FileOps.copy(requireText(payload, "from"), requireText(payload, "to"),
                payload.path("optional").asBoolean(false), payload.path("move").asBoolean(false));
        return "OK";
    }

    private static String requireText(JsonNode payload, String field) {
        JsonNode node = payload.get(field);
        if (node == null || node.asText().isBlank()) {
            throw new IllegalArgumentException("缺少参数 " + field);
        }
        return node.asText();
    }
}
