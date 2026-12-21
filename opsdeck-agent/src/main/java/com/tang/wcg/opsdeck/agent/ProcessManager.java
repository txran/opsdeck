package com.tang.wcg.opsdeck.agent;

import java.io.IOException;
import java.io.RandomAccessFile;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.TimeUnit;

/**
 * 进程管理（技术设计 7.5、7.7）。
 * <p>
 * 存活判断不只看进程号：还要核对 /proc/&lt;pid&gt;/cmdline 里含该实例的安装目录，
 * 避免进程号被系统复用后误判为「还在跑」。
 * <p>
 * 启动用 start.sh，脚本里带 nohup 与后台符号，进程会脱离 Agent。这样 Agent 升级重启不会带走业务进程。
 */
public final class ProcessManager {

    private ProcessManager() {
    }

    /** 读取 .work/app.pid 里的进程号 */
    public static Integer readPid(String installDir) {
        Path pidFile = Path.of(installDir, ".work", "app.pid");
        if (!Files.isRegularFile(pidFile)) {
            return null;
        }
        try {
            String text = Files.readString(pidFile).trim();
            return text.isEmpty() ? null : Integer.valueOf(text.split("\\s+")[0]);
        } catch (Exception e) {
            return null;
        }
    }

    /** 进程是否存活且命令行包含安装目录 */
    public static boolean isRunning(String installDir) {
        Integer pid = readPid(installDir);
        if (pid == null) {
            return false;
        }
        if (!ProcessHandle.of(pid).map(ProcessHandle::isAlive).orElse(false)) {
            return false;
        }
        String cmdline = readCmdline(pid);
        if (cmdline.isBlank()) {
            // 命令行读不到（跨用户、受限环境）时，pid 文件是我们自己写的、进程也还活着，按存活处理
            return true;
        }
        // cmdline 里的参数分隔符是 \0，去掉后按空格包含判断即可
        String flattened = cmdline.replace('\0', ' ');
        return flattened.contains(installDir + "/") || flattened.contains(installDir + " ");
    }

    /**
     * 读取进程命令行。优先用 JDK 的 ProcessHandle（Linux 与 macOS 都支持），
     * 拿不到再退回 /proc/&lt;pid&gt;/cmdline，避免把探活绑死在 Linux 上。
     */
    private static String readCmdline(long pid) {
        String fromJdk = ProcessHandle.of(pid)
                .flatMap(handle -> handle.info().commandLine())
                .orElse("");
        if (!fromJdk.isBlank()) {
            return fromJdk;
        }
        try {
            byte[] bytes = Files.readAllBytes(Path.of("/proc", String.valueOf(pid), "cmdline"));
            return new String(bytes, StandardCharsets.UTF_8);
        } catch (Exception e) {
            return "";
        }
    }

    /** 执行 .work/start.sh，返回脚本写出的进程号 */
    public static Integer start(String installDir) throws IOException {
        Path dir = Path.of(installDir);
        Path script = dir.resolve(".work/start.sh");
        if (!Files.isRegularFile(script)) {
            throw new IOException("启动脚本不存在：" + script);
        }
        Process process = new ProcessBuilder("sh", script.toString())
                .directory(dir.toFile())
                .redirectOutput(ProcessBuilder.Redirect.DISCARD)
                .redirectError(ProcessBuilder.Redirect.DISCARD)
                .start();
        // 脚本只是后台拉起 java 并写 pid，很快结束；给 10 秒兜底
        try {
            if (!process.waitFor(10, TimeUnit.SECONDS)) {
                process.destroyForcibly();
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            process.destroyForcibly();
        }
        sleep(1000);
        return readPid(installDir);
    }

    /**
     * 优雅停机：先 SIGTERM，等待 graceSec，超时 SIGKILL。
     *
     * @return true 表示被强制结束
     */
    public static boolean stop(String installDir, int graceSec) {
        Integer pid = readPid(installDir);
        if (pid == null || ProcessHandle.of(pid).map(ProcessHandle::isAlive).orElse(false) == false) {
            deletePidFile(installDir);
            return false;
        }
        Optional<ProcessHandle> handle = ProcessHandle.of(pid);
        handle.ifPresent(ProcessHandle::destroy);
        long deadline = System.currentTimeMillis() + Math.max(1, graceSec) * 1000L;
        while (System.currentTimeMillis() < deadline) {
            if (handle.map(h -> !h.isAlive()).orElse(true)) {
                deletePidFile(installDir);
                return false;
            }
            sleep(500);
        }
        boolean forced = false;
        if (handle.map(ProcessHandle::isAlive).orElse(false)) {
            handle.ifPresent(ProcessHandle::destroyForcibly);
            forced = true;
        }
        deletePidFile(installDir);
        return forced;
    }

    /** 读取日志尾部若干行；从文件末尾往前读，避免把整个日志读进内存 */
    public static String tailLog(String installDir, int lines) {
        Path log = Path.of(installDir, ".work", "logs", "stdout.log");
        if (!Files.isRegularFile(log)) {
            return "";
        }
        int want = Math.max(1, lines);
        try (RandomAccessFile file = new RandomAccessFile(log.toFile(), "r")) {
            long length = file.length();
            if (length == 0) {
                return "";
            }
            int chunk = 8192;
            long position = length;
            StringBuilder sb = new StringBuilder();
            int newlines = 0;
            while (position > 0 && newlines <= want) {
                int readSize = (int) Math.min(chunk, position);
                position -= readSize;
                file.seek(position);
                byte[] buffer = new byte[readSize];
                file.readFully(buffer);
                String text = new String(buffer, StandardCharsets.UTF_8);
                sb.insert(0, text);
                for (int i = 0; i < text.length(); i++) {
                    if (text.charAt(i) == '\n') {
                        newlines++;
                    }
                }
            }
            List<String> all = new ArrayList<>(List.of(sb.toString().split("\n", -1)));
            int from = Math.max(0, all.size() - want);
            return String.join("\n", all.subList(from, all.size()));
        } catch (Exception e) {
            return "读取日志失败：" + e.getMessage();
        }
    }

    private static void deletePidFile(String installDir) {
        try {
            Files.deleteIfExists(Path.of(installDir, ".work", "app.pid"));
        } catch (IOException ignored) {
            // pid 文件删不掉不影响状态判断
        }
    }

    private static void sleep(long millis) {
        try {
            Thread.sleep(millis);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }
}
