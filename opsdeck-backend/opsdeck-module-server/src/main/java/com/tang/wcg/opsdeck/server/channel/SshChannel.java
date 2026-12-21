package com.tang.wcg.opsdeck.server.channel;

import com.tang.wcg.opsdeck.common.config.OpsdeckProperties;
import com.tang.wcg.opsdeck.common.exception.BizException;
import com.tang.wcg.opsdeck.server.manage.AccessType;
import com.tang.wcg.opsdeck.server.metric.MetricParser;
import com.tang.wcg.opsdeck.server.metric.MetricSample;
import com.tang.wcg.opsdeck.server.manage.ServerErrorCode;
import lombok.extern.slf4j.Slf4j;
import org.apache.sshd.client.SshClient;
import org.apache.sshd.client.channel.ClientChannel;
import org.apache.sshd.client.channel.ClientChannelEvent;
import org.apache.sshd.client.session.ClientSession;
import org.apache.sshd.common.NamedResource;
import org.apache.sshd.common.SshException;
import org.apache.sshd.common.config.keys.FilePasswordProvider;
import org.apache.sshd.common.util.security.SecurityUtils;
import org.apache.sshd.core.CoreModuleProperties;
import org.apache.sshd.sftp.client.SftpClient;
import org.apache.sshd.sftp.client.SftpClientFactory;

import java.io.ByteArrayOutputStream;
import java.io.FilterInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.KeyPair;
import java.time.Duration;
import java.util.EnumSet;
import java.util.Set;

/**
 * SSH 通道实现（技术设计 7.1）：Apache MINA SSHD。
 * <p>
 * 每个实例对应一条连接，用完即关。按服务器维度缓存与复用连接（SshConnectionPool）在 M1 后续补上。
 * 安全约定：命令只来自 {@link CommandTemplates}，本类不接受外部传入的命令串。
 */
@Slf4j
public class SshChannel implements RemoteChannel {

    private final SshConnectInfo info;
    private final OpsdeckProperties properties;
    private final KnownHostsStore.Verifier verifier;

    private SshClient client;
    private ClientSession session;

    public SshChannel(SshConnectInfo info, OpsdeckProperties properties, KnownHostsStore.Verifier verifier) {
        this.info = info;
        this.properties = properties;
        this.verifier = verifier;
    }

    @Override
    public void connect() {
        if (isConnected()) {
            return;
        }
        Duration connectTimeout = Duration.ofSeconds(properties.getSsh().getConnectTimeoutSec());
        Duration authTimeout = Duration.ofSeconds(properties.getSsh().getAuthTimeoutSec());
        try {
            client = SshClient.setUpDefaultClient();
            // 必须走 Property.set：直接往 properties 里塞 Duration 会被当成字符串 "PT10S" 再按毫秒解析而报错
            CoreModuleProperties.IO_CONNECT_TIMEOUT.set(client, connectTimeout);
            client.setServerKeyVerifier(verifier);
            client.start();

            session = client.connect(info.user(), info.host(), info.port(), null, null)
                    .verify(connectTimeout.toMillis())
                    .getSession();

            if (info.authType() == AccessType.SSH_PASSWORD) {
                session.addPasswordIdentity(info.secret());
            } else {
                for (KeyPair keyPair : loadPrivateKey()) {
                    session.addPublicKeyIdentity(keyPair);
                }
            }
            session.auth().verify(authTimeout.toMillis());
            log.info("SSH 已连接 {}", info);
        } catch (GeneralSecurityException e) {
            close();
            throw new BizException(ServerErrorCode.AUTH_FAILED, "私钥无法解析，请确认是有效的 PEM 私钥，口令是否正确");
        } catch (SshException e) {
            close();
            if (verifier.isChanged()) {
                throw new BizException(ServerErrorCode.HOST_KEY_CHANGED);
            }
            log.warn("SSH 认证或握手失败 {} 原因: {}", info, e.getMessage());
            throw new BizException(ServerErrorCode.AUTH_FAILED);
        } catch (IOException | RuntimeException e) {
            close();
            if (verifier.isChanged()) {
                throw new BizException(ServerErrorCode.HOST_KEY_CHANGED);
            }
            log.warn("SSH 连接失败 {} 原因: {}", info, e.getMessage());
            throw new BizException(ServerErrorCode.CONNECT_FAILED);
        }
    }

