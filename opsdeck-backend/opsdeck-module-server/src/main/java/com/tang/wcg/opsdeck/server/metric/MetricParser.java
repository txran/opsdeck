package com.tang.wcg.opsdeck.server.metric;

import com.fasterxml.jackson.databind.JsonNode;
import com.tang.wcg.opsdeck.server.channel.ExecResult;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.List;

/**
 * 解析 SSH 采集命令的输出（技术设计 7.6）。
 * <p>
 * 输出格式由 {@link com.tang.wcg.opsdeck.server.channel.CommandTemplates#render} 决定：
 * <pre>
 * cpu  ...（第一次采样）
 * cpu  ...（隔 1 秒的第二次采样）
 * __MEM__
 * 总内存MB 已用MB
 * __DISK__
 * /dev/sda1 102400 30000 70000 30% /
 * __LOAD__
 * 0.10 0.20 0.30 1/234 5678
 * </pre>
 * 解析失败时对应字段留空，不抛异常：指标缺失不该让整轮采集失败。
 */
public final class MetricParser {

    /** 小于该容量的挂载点（如 efivarfs、小光盘、容器内的特殊挂载）不参与磁盘使用率统计 */
    private static final long MIN_DISK_MB = 100;

    private MetricParser() {
    }

    /** 解析 Agent GET /metrics 的 JSON（技术设计 7.6）。缺字段留 null，不抛异常。 */
    public static MetricSample parseAgent(JsonNode node) {
        if (node == null || node.isNull()) {
            return null;
        }
        return new MetricSample(
                decimal(node, "cpuUsage"),
                decimal(node, "memUsage"),
                longValue(node, "memTotalMb"),
                longValue(node, "memUsedMb"),
                decimal(node, "diskUsage"),
                longValue(node, "diskTotalMb"),
                longValue(node, "diskUsedMb"),
                node.hasNonNull("diskDetail") ? node.get("diskDetail").asText() : null,
                decimal(node, "load1m"),
                decimal(node, "load5m"),
                decimal(node, "load15m"),
                longValue(node, "netInKb"),
                longValue(node, "netOutKb")
        );
    }

    private static Long longValue(JsonNode node, String field) {
        JsonNode value = node.get(field);
        if (value == null || value.isNull() || !value.isNumber()) {
            return null;
        }
        return value.asLong();
    }

    private static BigDecimal decimal(JsonNode node, String field) {
        JsonNode value = node.get(field);
        if (value == null || value.isNull() || !value.isNumber()) {
            return null;
        }
        return value.decimalValue();
    }

    public static MetricSample parse(ExecResult result) {
        if (!result.isOk()) {
            return null;
        }
        String stdout = result.stdout();
        if (stdout == null || stdout.isBlank()) {
            return null;
        }
        String section = "CPU";
        List<String> cpuLines = new ArrayList<>();
        String memLine = null;
        List<MetricSample.DiskItem> disks = new ArrayList<>();
        String loadLine = null;

        for (String raw : stdout.split("\n")) {
            String line = raw.trim();
            if (line.isEmpty()) {
                continue;
            }
            if ("__MEM__".equals(line)) {
                section = "MEM";
                continue;
            }
            if ("__DISK__".equals(line)) {
                section = "DISK";
                continue;
            }
            if ("__LOAD__".equals(line)) {
                section = "LOAD";
                continue;
            }
            switch (section) {
                case "CPU" -> {
                    if (line.startsWith("cpu ")) {
                        cpuLines.add(line);
                    }
                }
                case "MEM" -> memLine = line;
                case "DISK" -> {
                    MetricSample.DiskItem item = parseDisk(line);
                    if (item != null) {
                        disks.add(item);
                    }
                }
                default -> loadLine = line;
            }
        }

        BigDecimal cpu = parseCpu(cpuLines);
        long[] mem = parseMem(memLine);
        BigDecimal memUsage = mem == null ? null : percent(mem[1], mem[0]);
        Long memTotalMb = mem == null ? null : mem[0];
        Long memUsedMb = mem == null ? null : mem[1];

        // 磁盘使用率 = 所有挂载点合计已用 / 合计总量；明细仍保留在 disk_detail
        long diskTotalSum = 0;
        long diskUsedSum = 0;
        for (MetricSample.DiskItem item : disks) {
            if (item.totalMb() > 0) {
                diskTotalSum += item.totalMb();
            }
            if (item.usedMb() > 0) {
                diskUsedSum += item.usedMb();
            }
        }
        BigDecimal diskUsage = diskTotalSum > 0 ? percent(diskUsedSum, diskTotalSum) : null;
        Long diskTotalMb = diskTotalSum > 0 ? diskTotalSum : null;
        Long diskUsedMb = diskTotalSum > 0 ? diskUsedSum : null;
        String diskDetail = toDiskJson(disks);
        BigDecimal[] load = parseLoad(loadLine);

        return new MetricSample(cpu, memUsage, memTotalMb, memUsedMb,
                diskUsage, diskTotalMb, diskUsedMb, diskDetail,
                load[0], load[1], load[2], null, null);
    }

