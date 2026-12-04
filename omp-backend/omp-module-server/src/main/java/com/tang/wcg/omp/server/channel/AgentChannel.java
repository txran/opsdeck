package com.tang.wcg.omp.server.channel;

import com.tang.wcg.omp.common.config.OmpProperties;
import com.tang.wcg.omp.common.work.WorkDirs;
import com.tang.wcg.omp.server.agent.AgentService;
import com.tang.wcg.omp.server.agent.AgentTask;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.DigestOutputStream;
import java.security.MessageDigest;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Agent 通道（技术设计 7.2、7.4）。平台不主动连 Agent，每次操作都是「写任务 → 等回传」。
 * <p>
 * 与 SSH 通道的差别只在传输方式：命令、预检的结果形态完全一致，上层代码不需要区分。
 */
public class AgentChannel implements RemoteChannel {

    private final Long serverId;
    private final AgentService agentService;
    private final WorkDirs workDirs;
    private final OmpProperties properties;

    public AgentChannel(Long serverId, AgentService agentService, WorkDirs workDirs, OmpProperties properties) {
        this.serverId = serverId;
        this.agentService = agentService;
        this.workDirs = workDirs;
        this.properties = properties;
    }

    @Override
    public void connect() {
        // Agent 模式没有连接可建：通道是否可用取决于最近一次心跳，由调用方按服务器状态判断
    }

    @Override
    public ExecResult execute(RemoteCommand command) {
        int cmdTimeout = properties.getSsh().getCommandTimeoutSec();
        return switch (command) {
            case RemoteCommand.DirWriteTest cmd -> run(AgentTask.AgentTaskType.DIR_TEST,
                    Map.of("dir", cmd.dir()), cmdTimeout);
            case RemoteCommand.PortCheck cmd -> run(AgentTask.AgentTaskType.PORT_CHECK,
                    Map.of("port", cmd.port()), cmdTimeout);
            case RemoteCommand.DiskFreeMb cmd -> run(AgentTask.AgentTaskType.DISK_FREE,
                    Map.of("path", cmd.path()), cmdTimeout);
            case RemoteCommand.ProcCheck cmd -> run(AgentTask.AgentTaskType.PROC_CHECK,
                    Map.of("installDir", cmd.installDir()), cmdTimeout);
            case RemoteCommand.ProcCheckMulti cmd -> run(AgentTask.AgentTaskType.PROC_CHECK,
                    Map.of("installDirs", cmd.installDirs()), cmdTimeout);
            // 扫描在服务器上是长任务，等待时间与 SSH 模式保持一致
            case RemoteCommand.JdkScan cmd -> run(AgentTask.AgentTaskType.JDK_SCAN,
                    Map.of("timeoutSec", cmd.timeoutSec()), properties.getSsh().getJdkScanTimeoutSec());
            // Agent 模式下指标随心跳上报，不做任务下发
            case RemoteCommand.MetricSample ignored -> ExecResult.timeout();
            case RemoteCommand.WriteFile cmd -> run(AgentTask.AgentTaskType.FILE_WRITE,
                    Map.of("path", cmd.path(), "contentBase64", cmd.contentBase64(), "executable", cmd.executable()),
                    cmdTimeout);
            case RemoteCommand.StartInstance cmd -> run(AgentTask.AgentTaskType.PROC_START,
                    Map.of("installDir", cmd.installDir()), cmdTimeout);
            case RemoteCommand.StopInstance cmd -> run(AgentTask.AgentTaskType.PROC_STOP,
                    Map.of("installDir", cmd.installDir(), "graceSec", cmd.graceSec()),
                    cmd.graceSec() + 30);
            case RemoteCommand.BackupJar cmd -> run(AgentTask.AgentTaskType.FILE_COPY,
                    Map.of("from", cmd.installDir() + "/app.jar",
                            "to", cmd.installDir() + "/.work/backup/app.jar",
                            "optional", true), cmdTimeout);
            case RemoteCommand.RestoreJar cmd -> run(AgentTask.AgentTaskType.FILE_COPY,
                    Map.of("from", cmd.installDir() + "/.work/backup/app.jar",
                            "to", cmd.installDir() + "/app.jar",
                            "optional", false), cmdTimeout);
            case RemoteCommand.LogTail cmd -> run(AgentTask.AgentTaskType.LOG_TAIL,
                    Map.of("installDir", cmd.installDir(), "lines", cmd.lines()), cmdTimeout);
            case RemoteCommand.MoveFile cmd -> run(AgentTask.AgentTaskType.FILE_COPY,
                    Map.of("from", cmd.from(), "to", cmd.to(), "optional", false, "move", true), cmdTimeout);
            case RemoteCommand.Md5 cmd -> run(AgentTask.AgentTaskType.FILE_MD5,
                    Map.of("path", cmd.path()), cmdTimeout);
        };
    }

    /** 上传：先落到平台临时目录，再由 Agent 主动下载（Agent 不能反向被平台推送） */
    @Override
    public void upload(InputStream in, String remotePath) throws IOException {
        Path temp = Files.createTempFile(workDirs.getTmpDir(), "agent-upload-", ".jar");
        String md5;
        long size;
        try (OutputStream out = Files.newOutputStream(temp)) {
            MessageDigest digest = MessageDigest.getInstance("MD5");
            try (DigestOutputStream digestOut = new DigestOutputStream(out, digest)) {
                size = in.transferTo(digestOut);
            }
            md5 = HexFormat.of().formatHex(digest.digest());
        } catch (java.security.NoSuchAlgorithmException e) {
            throw new IOException("MD5 不可用", e);
        }

        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("fileId", temp.getFileName().toString());
        payload.put("targetPath", remotePath);
        payload.put("md5", md5);
        payload.put("size", size);
        try {
            ExecResult result = run(AgentTask.AgentTaskType.FILE_DOWNLOAD, payload, fileTransferTimeoutSec(size));
            if (!result.isOk()) {
                throw new IOException("Agent 下载文件失败：" + result.stderr());
            }
        } finally {
            Files.deleteIfExists(temp);
        }
    }

    @Override
    public boolean isConnected() {
        return true;
    }

    @Override
    public void close() {
        // 无连接可关
    }

    private ExecResult run(AgentTask.AgentTaskType type, Object payload, int timeoutSec) {
        AgentService.AgentTaskResult result = agentService.execute(serverId, type, payload, timeoutSec);
        return new ExecResult(result.exitStatus(), result.stdout(), result.stderr(), false);
    }

    /** 文件传输按 10MB/s 估算，最少 120 秒，避免大 jar 在慢链路上必然超时 */
    private static int fileTransferTimeoutSec(long sizeBytes) {
        long estimate = sizeBytes / (10L * 1024 * 1024) + 120;
        return (int) Math.min(3600, Math.max(120, estimate));
    }
}
