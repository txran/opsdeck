package com.tang.wcg.opsdeck.common.util;

import org.bouncycastle.crypto.InvalidCipherTextException;
import org.bouncycastle.crypto.engines.SM4Engine;
import org.bouncycastle.crypto.modes.GCMBlockCipher;
import org.bouncycastle.crypto.params.AEADParameters;
import org.bouncycastle.crypto.params.KeyParameter;

import javax.crypto.Cipher;
import javax.crypto.SecretKey;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.util.Base64;

/**
 * 凭证落库加密（技术设计第十章）：SM4-128/GCM，密钥由 {@code OPSDECK_CRYPTO_KEY} 经 SM3 派生。
 * <p>
 * 存储格式：{@code v2:Base64(12 字节随机 IV + 密文 + 16 字节认证标签)}。
 * 每次加密使用新 IV，GCM 标签保证「密文被改动」一定解密失败，而不是解出乱码。
 * <p>
 * 为什么用 SM4 而不是 SM2：SSH 密码、私钥必须能还原成明文去连服务器，属对称场景；
 * SM2 是非对称的，适合做密钥分发与传输加密（见 {@link Sm2Util}），不适合逐条落库。
 * <p>
 * 关于 {@code v1:}：改造前用 AES-256-GCM 存过一批数据。这里保留只读兼容（{@link #decrypt} 能解 v1），
 * 但不再写入 v1——任何一次编辑保存都会把该行改写成 v2，历史数据因此自然收敛。
 * 全新环境不存在 v1 数据，可以删掉那段兼容代码。
 */
public final class CryptoUtil {

    /** 当前版本前缀：SM4-GCM */
    private static final String VERSION_PREFIX = "v2:";
    /** 历史版本前缀：AES-256-GCM，只读 */
    private static final String LEGACY_PREFIX = "v1:";

    private static final int IV_LENGTH = 12;
    private static final int TAG_BITS = 128;
    private static final int SM4_KEY_BYTES = 16;

    /** 域分离标签：同一主密钥派生多把密钥时互不影响 */
    private static final String KEY_LABEL = "OpsDeck|CREDENTIAL|SM4";

    private static final SecureRandom RANDOM = new SecureRandom();

    private static volatile KeyParameter sm4Key;
    /** 历史 v1 数据的 AES 密钥，仅在解密历史数据时使用 */
    private static volatile SecretKey legacyAesKey;

    private CryptoUtil() {
    }

    /** 初始化密钥，由 {@code CryptoInitializer} 在启动时调用。 */
    public static synchronized void init(String keyMaterial) {
        sm4Key = new KeyParameter(Sm3Util.deriveKey(KEY_LABEL, keyMaterial, SM4_KEY_BYTES));
        try {
            // v1 用的是 SHA-256 派生，保持一致才能解开历史数据
            byte[] derived = MessageDigest.getInstance("SHA-256")
                    .digest(keyMaterial.getBytes(StandardCharsets.UTF_8));
            legacyAesKey = new SecretKeySpec(derived, "AES");
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException("初始化历史凭证兼容密钥失败", e);
        }
    }

    /** 加密（SM4-GCM）；入参为 null 时返回 null。 */
    public static String encrypt(String plain) {
        if (plain == null) {
            return null;
        }
        try {
            byte[] iv = new byte[IV_LENGTH];
            RANDOM.nextBytes(iv);
            GCMBlockCipher cipher = new GCMBlockCipher(new SM4Engine());
            cipher.init(true, new AEADParameters(key(), TAG_BITS, iv));
            byte[] plainBytes = plain.getBytes(StandardCharsets.UTF_8);
            byte[] out = new byte[cipher.getOutputSize(plainBytes.length)];
            int len = cipher.processBytes(plainBytes, 0, plainBytes.length, out, 0);
            len += cipher.doFinal(out, len);
            return VERSION_PREFIX + Base64.getEncoder().encodeToString(
                    ByteBuffer.allocate(iv.length + len).put(iv).put(out, 0, len).array());
        } catch (InvalidCipherTextException | IllegalStateException e) {
            throw new IllegalStateException("凭证加密失败", e);
        }
    }

    /** 解密；入参为 null 或空串时原样返回。 */
    public static String decrypt(String cipherText) {
        if (cipherText == null || cipherText.isEmpty()) {
            return cipherText;
        }
        if (cipherText.startsWith(VERSION_PREFIX)) {
            return decryptSm4(cipherText.substring(VERSION_PREFIX.length()));
        }
        if (cipherText.startsWith(LEGACY_PREFIX)) {
            return decryptLegacyAes(cipherText.substring(LEGACY_PREFIX.length()));
        }
        throw new IllegalStateException("凭证格式不受支持：既不是 SM4 密文，也不是历史 AES 密文");
    }

    /** 密文是否由当前算法（SM4）产生。 */
    public static boolean isCurrentFormat(String cipherText) {
        return cipherText != null && cipherText.startsWith(VERSION_PREFIX);
    }

    private static String decryptSm4(String base64) {
        try {
            byte[] all = Base64.getDecoder().decode(base64);
            if (all.length <= IV_LENGTH) {
                throw new IllegalStateException("SM4 密文长度异常");
            }
            byte[] iv = new byte[IV_LENGTH];
            System.arraycopy(all, 0, iv, 0, IV_LENGTH);
            GCMBlockCipher cipher = new GCMBlockCipher(new SM4Engine());
            cipher.init(false, new AEADParameters(key(), TAG_BITS, iv));
            byte[] out = new byte[cipher.getOutputSize(all.length - IV_LENGTH)];
            int len = cipher.processBytes(all, IV_LENGTH, all.length - IV_LENGTH, out, 0);
            len += cipher.doFinal(out, len);
            return new String(out, 0, len, StandardCharsets.UTF_8);
        } catch (InvalidCipherTextException | IllegalArgumentException e) {
            throw new IllegalStateException("解密失败：凭证不是用当前 OPSDECK_CRYPTO_KEY 加密的", e);
        }
    }

    /** 只读兼容：解开改造前 AES-256-GCM 写入的数据，不参与新数据写入。 */
    private static String decryptLegacyAes(String base64) {
        try {
            byte[] all = Base64.getDecoder().decode(base64);
            ByteBuffer buffer = ByteBuffer.wrap(all);
            byte[] iv = new byte[IV_LENGTH];
            buffer.get(iv);
            byte[] encrypted = new byte[buffer.remaining()];
            buffer.get(encrypted);
            Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
            cipher.init(Cipher.DECRYPT_MODE, legacyAesKey, new GCMParameterSpec(TAG_BITS, iv));
            return new String(cipher.doFinal(encrypted), StandardCharsets.UTF_8);
        } catch (GeneralSecurityException | IllegalArgumentException e) {
            throw new IllegalStateException("解密历史凭证失败：不是用当前 OPSDECK_CRYPTO_KEY 加密的", e);
        }
    }

    private static KeyParameter key() {
        KeyParameter current = sm4Key;
        if (current == null) {
            throw new IllegalStateException("CryptoUtil 尚未初始化");
        }
        return current;
    }
}
