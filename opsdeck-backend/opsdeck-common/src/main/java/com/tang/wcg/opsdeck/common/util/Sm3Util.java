package com.tang.wcg.opsdeck.common.util;

import org.bouncycastle.crypto.digests.SM3Digest;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;

/**
 * SM3 摘要（GB/T 32905-2016），输出 256 位。
 * <p>
 * 在本项目里承担三件事：
 * <ol>
 *   <li>由主密钥派生 SM4 会话密钥（{@link #deriveKey}）</li>
 *   <li>Agent 令牌、注册码这类「只需比对、不需要还原」的秘密，直接存摘要（{@link #digestHex}）</li>
 *   <li>接口幂等指纹、日志脱敏指纹等需要定长标识的场景</li>
 * </ol>
 * 摘要不可逆，因此不适合 SSH 密码这类后续要拿到明文去连服务器的凭证——那类走 {@link CryptoUtil}（SM4）。
 */
public final class Sm3Util {

    /** 摘要字节数 */
    public static final int DIGEST_LENGTH = 32;

    /** 摘要的十六进制字符数 */
    public static final int HEX_LENGTH = DIGEST_LENGTH * 2;

    private Sm3Util() {
    }

    /** 摘要原始字节。 */
    public static byte[] digest(byte[] data) {
        SM3Digest digest = new SM3Digest();
        digest.update(data, 0, data.length);
        byte[] out = new byte[DIGEST_LENGTH];
        digest.doFinal(out, 0);
        return out;
    }

    /** 摘要，小写十六进制。 */
    public static String digestHex(byte[] data) {
        return toHex(digest(data));
    }

    /** 字符串按 UTF-8 取摘要，小写十六进制。 */
    public static String digestHex(String text) {
        if (text == null) {
            return null;
        }
        return digestHex(text.getBytes(StandardCharsets.UTF_8));
    }

    /**
     * 由主密钥派生固定长度的密钥材料：SM3(label || 0x00 || keyMaterial)。
     * <p>
     * 加了标签做域分离，同一把主密钥派生 SM4 密钥与其它用途的密钥时互不影响。
     */
    public static byte[] deriveKey(String label, String keyMaterial, int keyBytes) {
        byte[] labelBytes = label.getBytes(StandardCharsets.UTF_8);
        byte[] materialBytes = keyMaterial.getBytes(StandardCharsets.UTF_8);
        byte[] input = new byte[labelBytes.length + 1 + materialBytes.length];
        System.arraycopy(labelBytes, 0, input, 0, labelBytes.length);
        input[labelBytes.length] = 0;
        System.arraycopy(materialBytes, 0, input, labelBytes.length + 1, materialBytes.length);
        byte[] digest = digest(input);
        if (keyBytes == digest.length) {
            return digest;
        }
        byte[] key = new byte[keyBytes];
        System.arraycopy(digest, 0, key, 0, Math.min(keyBytes, digest.length));
        return key;
    }

    /** 定长时间比较两个十六进制摘要，避免按字节短路带来的时序差异。 */
    public static boolean hexEquals(String a, String b) {
        if (a == null || b == null || a.length() != b.length()) {
            return false;
        }
        return MessageDigest.isEqual(a.getBytes(StandardCharsets.UTF_8), b.getBytes(StandardCharsets.UTF_8));
    }

    /** 判断字符串是否为本工具产出的摘要形式（64 位小写十六进制）。 */
    public static boolean isDigestHex(String text) {
        if (text == null || text.length() != HEX_LENGTH) {
            return false;
        }
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            boolean hex = (c >= '0' && c <= '9') || (c >= 'a' && c <= 'f');
            if (!hex) {
                return false;
            }
        }
        return true;
    }

    public static String toHex(byte[] bytes) {
        StringBuilder sb = new StringBuilder(bytes.length * 2);
        for (byte b : bytes) {
            sb.append(Character.forDigit((b >> 4) & 0xF, 16));
            sb.append(Character.forDigit(b & 0xF, 16));
        }
        return sb.toString();
    }

    public static byte[] fromHex(String hex) {
        if (hex == null || hex.length() % 2 != 0) {
            throw new IllegalArgumentException("十六进制字符串格式不正确");
        }
        byte[] out = new byte[hex.length() / 2];
        for (int i = 0; i < out.length; i++) {
            int hi = Character.digit(hex.charAt(i * 2), 16);
            int lo = Character.digit(hex.charAt(i * 2 + 1), 16);
            if (hi < 0 || lo < 0) {
                throw new IllegalArgumentException("十六进制字符串包含非法字符");
            }
            out[i] = (byte) ((hi << 4) | lo);
        }
        return out;
    }
}