    @Override
    public ExecResult execute(RemoteCommand command) {
        if (!isConnected()) {
            throw new BizException(ServerErrorCode.CONNECT_FAILED, "SSH 通道尚未连接");
        }
        String shell = CommandTemplates.render(command);
        long timeoutMs = seconds(timeoutSecFor(command));
        long openTimeoutMs = Math.min(timeoutMs, seconds(properties.getSsh().getCommandTimeoutSec()));
        try (ClientChannel channel = session.createExecChannel(shell)) {
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            ByteArrayOutputStream err = new ByteArrayOutputStream();
            channel.setOut(out);
            channel.setErr(err);
            channel.open().verify(openTimeoutMs);

            // SSHD 的等待时长以 int 毫秒为单位；JDK 扫描上限 300 秒，不会溢出
            Set<ClientChannelEvent> events = channel.waitFor(EnumSet.of(ClientChannelEvent.CLOSED), (int) timeoutMs);
            boolean timedOut = !events.contains(ClientChannelEvent.CLOSED);
            if (timedOut) {
                channel.close(false);
                log.warn("远程命令超时 {} 类型={}", info, command.getClass().getSimpleName());
                return ExecResult.timeout();
            }
            Integer exit = channel.getExitStatus();
            return new ExecResult(exit, out.toString(StandardCharsets.UTF_8), err.toString(StandardCharsets.UTF_8), false);
        } catch (IOException e) {
            log.warn("远程命令执行失败 {} 原因: {}", info, e.getMessage());
            throw new BizException(ServerErrorCode.CONNECT_FAILED, "远程命令执行失败：" + e.getMessage());
        }
    }

    @Override
    public MetricSample metrics() {
        ExecResult result = execute(new RemoteCommand.MetricSample());
        return MetricParser.parse(result);
    }

    @Override
    public void upload(InputStream in, String remotePath) throws IOException {
        if (!isConnected()) {
            throw new IOException("SSH 通道尚未连接");
        }
        try (SftpClient sftp = SftpClientFactory.instance().createSftpClient(session)) {
            sftp.put(in, remotePath,
                    SftpClient.OpenMode.Create, SftpClient.OpenMode.Truncate, SftpClient.OpenMode.Write);
        }
    }

    @Override
    public InputStream download(String remotePath) throws IOException {
        if (!isConnected()) {
            throw new IOException("SSH 通道尚未连接");
        }
        SftpClient sftp = SftpClientFactory.instance().createSftpClient(session);
        InputStream raw = sftp.read(remotePath);
        return new FilterInputStream(raw) {
            @Override
            public void close() throws IOException {
                try {
                    super.close();
                } finally {
                    sftp.close();
                }
            }
        };
    }

    @Override
    public boolean isConnected() {
        return session != null && session.isOpen();
    }

    @Override
    public void close() {
        if (session != null) {
            try {
                session.close();
            } catch (Exception ignored) {
                // 关闭失败不影响主流程
            }
            session = null;
        }
        if (client != null) {
            try {
                client.stop();
            } catch (Exception ignored) {
                // 同上
            }
            client = null;
        }
    }

    /** 解析 PEM 私钥，口令为空时用空口令的 provider */
    private Iterable<KeyPair> loadPrivateKey() throws IOException, GeneralSecurityException {
        FilePasswordProvider password = info.passphrase() == null || info.passphrase().isEmpty()
                ? FilePasswordProvider.EMPTY
                : FilePasswordProvider.of(info.passphrase());
        try (InputStream in = new java.io.ByteArrayInputStream(info.secret().getBytes(StandardCharsets.UTF_8))) {
            return SecurityUtils.loadKeyPairIdentities(session, NamedResource.ofName("opsdeck-private-key"), in, password);
        }
    }

    private long timeoutSecFor(RemoteCommand command) {
        if (command instanceof RemoteCommand.JdkScan scan) {
            // 服务器侧扫描超时比平台侧上限少 10 秒，保证服务器先结束
            return Math.min(scan.timeoutSec() + 10, properties.getSsh().getJdkScanTimeoutSec());
        }
        return properties.getSsh().getCommandTimeoutSec();
    }

    private static long seconds(long sec) {
        return Math.max(1, sec) * 1000L;
    }
}
