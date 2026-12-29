package com.tang.wcg.opsdeck.agent;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;

import java.io.IOException;
import java.net.InetAddress;
import java.net.NetworkInterface;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Collections;
import java.util.Locale;

/**
 * 主机信息，注册时上报（技术设计 7.2）。
 */
public final class HostInfo {

    public static final String VERSION = "1.0.0";
    private static final ObjectMapper JSON = new ObjectMapper();

    private HostInfo() {
    }

    public static ObjectNode collect() {
        ObjectNode node = JSON.createObjectNode();
        node.put("hostname", hostname());
        node.put("hostIp", localIp());
        node.put("osName", osName());
        node.put("cpuArch", arch());
        node.put("cpuCores", Runtime.getRuntime().availableProcessors());
        node.put("memTotalMb", memTotalMb());
        node.put("diskTotalMb", diskTotalMb());
        node.put("agentVersion", VERSION);
        node.put("homeDir", homeDir());
        return node;
    }

    public static String hostname() {
        try {
            return InetAddress.getLocalHost().getHostName();
        } catch (Exception e) {
            String env = System.getenv("HOSTNAME");
            return env == null || env.isBlank() ? "unknown" : env;
        }
    }

    /** 取第一个非回环的 IPv4 地址 */
    public static String localIp() {
        try {
            for (NetworkInterface nif : Collections.list(NetworkInterface.getNetworkInterfaces())) {
                if (nif.isLoopback() || !nif.isUp()) {
                    continue;
                }
                for (InetAddress address : Collections.list(nif.getInetAddresses())) {
                    if (address.getAddress().length == 4 && !address.isLoopbackAddress()) {
                        return address.getHostAddress();
                    }
                }
            }
        } catch (Exception e) {
            // 取不到就用回环地址，平台允许之后手工改
        }
        return "127.0.0.1";
    }

    /** 统一成平台使用的两种架构名，与安装包一致 */
    public static String arch() {
        String arch = System.getProperty("os.arch", "").toLowerCase(Locale.ROOT);
        if (arch.equals("amd64") || arch.equals("x86_64")) {
            return "x86_64";
        }
        if (arch.equals("aarch64") || arch.equals("arm64")) {
            return "aarch64";
        }
        return arch;
    }

    public static String osName() {
        String name = System.getProperty("os.name", "Linux");
        String version = System.getProperty("os.version", "");
        return version.isBlank() ? name : name + " " + version;
    }

    public static long memTotalMb() {
        try {
            Path meminfo = Path.of("/proc/meminfo");
            if (Files.isReadable(meminfo)) {
                for (String line : Files.readAllLines(meminfo)) {
                    if (line.startsWith("MemTotal:")) {
                        String value = line.replaceAll("[^0-9]", "");
                        return Long.parseLong(value) / 1024;
                    }
                }
            }
        } catch (Exception ignored) {
            // 读不到返回 0，平台会显示为未知
        }
        return 0;
    }

    public static long diskTotalMb() {
        return java.io.File.listRoots().length == 0 ? 0
                : java.io.File.listRoots()[0].getTotalSpace() / 1024 / 1024;
    }

    /** Agent 运行用户的主目录，平台默认把实例安装目录放在 {homeDir}/.opsdeck */
    public static String homeDir() {
        String home = System.getProperty("user.home");
        if (home == null || home.isBlank()) {
            home = System.getenv("HOME");
        }
        return home == null ? "" : home;
    }

    /** 便于测试时打印 */
    public static String describe() {
        return hostname() + "(" + localIp() + ") " + osName() + " " + arch()
                + " cores=" + Runtime.getRuntime().availableProcessors();
    }

    static void ensureReadable(Path path) throws IOException {
        if (!Files.isReadable(path)) {
            throw new IOException("无法读取 " + path);
        }
    }
}
