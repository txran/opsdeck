package com.tang.wcg.opsdeck.server.jdk;

import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.tang.wcg.opsdeck.common.config.ExecutorConfig;
import com.tang.wcg.opsdeck.common.config.OpsdeckProperties;
import com.tang.wcg.opsdeck.common.exception.BizException;
import com.tang.wcg.opsdeck.common.util.PathUtil;
import com.tang.wcg.opsdeck.server.channel.ExecResult;
import com.tang.wcg.opsdeck.server.channel.RemoteChannel;
import com.tang.wcg.opsdeck.server.channel.RemoteChannelFactory;
import com.tang.wcg.opsdeck.server.channel.RemoteCommand;
import com.tang.wcg.opsdeck.server.manage.Server;
import com.tang.wcg.opsdeck.server.manage.ServerErrorCode;
import com.tang.wcg.opsdeck.server.manage.ServerMapper;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * JDK 扫描与选择（PRD FR-04、技术设计 7.8）。
 * <p>
 * 扫描结果不再落独立表：按主版本归位写入 opsdeck_server 的 jdk{8,11,17,21}_home 四列
 * （值统一为 JAVA_HOME）。本次未扫到的主版本列置空；默认主版本失效时一并清空。
 */
@Slf4j
@Service
public class JdkScanService {

    /** openjdk version "17.0.11" 2024-04-16 / java version "1.8.0_392" */
    private static final Pattern VERSION_PATTERN = Pattern.compile("version \"([^\"]+)\"");
    private static final int MAX_KEEP = 200;
    private static final int[] SUPPORTED_MAJORS = {8, 11, 17, 21};

    private final ServerMapper serverMapper;
    private final RemoteChannelFactory channelFactory;
    private final OpsdeckProperties properties;
    private final ThreadPoolTaskExecutor executor;

    /** 扫描进度，只保存在内存里：平台重启后状态归零，重新扫描即可 */
    private final Map<Long, ScanState> states = new ConcurrentHashMap<>();

    public JdkScanService(ServerMapper serverMapper,
                          RemoteChannelFactory channelFactory,
                          OpsdeckProperties properties,
                          @Qualifier(ExecutorConfig.REMOTE_JOB_EXECUTOR) ThreadPoolTaskExecutor executor) {
        this.serverMapper = serverMapper;
        this.channelFactory = channelFactory;
        this.properties = properties;
        this.executor = executor;
    }

    /**
     * 服务器新增或 Agent 注册成功后自动扫描一次（PRD FR-01、FR-02）。
     * 放在事务提交之后执行，否则异步线程读不到刚写入的服务器记录。
     */
    @org.springframework.transaction.event.TransactionalEventListener(
            phase = org.springframework.transaction.event.TransactionPhase.AFTER_COMMIT,
            fallbackExecution = true)
    public void onServerRegistered(com.tang.wcg.opsdeck.server.manage.ServerRegisteredEvent event) {
        try {
            scan(event.serverId());
        } catch (Exception e) {
            log.warn("自动触发 JDK 扫描失败 serverId={}：{}", event.serverId(), e.getMessage());
        }
    }

    /** 触发扫描。已在扫描中时直接返回当前状态，不重复启动。 */
    public ScanState scan(Long serverId) {
        Server server = getServer(serverId);
        if (!server.isApp()) {
            throw BizException.paramError("制品库服务器不执行 JDK 扫描");
        }
        ScanState current = states.get(serverId);
        if (current != null && current.running()) {
            return current;
        }
        ScanState started = ScanState.started();
        states.put(serverId, started);
        executor.execute(() -> doScan(server));
        return started;
    }

    public ScanState state(Long serverId) {
        return states.getOrDefault(serverId, ScanState.idle());
    }

    /** 服务器可用的四个 JDK 主版本；未配置的路径为空 */
    public List<JdkView> list(Long serverId) {
        Server server = getServer(serverId);
        List<JdkView> result = new ArrayList<>(SUPPORTED_MAJORS.length);
        for (int major : SUPPORTED_MAJORS) {
            String home = server.jdkHome(major);
            boolean configured = home != null && !home.isBlank();
            boolean isDefault = server.getDefaultJdkMajor() != null && server.getDefaultJdkMajor() == major;
            result.add(new JdkView(major, configured ? home : null, configured, isDefault));
        }
        return result;
    }

    /** 设为默认 JDK：只允许选已配置的主版本 */
    public void setDefault(Long serverId, int major) {
        Server server = getServer(serverId);
        if (!isSupportedMajor(major)) {
            throw BizException.paramError("默认 JDK 主版本只能是 8/11/17/21");
        }
        String home = server.jdkHome(major);
        if (home == null || home.isBlank()) {
            throw BizException.paramError("该服务器未配置 JDK " + major
                    + "，请先扫描并确认对应路径");
        }
        serverMapper.update(null, Wrappers.<Server>lambdaUpdate()
                .eq(Server::getId, serverId)
                .set(Server::getDefaultJdkMajor, major));
    }

    private void doScan(Server server) {
        LocalDateTime startedAt = LocalDateTime.now().withNano(0);
        try (RemoteChannel channel = channelFactory.open(server)) {
            channel.connect();
            ExecResult result = channel.execute(new RemoteCommand.JdkScan(
                    properties.getSsh().getJdkScanTimeoutSec() - 10L));
            List<ParsedJdk> found = parse(result.stdout());
            int configured = writeColumns(server, found);
            if (found.isEmpty()) {
                states.put(server.getId(), ScanState.failed(startedAt,
                        ServerErrorCode.JDK_NOT_FOUND.getMessage()));
                return;
            }
            states.put(server.getId(), ScanState.done(startedAt, found.size(), configured,
                    result.timedOut() ? "扫描超时，结果可能不完整" : null));
        } catch (BizException e) {
            states.put(server.getId(), ScanState.failed(startedAt, e.getMessage()));
        } catch (Exception e) {
            log.warn("JDK 扫描失败 serverId={}：{}", server.getId(), e.getMessage());
            states.put(server.getId(), ScanState.failed(startedAt, "扫描失败：" + e.getMessage()));
        }
    }

