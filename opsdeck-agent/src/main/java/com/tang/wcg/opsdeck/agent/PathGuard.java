package com.tang.wcg.opsdeck.agent;

import java.nio.file.Path;
import java.util.List;

/**
 * 路径白名单校验（技术设计 7.2、7.12）。
 * <p>
 * `/files` 与文件类 `/exec` 任务共用同一套规则：拒绝相对路径、NUL 与 `..`；
 * `allowRoots` 非空时还要求规范化后的路径位于某个根目录下。
 */
public final class PathGuard {

    private PathGuard() {
    }

    public static boolean allowed(String path, List<String> roots) {
        if (path == null || path.isBlank() || !path.startsWith("/") || path.contains("\0")) {
            return false;
        }
        for (String part : path.split("/")) {
            if ("..".equals(part)) {
                return false;
            }
        }
        if (roots == null || roots.isEmpty()) {
            return true;
        }
        String normalized = Path.of(path).normalize().toString();
        for (String root : roots) {
            if (root == null || root.isBlank()) {
                continue;
            }
            String prefix = Path.of(root).normalize().toString();
            if (normalized.equals(prefix) || normalized.startsWith(prefix + "/")) {
                return true;
            }
        }
        return false;
    }
}
