package com.tang.wcg.omp.server.jdk;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.tang.wcg.omp.common.config.ExecutorConfig;
import com.tang.wcg.omp.common.config.OmpProperties;
import com.tang.wcg.omp.common.exception.BizException;
import com.tang.wcg.omp.server.channel.ExecResult;
import com.tang.wcg.omp.server.channel.RemoteChannel;
import com.tang.wcg.omp.server.channel.RemoteChannelFactory;
import com.tang.wcg.omp.server.channel.RemoteCommand;
import com.tang.wcg.omp.server.manage.Server;
import com.tang.wcg.omp.server.manage.ServerErrorCode;
import com.tang.wcg.omp.server.manage.ServerMapper;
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
 * 扫描在后台执行，页面通过 GET 查进度。扫描结果按真实路径去重；本次没扫到的记录保留，
 * 只更新 last_scan_time，用户在页面上能看出「上次扫到、这次没扫到」。
 */
@Slf4j
@Service
public class JdkScanService {

    /** openjdk version "17.0.11" 2024-04-16 / java version "1.8.0_392" */
    private static final Pattern VERSION_PATTERN = Pattern.compile("version \"([^\"]+)\"");
    private static final int MAX_KEEP = 200;

    private final ServerMapper serverMapper;
    private final ServerJdkMapper jdkMapper;
    private final RemoteChannelFactory channelFactory;
    private final OmpProperties properties;
    private final ThreadPoolTaskExecutor executor;

    /** 扫描进度，只保存在内存里：平台重启后状态归零，重新扫描即可 */
    private final Map<Long, ScanState> states = new ConcurrentHashMap<>();

    public JdkScanService(ServerMapper serverMapper,
                          ServerJdkMapper jdkMapper,
                          RemoteChannelFactory channelFactory,
                          OmpProperties properties,
                          @Qualifier(ExecutorConfig.REMOTE_JOB_EXECUTOR) ThreadPoolTaskExecutor executor) {
        this.serverMapper = serverMapper;
        this.jdkMapper = jdkMapper;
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
    public void onServerRegistered(com.tang.wcg.omp.server.manage.ServerRegisteredEvent event) {
        try {
            scan(event.serverId());
        } catch (Exception e) {
            log.warn("自动触发 JDK 扫描失败 serverId={}：{}", event.serverId(), e.getMessage());
        }
    }

    /** 触发扫描。已在扫描中时直接返回当前状态，不重复启动。 */
    public ScanState scan(Long serverId) {
        Server server = serverMapper.selectById(serverId);
        if (server == null) {
            throw new BizException(ServerErrorCode.SERVER_NOT_FOUND);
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

    public List<ServerJdk> list(Long serverId) {
        return jdkMapper.selectList(Wrappers.<ServerJdk>lambdaQuery()
                .eq(ServerJdk::getServerId, serverId)
                .orderByDesc(ServerJdk::getMajorVersion)
                .orderByAsc(ServerJdk::getJdkPath));
    }

    /** 设为默认 JDK。只允许选该服务器已扫描到的 JDK。 */
    public void setDefault(Long serverId, Long jdkId) {
        ServerJdk jdk = jdkMapper.selectById(jdkId);
        if (jdk == null || !serverId.equals(jdk.getServerId())) {
            throw BizException.paramError("JDK 不存在或不属于该服务器");
        }
        Server update = new Server();
        update.setId(serverId);
        update.setDefaultJdkId(jdkId);
        serverMapper.updateById(update);
    }

    private void doScan(Server server) {
        LocalDateTime startedAt = LocalDateTime.now().withNano(0);
        try (RemoteChannel channel = channelFactory.open(server)) {
            channel.connect();
            ExecResult result = channel.execute(new RemoteCommand.JdkScan(properties.getSsh().getJdkScanTimeoutSec() - 10L));
            List<ParsedJdk> found = parse(result.stdout());
            ScanSummary summary = persist(server.getId(), found, startedAt);
            if (found.isEmpty()) {
                states.put(server.getId(), ScanState.failed(startedAt, ServerErrorCode.JDK_NOT_FOUND.getMessage()));
                return;
            }
            states.put(server.getId(), ScanState.done(startedAt, summary.added, summary.updated, found.size(),
                    result.timedOut() ? "扫描超时，结果可能不完整" : null));
        } catch (BizException e) {
            states.put(server.getId(), ScanState.failed(startedAt, e.getMessage()));
        } catch (Exception e) {
            log.warn("JDK 扫描失败 serverId={}：{}", server.getId(), e.getMessage());
            states.put(server.getId(), ScanState.failed(startedAt, "扫描失败：" + e.getMessage()));
        }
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
            if (!path.startsWith("/") || path.endsWith("/bin/java") && path.contains("..")) {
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

    private ScanSummary persist(Long serverId, List<ParsedJdk> found, LocalDateTime scanTime) {
        int added = 0;
        int updated = 0;
        for (ParsedJdk jdk : found) {
            ServerJdk existing = jdkMapper.selectOne(Wrappers.<ServerJdk>lambdaQuery()
                    .eq(ServerJdk::getServerId, serverId)
                    .eq(ServerJdk::getJdkPath, jdk.path())
                    .last("LIMIT 1"));
            if (existing == null) {
                ServerJdk entity = new ServerJdk();
                entity.setServerId(serverId);
                entity.setJdkPath(jdk.path());
                entity.setJdkVersion(jdk.version());
                entity.setMajorVersion(jdk.major());
                entity.setVendor(jdk.vendor());
                entity.setFoundTime(scanTime);
                entity.setLastScanTime(scanTime);
                jdkMapper.insert(entity);
                added++;
            } else {
                ServerJdk update = new ServerJdk();
                update.setId(existing.getId());
                update.setJdkVersion(jdk.version());
                update.setMajorVersion(jdk.major());
                update.setVendor(jdk.vendor());
                update.setLastScanTime(scanTime);
                jdkMapper.updateById(update);
                updated++;
            }
        }
        return new ScanSummary(added, updated);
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

    private record ScanSummary(int added, int updated) {
    }

    /**
     * 扫描状态。
     *
     * @param status   IDLE / RUNNING / SUCCESS / FAIL
     * @param found    本次解析到的 JDK 数量
     * @param added    新增记录数
     * @param updated  更新记录数
     * @param message  提示信息，例如超时或未发现 JDK
     */
    public record ScanState(String status, String startedAt, String finishedAt, int found, int added, int updated,
                            String message) {

        static ScanState idle() {
            return new ScanState("IDLE", null, null, 0, 0, 0, null);
        }

        static ScanState started() {
            return new ScanState("RUNNING", LocalDateTime.now().withNano(0).toString(), null, 0, 0, 0, null);
        }

        static ScanState done(LocalDateTime startedAt, int added, int updated, int found, String message) {
            return new ScanState("SUCCESS", startedAt.toString(), LocalDateTime.now().withNano(0).toString(),
                    found, added, updated, message);
        }

        static ScanState failed(LocalDateTime startedAt, String message) {
            return new ScanState("FAIL", startedAt.toString(), LocalDateTime.now().withNano(0).toString(),
                    0, 0, 0, message);
        }

        public boolean running() {
            return "RUNNING".equals(status);
        }
    }
}