    /** 用两次 /proc/stat 的差值算 CPU 使用率：非空闲时间 / 总时间 */
    private static BigDecimal parseCpu(List<String> cpuLines) {
        if (cpuLines.size() < 2) {
            return null;
        }
        long[] first = cpuCounters(cpuLines.get(0));
        long[] second = cpuCounters(cpuLines.get(1));
        if (first == null || second == null) {
            return null;
        }
        long total = 0;
        long idle = 0;
        for (int i = 0; i < first.length; i++) {
            total += Math.max(0, second[i] - first[i]);
            if (i == 3 || i == 4) {
                idle += Math.max(0, second[i] - first[i]);
            }
        }
        if (total <= 0) {
            return null;
        }
        return percent(total - idle, total);
    }

    private static long[] cpuCounters(String line) {
        String[] parts = line.trim().split("\\s+");
        if (parts.length < 8) {
            return null;
        }
        long[] values = new long[parts.length - 1];
        for (int i = 1; i < parts.length && i < 9; i++) {
            try {
                values[i - 1] = Long.parseLong(parts[i]);
            } catch (NumberFormatException e) {
                return null;
            }
        }
        return values;
    }

    /** free -m 的第二行：总内存 已用内存（MB） */
    private static long[] parseMem(String line) {
        if (line == null) {
            return null;
        }
        String[] parts = line.trim().split("\\s+");
        if (parts.length < 2) {
            return null;
        }
        try {
            long total = Long.parseLong(parts[0]);
            long used = Long.parseLong(parts[1]);
            return total <= 0 ? null : new long[]{total, used};
        } catch (NumberFormatException e) {
            return null;
        }
    }

    /** df -Pm 的一行：文件系统 总MB 已用MB 可用MB 使用率% 挂载点 */
    private static MetricSample.DiskItem parseDisk(String line) {
        String[] parts = line.trim().split("\\s+");
        if (parts.length < 6 || "Filesystem".equals(parts[0])) {
            return null;
        }
        try {
            String mount = String.join(" ", java.util.Arrays.copyOfRange(parts, 5, parts.length));
            if (mount.startsWith("/proc") || mount.startsWith("/sys") || mount.startsWith("/dev")) {
                return null;
            }
            long total = Long.parseLong(parts[1]);
            long used = Long.parseLong(parts[2]);
            long available = Long.parseLong(parts[3]);
            if (total < MIN_DISK_MB) {
                return null;
            }
            long base = used + available;
            if (base <= 0) {
                return null;
            }
            return new MetricSample.DiskItem(mount, total, used, percent(used, base));
        } catch (NumberFormatException e) {
            return null;
        }
    }

    private static BigDecimal[] parseLoad(String line) {
        BigDecimal[] result = new BigDecimal[]{null, null, null};
        if (line == null) {
            return result;
        }
        String[] parts = line.trim().split("\\s+");
        for (int i = 0; i < 3 && i < parts.length; i++) {
            try {
                result[i] = new BigDecimal(parts[i]);
            } catch (NumberFormatException ignored) {
                // 负载读不到不影响其他指标
            }
        }
        return result;
    }

    private static String toDiskJson(List<MetricSample.DiskItem> disks) {
        if (disks.isEmpty()) {
            return null;
        }
        StringBuilder sb = new StringBuilder("[");
        for (int i = 0; i < disks.size(); i++) {
            MetricSample.DiskItem item = disks.get(i);
            if (i > 0) {
                sb.append(',');
            }
            sb.append("{\"mount\":\"").append(escape(item.mount()))
                    .append("\",\"totalMb\":").append(item.totalMb())
                    .append(",\"usedMb\":").append(item.usedMb())
                    .append(",\"usage\":").append(item.usage() == null ? "null" : item.usage().toPlainString())
                    .append('}');
        }
        return sb.append(']').toString();
    }

    private static String escape(String text) {
        return text.replace("\\", "\\\\").replace("\"", "\\\"");
    }

    private static BigDecimal percent(long part, long total) {
        return BigDecimal.valueOf(part * 100.0 / total).setScale(2, RoundingMode.HALF_UP);
    }
}