    /** 按主版本写入四列；同一主版本取扫描到的第一条。返回实际配置的主版本数。 */
    private int writeColumns(Server server, List<ParsedJdk> found) {
        Map<Integer, ParsedJdk> byMajor = new LinkedHashMap<>();
        for (ParsedJdk jdk : found) {
            if (isSupportedMajor(jdk.major())) {
                byMajor.putIfAbsent(jdk.major(), jdk);
            }
        }
        LambdaUpdateWrapper<Server> update = Wrappers.<Server>lambdaUpdate()
                .eq(Server::getId, server.getId());
        int configured = 0;
        for (int major : SUPPORTED_MAJORS) {
            ParsedJdk jdk = byMajor.get(major);
            String home = jdk == null ? null : PathUtil.javaHome(jdk.path());
            if (home != null) {
                configured++;
            }
            switch (major) {
                case 8 -> update.set(Server::getJdk8Home, home);
                case 11 -> update.set(Server::getJdk11Home, home);
                case 17 -> update.set(Server::getJdk17Home, home);
                case 21 -> update.set(Server::getJdk21Home, home);
                default -> {
                }
            }
        }
        if (server.getDefaultJdkMajor() != null && !byMajor.containsKey(server.getDefaultJdkMajor())) {
            update.set(Server::getDefaultJdkMajor, null);
        }
        serverMapper.update(null, update);
        return configured;
    }

    /**
     * 解析「真实路径|版本首行」。兼容 Agent 输出与 SSH 输出；
     * 路径去重，同一路径多次出现只保留一条。
     */
    private List<ParsedJdk> parse(String stdout) {
        if (stdout == null || stdout.isBlank()) {
            return List.of();
        }
        Map<String, ParsedJdk> byPath = new LinkedHashMap<>();
        for (String line : stdout.split("\n")) {
            String text = line.trim();
            if (text.isEmpty() || !text.contains("|")) {
                continue;
            }
            int idx = text.indexOf('|');
            String path = text.substring(0, idx).trim();
            String versionLine = text.substring(idx + 1).trim();
            if (!path.startsWith("/") || (path.endsWith("/bin/java") && path.contains(".."))) {
                continue;
            }
            String version = extractVersion(versionLine);
            int major = majorOf(version);
            byPath.putIfAbsent(path, new ParsedJdk(path, version, major, vendorOf(versionLine)));
            if (byPath.size() >= MAX_KEEP) {
                break;
            }
        }
        return new ArrayList<>(byPath.values());
    }

    private Server getServer(Long serverId) {
        Server server = serverMapper.selectById(serverId);
        if (server == null) {
            throw new BizException(ServerErrorCode.SERVER_NOT_FOUND);
        }
        return server;
    }

    private static boolean isSupportedMajor(int major) {
        return major == 8 || major == 11 || major == 17 || major == 21;
    }

    static String extractVersion(String versionLine) {
        Matcher matcher = VERSION_PATTERN.matcher(versionLine == null ? "" : versionLine);
        return matcher.find() ? matcher.group(1) : "unknown";
    }

    /** 1.8.0_392 → 8；17.0.11 → 17；11.0.20 → 11 */
    static int majorOf(String version) {
        if (version == null || version.isEmpty() || "unknown".equals(version)) {
            return 0;
        }
        String[] parts = version.split("[.\\-_]");
        try {
            if (parts.length > 1 && "1".equals(parts[0])) {
                return Integer.parseInt(parts[1]);
            }
            return Integer.parseInt(parts[0].replaceAll("[^0-9]", ""));
        } catch (NumberFormatException e) {
            return 0;
        }
    }

    static String vendorOf(String versionLine) {
        if (versionLine == null) {
            return null;
        }
        String lower = versionLine.toLowerCase(java.util.Locale.ROOT);
        if (lower.contains("openjdk")) {
            return "OpenJDK";
        }
        if (lower.contains("java(tm)") || lower.startsWith("java version")) {
            return "Oracle";
        }
        return null;
    }

    private record ParsedJdk(String path, String version, int major, String vendor) {
    }

    /** 一个主版本的展示项；未配置时 javaHome 为 null */
    public record JdkView(int major, String javaHome, boolean configured, boolean isDefault) {
    }

    /**
     * 扫描状态。
     *
     * @param status   IDLE / RUNNING / SUCCESS / FAIL
     * @param found    本次解析到的 JDK 数量
     * @param configured 写入四列的主版本数
     * @param message  提示信息，例如超时或未发现 JDK
     */
    public record ScanState(String status, String startedAt, String finishedAt, int found, int configured,
                            String message) {

        static ScanState idle() {
            return new ScanState("IDLE", null, null, 0, 0, null);
        }

        static ScanState started() {
            return new ScanState("RUNNING", LocalDateTime.now().withNano(0).toString(), null, 0, 0, null);
        }

        static ScanState done(LocalDateTime startedAt, int found, int configured, String message) {
            return new ScanState("SUCCESS", startedAt.toString(), LocalDateTime.now().withNano(0).toString(),
                    found, configured, message);
        }

        static ScanState failed(LocalDateTime startedAt, String message) {
            return new ScanState("FAIL", startedAt.toString(), LocalDateTime.now().withNano(0).toString(),
                    0, 0, message);
        }

        public boolean running() {
            return "RUNNING".equals(status);
        }
    }
}
