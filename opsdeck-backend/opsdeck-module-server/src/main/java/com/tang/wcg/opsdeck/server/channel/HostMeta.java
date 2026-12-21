package com.tang.wcg.opsdeck.server.channel;

import lombok.extern.slf4j.Slf4j;

import java.util.Locale;

/**
 * SSH 纳管/探活采集到的主机信息快照（操作系统、CPU 架构与核数）。
 */
@Slf4j
public record HostMeta(String osName, String cpuArch, Integer cpuCores) {

    /** 解析 {@link RemoteCommand.SystemInfo} 输出：一行 `arch|os|cores` */
    public static HostMeta parse(ExecResult result) {
        if (result == null || !result.isOk() || result.stdout() == null) {
            return null;
        }
        String line = result.stdout().lines().findFirst().orElse("").trim();
        if (line.isEmpty()) {
            return null;
        }
        String[] parts = line.split("\\|", 3);
        if (parts.length < 3) {
            return null;
        }
        String arch = normalizeArch(parts[0].trim());
        String os = parts[1].trim();
        Integer cores = null;
        try {
            int parsed = Integer.parseInt(parts[2].trim());
            if (parsed > 0) {
                cores = parsed;
            }
        } catch (NumberFormatException e) {
            log.debug("主机 CPU 核数解析失败：{}", parts[2]);
        }
        return new HostMeta(os.isEmpty() ? null : os,
                arch.isEmpty() ? null : arch, cores);
    }

    static String normalizeArch(String arch) {
        String lower = arch == null ? "" : arch.trim().toLowerCase(Locale.ROOT);
        return switch (lower) {
            case "amd64", "x86_64" -> "x86_64";
            case "arm64", "aarch64" -> "aarch64";
            default -> lower;
        };
    }
}
