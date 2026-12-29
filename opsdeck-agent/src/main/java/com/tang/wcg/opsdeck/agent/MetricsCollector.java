package com.tang.wcg.opsdeck.agent;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;

import java.io.File;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;

/**
 * 指标采集（技术设计 7.6）。优先直接读 /proc，不依赖外部命令，Agent 才能在最小化系统上运行；
 * 没有 /proc 的环境（macOS、部分容器）退回 JDK 的 OperatingSystemMXBean，保证指标不断档。
 */
public final class MetricsCollector {

    private static final ObjectMapper JSON = new ObjectMapper();

    /** 小于该容量的挂载点不参与磁盘使用率统计，避免微小挂载点抢占「最满磁盘」 */
    private static final long MIN_DISK_MB = 100;

    /** 伪文件系统，不计入磁盘使用率 */
    private static final Set<String> PSEUDO_FS = Set.of(
            "proc", "sysfs", "devtmpfs", "devpts", "tmpfs", "cgroup", "cgroup2",
            "securityfs", "debugfs", "tracefs", "pstore", "bpf", "mqueue", "hugetlbfs",
            "configfs", "fusectl", "autofs", "binfmt_misc", "rpc_pipefs", "nsfs", "squashfs");

    private MetricsCollector() {
    }

    public static ObjectNode collect() {
        ObjectNode node = JSON.createObjectNode();
        double cpu = cpuUsage();
        if (cpu >= 0) {
            node.put("cpuUsage", round(cpu));
        }
        double[] mem = memUsage();
        if (mem[0] >= 0) {
            node.put("memUsage", round(mem[0]));
        }
        if (mem[1] >= 0) {
            node.put("memTotalMb", (long) mem[1]);
        }
        if (mem[2] >= 0) {
            node.put("memUsedMb", (long) mem[2]);
        }
        List<DiskItem> disks = disks();
        if (!disks.isEmpty()) {
            // 磁盘使用率 = 所有挂载点合计已用 / 合计总量
            long totalMb = 0;
            long usedMb = 0;
            for (DiskItem item : disks) {
                totalMb += item.totalMb;
                usedMb += item.usedMb;
            }
            if (totalMb > 0) {
                node.put("diskUsage", round(usedMb * 100.0 / totalMb));
                node.put("diskTotalMb", totalMb);
                node.put("diskUsedMb", usedMb);
            }
            node.put("diskDetail", diskDetailJson(disks));
        }
        double[] load = loadAverage();
        if (load[0] >= 0) {
            node.put("load1m", round(load[0]));
        }
        if (load[1] >= 0) {
            node.put("load5m", round(load[1]));
        }
        if (load[2] >= 0) {
            node.put("load15m", round(load[2]));
        }
        return node;
    }

    /** 两次读取 /proc/stat，用差值算 CPU 使用率 */
    private static double cpuUsage() {
        long[] first = readCpuCounters();
        if (first == null) {
            return cpuUsageFromJdk();
        }
        try {
            Thread.sleep(1000);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return -1;
        }
        long[] second = readCpuCounters();
        if (second == null) {
            return cpuUsageFromJdk();
        }
        long total = 0;
        long idle = 0;
        for (int i = 0; i < first.length; i++) {
            long diff = Math.max(0, second[i] - first[i]);
            total += diff;
            if (i == 3 || i == 4) {
                idle += diff;
            }
        }
        return total <= 0 ? -1 : (total - idle) * 100.0 / total;
    }

    /** 没有 /proc 的机器（macOS、部分容器）用 JDK 自带的系统指标兜底 */
    private static double cpuUsageFromJdk() {
        com.sun.management.OperatingSystemMXBean bean = osBean();
        if (bean == null) {
            return -1;
        }
        double load = bean.getCpuLoad();
        return load < 0 ? -1 : load * 100.0;
    }

    private static long[] readCpuCounters() {
        try {
            Path stat = Path.of("/proc/stat");
            if (!Files.isReadable(stat)) {
                return null;
            }
            for (String line : Files.readAllLines(stat)) {
                if (line.startsWith("cpu ")) {
                    String[] parts = line.trim().split("\\s+");
                    long[] values = new long[Math.min(8, parts.length - 1)];
                    for (int i = 1; i <= values.length; i++) {
                        values[i - 1] = Long.parseLong(parts[i]);
                    }
                    return values;
                }
            }
        } catch (Exception e) {
            return null;
        }
        return null;
    }

    /** 返回 [使用率, 总量MB, 已用MB]，读取失败对应项为 -1 */
    private static double[] memUsage() {
        try {
            Path meminfo = Path.of("/proc/meminfo");
            if (!Files.isReadable(meminfo)) {
                return memUsageFromJdk();
            }
            long totalKb = -1;
            long availableKb = -1;
            for (String line : Files.readAllLines(meminfo)) {
                if (line.startsWith("MemTotal:")) {
                    totalKb = parseKb(line);
                } else if (line.startsWith("MemAvailable:")) {
                    availableKb = parseKb(line);
                }
                if (totalKb > 0 && availableKb >= 0) {
                    break;
                }
            }
            if (totalKb > 0 && availableKb >= 0) {
                long usedKb = totalKb - availableKb;
                return new double[]{
                        usedKb * 100.0 / totalKb,
                        totalKb / 1024.0,
                        usedKb / 1024.0
                };
            }
        } catch (Exception ignored) {
            // 落到下面用 JDK 指标
        }
        return memUsageFromJdk();
    }

