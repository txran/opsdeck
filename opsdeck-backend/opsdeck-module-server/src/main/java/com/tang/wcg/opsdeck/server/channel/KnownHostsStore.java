package com.tang.wcg.opsdeck.server.channel;

import lombok.extern.slf4j.Slf4j;
import org.apache.sshd.client.keyverifier.ServerKeyVerifier;
import org.apache.sshd.client.session.ClientSession;
import org.apache.sshd.common.config.keys.KeyUtils;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.net.SocketAddress;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.security.PublicKey;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * 服务器主机密钥记录（技术设计 7.1）：首次连接自动记录，之后变更则拒绝连接并提示。
 * <p>
 * 记录文件是平台工作目录下 .work/ssh/known_hosts，每行一条：主机:端口 密钥类型 指纹。
 * 首次记录后把内容读进内存，之后的比对走内存，写入时同步落盘。
 */
@Slf4j
public class KnownHostsStore {

    private static final String SEPARATOR = " ";

    private final Path file;
    private final Map<String, String> fingerprints = new ConcurrentHashMap<>();

    public KnownHostsStore(Path file) {
        this.file = file;
        load();
    }

    /** 为一次连接创建校验器。该次连接里如果发现密钥变更，校验器会记下来，供调用方读取。 */
    public Verifier verifierFor(String host, int port) {
        return new Verifier(key(host, port));
    }

    public boolean isChanged(String host, int port) {
        return fingerprints.containsKey(key(host, port));
    }

    /** 删除某台服务器的记录，用于确认服务器重装后重新信任 */
    public void forget(String host, int port) throws IOException {
        fingerprints.remove(key(host, port));
        rewrite();
    }

    private void load() {
        if (!Files.exists(file)) {
            return;
        }
        try {
            for (String line : Files.readAllLines(file, StandardCharsets.UTF_8)) {
                String trimmed = line.trim();
                if (trimmed.isEmpty() || trimmed.startsWith("#")) {
                    continue;
                }
                int split = trimmed.indexOf(SEPARATOR);
                if (split > 0) {
                    fingerprints.put(trimmed.substring(0, split), trimmed.substring(split + 1));
                }
            }
        } catch (IOException e) {
            throw new UncheckedIOException("读取主机密钥记录失败：" + file, e);
        }
    }

    private void remember(String key, String type, String fingerprint) throws IOException {
        fingerprints.put(key, type + SEPARATOR + fingerprint);
        rewrite();
    }

    private synchronized void rewrite() throws IOException {
        StringBuilder text = new StringBuilder("# 格式：主机:端口 密钥类型 指纹；由平台自动维护，确认服务器重装后可删除对应行\n");
        fingerprints.forEach((k, v) -> text.append(k).append(SEPARATOR).append(v).append('\n'));
        Files.createDirectories(file.getParent());
        Files.writeString(file, text, StandardCharsets.UTF_8,
                StandardOpenOption.CREATE, StandardOpenOption.TRUNCATE_EXISTING);
    }

    private static String key(String host, int port) {
        return host + ":" + port;
    }

    /**
     * 单次连接使用的校验器。实现 SSHD 的函数式接口，同时记录「本次是否因密钥变更被拒绝」。
     */
    public final class Verifier implements ServerKeyVerifier {

        private final String key;
        private final AtomicBoolean changed = new AtomicBoolean(false);
        private final AtomicBoolean firstSeen = new AtomicBoolean(false);

        private Verifier(String key) {
            this.key = key;
        }

        @Override
        public boolean verifyServerKey(ClientSession session, SocketAddress remoteAddress, PublicKey serverKey) {
            String type = KeyUtils.getKeyType(serverKey);
            String fingerprint = type + " " + KeyUtils.getFingerPrint(serverKey);
            String known = fingerprints.get(key);
            if (known == null) {
                try {
                    remember(key, type, KeyUtils.getFingerPrint(serverKey));
                } catch (IOException e) {
                    log.warn("记录主机密钥失败，本次仍按信任处理：{}", e.getMessage());
                }
                firstSeen.set(true);
                log.info("首次连接，已记录主机密钥：{} {}", key, fingerprint);
                return true;
            }
            if (known.equals(fingerprint)) {
                return true;
            }
            changed.set(true);
            log.error("主机密钥已变更，拒绝连接：{} 记录值={} 当前值={}", key, known, fingerprint);
            return false;
        }

        /** 本次连接是否因主机密钥变更被拒绝 */
        public boolean isChanged() {
            return changed.get();
        }

        /** 本次是否为首次连接并记录了密钥 */
        public boolean isFirstSeen() {
            return firstSeen.get();
        }
    }
}
