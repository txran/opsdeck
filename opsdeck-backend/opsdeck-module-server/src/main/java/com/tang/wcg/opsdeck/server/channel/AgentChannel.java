package com.tang.wcg.opsdeck.server.channel;

import com.fasterxml.jackson.databind.JsonNode;
import com.tang.wcg.opsdeck.common.config.OpsdeckProperties;
import com.tang.wcg.opsdeck.common.exception.BizException;
import com.tang.wcg.opsdeck.server.agent.AgentHttpClient;
import com.tang.wcg.opsdeck.server.manage.Server;
import com.tang.wcg.opsdeck.server.manage.ServerErrorCode;
import com.tang.wcg.opsdeck.server.metric.MetricParser;
import com.tang.wcg.opsdeck.server.metric.MetricSample;

import java.io.IOException;
import java.io.InputStream;
import java.security.DigestInputStream;
import java.security.MessageDigest;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Agent 通道（技术设计 7.1、7.2）。平台直连 Agent 的 HTTP 接口，与 SSH 通道对称。
 */
public class AgentChannel implements RemoteChannel {

    private final Server server;
    private final AgentHttpClient client;
    private final OpsdeckProperties properties;
    private boolean connected;
    private AgentHttpClient.Health health;

    public AgentChannel(Server server, AgentHttpClient client, OpsdeckProperties properties) {
        this.server = server;
        this.client = client;
        this.properties = properties;
    }

    @Override
    public void connect() {
        health = client.healthz(server);
        if (!health.ok()) {
            throw new BizException(ServerErrorCode.CONNECT_FAILED,
                    "Agent 端口不可达：" + server.getHostIp() + ":" + server.getAccessPort());
        }
        connected = true;
    }

    @Override
    public ExecResult execute(RemoteCommand command) {
        return switch (command) {
            case RemoteCommand.DirWriteTest cmd -> run("DIR_TEST", Map.of("dir", cmd.dir()),
                    properties.getAgent().getFileTransferTimeoutSec());
            case RemoteCommand.PortCheck cmd -> run("PORT_CHECK", Map.of("port", cmd.port()),
                    properties.getAgent().getProcessTimeoutSec());
            case RemoteCommand.DiskFreeMb cmd -> run("DISK_FREE", Map.of("path", cmd.path()),
                    properties.getAgent().getFileTransferTimeoutSec());
            case RemoteCommand.ProcCheck cmd -> run("PROC_CHECK", Map.of("installDir", cmd.installDir()),
                    properties.getAgent().getProcessTimeoutSec());
            case RemoteCommand.ProcCheckMulti cmd -> run("PROC_CHECK", Map.of("installDirs", cmd.installDirs()),
                    properties.getAgent().getProcessTimeoutSec());
            case RemoteCommand.JdkScan cmd -> run("JDK_SCAN", Map.of("timeoutSec", cmd.timeoutSec()),
                    properties.getSsh().getJdkScanTimeoutSec());
            case RemoteCommand.MetricSample ignored -> throw new IllegalStateException(
                    "指标走 RemoteChannel.metrics()，不走 /exec");
            case RemoteCommand.SystemInfo ignored -> throw new IllegalStateException(
                    "Agent 主机信息在注册时已上报，无需 /exec");
            case RemoteCommand.HomeDir ignored -> agentHomeDir();
            case RemoteCommand.DirList cmd -> run("DIR_LIST", Map.of("path", cmd.path()),
                    properties.getAgent().getFileTransferTimeoutSec());
            case RemoteCommand.DirCreate cmd -> run("DIR_CREATE", Map.of("path", cmd.path()),
                    properties.getAgent().getFileTransferTimeoutSec());
            case RemoteCommand.WriteFile cmd -> run("FILE_WRITE",
                    Map.of("path", cmd.path(), "contentBase64", cmd.contentBase64(),
                            "executable", cmd.executable()),
                    properties.getAgent().getFileTransferTimeoutSec());
            case RemoteCommand.StartInstance cmd -> run("PROC_START", Map.of("installDir", cmd.installDir()),
                    properties.getAgent().getProcessTimeoutSec());
            case RemoteCommand.StopInstance cmd -> run("PROC_STOP",
                    Map.of("installDir", cmd.installDir(), "graceSec", cmd.graceSec()),
                    cmd.graceSec() + properties.getAgent().getProcessTimeoutSec());
            case RemoteCommand.BackupJar cmd -> run("FILE_COPY",
                    Map.of("from", cmd.installDir() + "/app.jar",
                            "to", cmd.installDir() + "/.work/backup/app.jar",
                            "optional", true),
                    properties.getAgent().getFileTransferTimeoutSec());
            case RemoteCommand.RestoreJar cmd -> run("FILE_COPY",
                    Map.of("from", cmd.installDir() + "/.work/backup/app.jar",
                            "to", cmd.installDir() + "/app.jar",
                            "optional", false),
                    properties.getAgent().getFileTransferTimeoutSec());
            case RemoteCommand.LogTail cmd -> run("LOG_TAIL",
                    Map.of("installDir", cmd.installDir(), "lines", cmd.lines()),
                    properties.getAgent().getFileTransferTimeoutSec());
            case RemoteCommand.MoveFile cmd -> run("FILE_COPY",
                    Map.of("from", cmd.from(), "to", cmd.to(), "optional", false, "move", true),
                    properties.getAgent().getFileTransferTimeoutSec());
            case RemoteCommand.Md5 cmd -> run("FILE_MD5", Map.of("path", cmd.path()),
                    properties.getAgent().getFileTransferTimeoutSec());
            case RemoteCommand.DeleteFile ignored -> throw new IllegalStateException(
                    "Agent 通道不支持删除文件；制品库必须是 SSH 服务器");
        };
    }