    private static double[] memUsageFromJdk() {
        com.sun.management.OperatingSystemMXBean bean = osBean();
        if (bean == null) {
            return new double[]{-1, -1, -1};
        }
        long total = bean.getTotalMemorySize();
        long free = bean.getFreeMemorySize();
        if (total <= 0 || free < 0) {
            return new double[]{-1, -1, -1};
        }
        long used = total - free;
        return new double[]{
                used * 100.0 / total,
                total / 1024.0 / 1024.0,
                used / 1024.0 / 1024.0
        };
    }

    private static com.sun.management.OperatingSystemMXBean osBean() {
        java.lang.management.OperatingSystemMXBean bean =
                java.lang.management.ManagementFactory.getOperatingSystemMXBean();
        return bean instanceof com.sun.management.OperatingSystemMXBean extended ? extended : null;
    }

    private static long parseKb(String line) {
        String digits = line.replaceAll("[^0-9]", "");
        return digits.isEmpty() ? -1 : Long.parseLong(digits);
    }

    private static List<DiskItem> disks() {
        List<DiskItem> result = new ArrayList<>();
        try {
            Path mounts = Path.of("/proc/mounts");
            if (!Files.isReadable(mounts)) {
                return rootDisks();
            }
            for (String line : Files.readAllLines(mounts)) {
                String[] parts = line.trim().split("\\s+");
                if (parts.length < 3) {
                    continue;
                }
                String mountPoint = parts[1].replace("\\040", " ");
                String fsType = parts[2];
                if (PSEUDO_FS.contains(fsType)
                        || mountPoint.startsWith("/proc") || mountPoint.startsWith("/sys") || mountPoint.startsWith("/dev")) {
                    continue;
                }
                File dir = new File(mountPoint);
                long total = dir.getTotalSpace();
                long usable = dir.getUsableSpace();
                if (total < MIN_DISK_MB * 1024L * 1024L) {
                    continue;
                }
                long used = total - usable;
                long base = used + usable;
                double usage = base <= 0 ? 0 : used * 100.0 / base;
                result.add(new DiskItem(mountPoint, total / 1024 / 1024, used / 1024 / 1024, usage));
            }
        } catch (Exception ignored) {
            // 解析失败返回已收集的部分
        }
        return result;
    }

    private static double[] loadAverage() {
        try {
            Path loadavg = Path.of("/proc/loadavg");
            if (!Files.isReadable(loadavg)) {
                return loadFromJdk();
            }
            String[] parts = Files.readString(loadavg).trim().split("\\s+");
            if (parts.length < 3) {
                return loadFromJdk();
            }
            return new double[]{Double.parseDouble(parts[0]), Double.parseDouble(parts[1]),
                    Double.parseDouble(parts[2])};
        } catch (Exception e) {
            return loadFromJdk();
        }
    }

    /** JDK 只给 1 分钟负载，另外两个留空而不是硬凑数 */
    private static double[] loadFromJdk() {
        double one = java.lang.management.ManagementFactory.getOperatingSystemMXBean().getSystemLoadAverage();
        return one < 0 ? new double[]{-1, -1, -1} : new double[]{one, -1, -1};
    }

    /** 没有 /proc/mounts 时用文件系统根目录兜底 */
    private static List<DiskItem> rootDisks() {
        List<DiskItem> result = new ArrayList<>();
        for (File root : File.listRoots()) {
            long total = root.getTotalSpace();
            long usable = root.getUsableSpace();
            if (total < MIN_DISK_MB * 1024L * 1024L) {
                continue;
            }
            long used = total - usable;
            double usage = used * 100.0 / total;
            result.add(new DiskItem(root.getAbsolutePath(), total / 1024 / 1024, used / 1024 / 1024, usage));
        }
        return result;
    }

    private static String diskDetailJson(List<DiskItem> disks) {
        StringBuilder sb = new StringBuilder("[");
        for (int i = 0; i < disks.size(); i++) {
            DiskItem item = disks.get(i);
            if (i > 0) {
                sb.append(',');
            }
            sb.append("{\"mount\":\"").append(item.mount.replace("\\", "\\\\").replace("\"", "\\\""))
                    .append("\",\"totalMb\":").append(item.totalMb)
                    .append(",\"usedMb\":").append(item.usedMb)
                    .append(",\"usage\":").append(round(item.usage))
                    .append('}');
        }
        return sb.append(']').toString();
    }

    private static double round(double value) {
        return Math.round(value * 100.0) / 100.0;
    }

    private record DiskItem(String mount, long totalMb, long usedMb, double usage) {
    }
}
