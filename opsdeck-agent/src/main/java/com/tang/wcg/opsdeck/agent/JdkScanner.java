package com.tang.wcg.opsdeck.agent;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.FileVisitResult;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.SimpleFileVisitor;
import java.nio.file.attribute.BasicFileAttributes;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.TimeUnit;

/**
 * JDK 扫描（技术设计 7.8）。
 * <p>
 * 全盘查找 bin/java，跳过伪文件系统与网络挂载点；逐个执行 -version 取版本首行。
 * 输出格式与 SSH 模式完全一致：每行「真实路径|版本首行」，平台只解析一种格式。
 */
public final class JdkScanner {

    /** 最多返回的候选数：执行 java -version 有成本，正常服务器不会装这么多 */
    private static final int MAX_RESULTS = 30;
    /** 遍历的目录数上限，防止在超大文件系统上跑太久 */
    private static final int MAX_VISITED_DIRS = 200_000;
    private static final Set<String> SKIP_ROOTS = Set.of("proc", "sys", "dev", "run", "net", "boot");

    private JdkScanner() {
    }

    public static String scan(long timeoutSec) {
        long deadline = System.currentTimeMillis() + Math.max(1, timeoutSec) * 1000L;
        List<Path> candidates = findJavaBinaries(deadline);
        StringBuilder sb = new StringBuilder();
        for (Path candidate : candidates) {
            if (System.currentTimeMillis() > deadline) {
                break;
            }
            String version = readVersion(candidate);
            sb.append(candidate).append('|').append(version).append('\n');
        }
        return sb.toString();
    }

    private static List<Path> findJavaBinaries(long deadline) {
        Set<Path> result = new LinkedHashSet<>();
        List<Path> roots = new ArrayList<>();
        for (Path root : java.io.File.listRoots()[0].toPath().getFileSystem().getRootDirectories()) {
            roots.add(root);
        }
        for (Path root : roots) {
            try {
                Files.walkFileTree(root, new SimpleFileVisitor<>() {
                    private int visitedDirs;

                    @Override
                    public FileVisitResult preVisitDirectory(Path dir, BasicFileAttributes attrs) {
                        if (System.currentTimeMillis() > deadline || visitedDirs++ > MAX_VISITED_DIRS
                                || result.size() >= MAX_RESULTS) {
                            return FileVisitResult.TERMINATE;
                        }
                        Path name = dir.getFileName();
                        if (name != null && dir.getParent() != null && SKIP_ROOTS.contains(name.toString())) {
                            return FileVisitResult.SKIP_SUBTREE;
                        }
                        // 跳过网络与特殊挂载：容器环境里这一层最常见
                        if (dir.toString().startsWith("/proc") || dir.toString().startsWith("/sys")
                                || dir.toString().startsWith("/dev") || dir.toString().startsWith("/run")) {
                            return FileVisitResult.SKIP_SUBTREE;
                        }
                        return FileVisitResult.CONTINUE;
                    }

                    @Override
                    public FileVisitResult visitFile(Path file, BasicFileAttributes attrs) {
                        if (file.getFileName() != null && "java".equals(file.getFileName().toString())
                                && file.getParent() != null && "bin".equals(file.getParent().getFileName() == null
                                ? "" : file.getParent().getFileName().toString())
                                && Files.isRegularFile(file) && Files.isExecutable(file)) {
                            result.add(file.toAbsolutePath().normalize());
                        }
                        return result.size() >= MAX_RESULTS ? FileVisitResult.TERMINATE : FileVisitResult.CONTINUE;
                    }

                    @Override
                    public FileVisitResult visitFileFailed(Path file, IOException exc) {
                        // 权限不足的目录直接跳过
                        return FileVisitResult.CONTINUE;
                    }
                });
            } catch (IOException e) {
                Log.warn("遍历 " + root + " 失败：" + e.getMessage());
            }
        }
        return new ArrayList<>(result);
    }

    /** 执行 <java> -version，取第一行（版本信息输出到 stderr，需要合并） */
    private static String readVersion(Path javaBin) {
        try {
            Process process = new ProcessBuilder(javaBin.toString(), "-version")
                    .redirectErrorStream(true)
                    .start();
            String first;
            try (BufferedReader reader = new BufferedReader(
                    new InputStreamReader(process.getInputStream(), StandardCharsets.UTF_8))) {
                first = reader.readLine();
            }
            if (!process.waitFor(10, TimeUnit.SECONDS)) {
                process.destroyForcibly();
            }
            return first == null ? "unknown" : first.trim();
        } catch (Exception e) {
            return "unknown";
        }
    }
}