    private ExecResult agentHomeDir() {
        if (health == null) {
            health = client.healthz(server);
        }
        if (!health.ok() || health.homeDir() == null || health.homeDir().isBlank()) {
            return new ExecResult(1, "", "无法获取 Agent 用户主目录", false);
        }
        return new ExecResult(0, health.homeDir(), "", false);
    }

    @Override
    public MetricSample metrics() {
        try {
            JsonNode node = client.metrics(server);
            return MetricParser.parseAgent(node);
        } catch (Exception e) {
            throw new BizException(ServerErrorCode.CONNECT_FAILED,
                    "读取 Agent 指标失败：" + e.getMessage());
        }
    }

    @Override
    public void upload(InputStream in, String remotePath) throws IOException {
        try {
            MessageDigest digest = MessageDigest.getInstance("MD5");
            String remoteMd5;
            try (DigestInputStream digestIn = new DigestInputStream(in, digest)) {
                remoteMd5 = client.pushFile(server, remotePath, digestIn);
            }
            String localMd5 = HexFormat.of().formatHex(digest.digest());
            if (remoteMd5 == null || !localMd5.equalsIgnoreCase(remoteMd5)) {
                throw new IOException("Agent 落盘校验失败：本地 " + localMd5 + "，远端 " + remoteMd5);
            }
        } catch (java.security.NoSuchAlgorithmException e) {
            throw new IOException("MD5 不可用", e);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IOException("上传被中断", e);
        }
    }

    @Override
    public InputStream download(String remotePath) {
        throw new UnsupportedOperationException("Agent 通道不支持从目标机下载文件");
    }

    @Override
    public boolean isConnected() {
        return connected;
    }

    @Override
    public void close() {
        connected = false;
    }

    private ExecResult run(String type, Object params, int timeoutSec) {
        Map<String, Object> payload = new LinkedHashMap<>();
        if (params instanceof Map<?, ?> map) {
            map.forEach((k, v) -> payload.put(String.valueOf(k), v));
        }
        return client.exec(server, type, payload, timeoutSec);
    }
}
