package com.tang.wcg.opsdeck.common.util;

import com.tang.wcg.opsdeck.common.exception.BizException;
import org.bouncycastle.asn1.gm.GMNamedCurves;import org.bouncycastle.asn1.x9.X9ECParameters;
import org.bouncycastle.crypto.AsymmetricCipherKeyPair;
import org.bouncycastle.crypto.engines.SM2Engine;
import org.bouncycastle.crypto.generators.ECKeyPairGenerator;
import org.bouncycastle.crypto.params.ECDomainParameters;
import org.bouncycastle.crypto.params.ECKeyGenerationParameters;
import org.bouncycastle.crypto.params.ECPrivateKeyParameters;
import org.bouncycastle.crypto.params.ECPublicKeyParameters;
import org.bouncycastle.crypto.params.ParametersWithRandom;
import org.bouncycastle.math.ec.ECPoint;

import java.math.BigInteger;
import java.nio.charset.StandardCharsets;
import java.security.SecureRandom;

/**
 * SM2 公钥加密（GB/T 32918），用于「浏览器 → 平台」的口令传输保护。
 * <p>
 * 浏览器拿平台下发的公钥加密口令，平台用私钥解出明文后立刻用 SM4 加密落库。
 * 这样即使前端走了 HTTP、或 Nginx 与后端之间被嗅探，抓到的也只是 SM2 密文。
 * <p>
 * 密文格式沿用国标 C1C3C2（与前端 {@code sm-crypto} 的 {@code cipherMode=1} 一致），
 * 线上传输时加 {@value #ENVELOPE_PREFIX} 前缀，便于服务端区分「密文」与「兼容用的明文」。
 * <p>
 * 密钥来源：{@code OPSDECK_SM2_PRIVATE_KEY}（64 位十六进制）、{@code OPSDECK_SM2_PUBLIC_KEY}（130 位，04 开头，
 * 可省略——私钥存在时由私钥推导）。两者都没配则在启动时随机生成一对，重启后公钥变化，
 * 只影响「重启前打开的页面」——前端每次提交前取一次公钥，所以不影响使用。
 */
public final class Sm2Util {

    /** 传输密文前缀 */
    public static final String ENVELOPE_PREFIX = "SM2:";

    /** 未压缩公钥字节数（04 || X || Y） */
    private static final int UNCOMPRESSED_POINT_LENGTH = 65;

    private static final X9ECParameters X9 = GMNamedCurves.getByName("sm2p256v1");
    private static final ECDomainParameters DOMAIN =
            new ECDomainParameters(X9.getCurve(), X9.getG(), X9.getN(), X9.getH());
    private static final SecureRandom RANDOM = new SecureRandom();

    private static volatile ECPrivateKeyParameters privateKey;
    private static volatile String publicKeyHex;
    /** 私钥是否来自配置（false 表示启动时临时生成） */
    private static volatile boolean configured;

    private Sm2Util() {
    }

    /**
     * 初始化密钥。私钥为空则随机生成；公钥为空则由私钥推导。
     *
     * @param privateKeyHex 私钥，64 位十六进制，可为空
     * @param publicKeyHex  公钥，130 位十六进制（04 开头），可为空
     * @return 是否使用了配置提供的密钥
     */
    public static synchronized boolean init(String privateKeyInput, String publicKeyInput) {
        if (privateKeyInput == null || privateKeyInput.isBlank()) {
            AsymmetricCipherKeyPair pair = generateKeyPair();
            privateKey = (ECPrivateKeyParameters) pair.getPrivate();
            publicKeyHex = encodePoint(((ECPublicKeyParameters) pair.getPublic()).getQ());
            configured = false;
            return false;
        }
        byte[] d = Sm3Util.fromHex(privateKeyInput.trim());
        if (d.length != 32) {
            throw new IllegalStateException("OPSDECK_SM2_PRIVATE_KEY 必须是 64 位十六进制（32 字节）");
        }
        privateKey = new ECPrivateKeyParameters(new BigInteger(1, d), DOMAIN);
        if (publicKeyInput == null || publicKeyInput.isBlank()) {
            publicKeyHex = encodePoint(DOMAIN.getG().multiply(new BigInteger(1, d)).normalize());
        } else {
            byte[] point = Sm3Util.fromHex(publicKeyInput.trim());
            if (point.length != UNCOMPRESSED_POINT_LENGTH || point[0] != 0x04) {
                throw new IllegalStateException("OPSDECK_SM2_PUBLIC_KEY 必须是 65 字节未压缩点（04 开头，130 位十六进制）");
            }
            publicKeyHex = Sm3Util.toHex(point);
        }
        configured = true;
        return true;
    }

    /** 公钥（04 开头的未压缩点，十六进制）。前端用它加密。 */
    public static String publicKeyHex() {
        requireInit();
        return publicKeyHex;
    }

    /** 密钥是否来自配置；false 表示启动时临时生成，仅适用于开发环境。 */
    public static boolean isConfigured() {
        return configured;
    }

    /** 值是否为本工具认可的传输密文。 */
    public static boolean isEnvelope(String text) {
        return text != null && text.startsWith(ENVELOPE_PREFIX);
    }

    /**
     * 解开传输密文；非密文（兼容脚本直连、历史请求）原样返回。
     * 入参为 null 或空串时原样返回。
     */
    public static String unwrap(String text) {
        if (text == null || text.isEmpty() || !isEnvelope(text)) {
            return text;
        }
        try {
            return decrypt(text.substring(ENVELOPE_PREFIX.length()));
        } catch (RuntimeException e) {
            // 页面用了过期公钥（平台重启且未配置固定密钥对）或密文被改动，都属于参数问题，不该报「系统异常」
            throw BizException.paramError("口令密文无法解析：请刷新页面后重新提交");
        }
    }

    /** 解密 C1C3C2 十六进制密文。兼容带 04 与不带 04 两种 C1 写法。 */
    public static String decrypt(String cipherHex) {
        requireInit();
        byte[] input = Sm3Util.fromHex(cipherHex);
        try {
            return new String(doDecrypt(input), StandardCharsets.UTF_8);
        } catch (Exception first) {
            // 部分实现（如 sm-crypto）输出的 C1 去掉了 04 前缀，另一部分保留；两种都接
            if (input.length > 0 && input[0] != 0x04) {
                byte[] withPrefix = new byte[input.length + 1];
                withPrefix[0] = 0x04;
                System.arraycopy(input, 0, withPrefix, 1, input.length);
                try {
                    return new String(doDecrypt(withPrefix), StandardCharsets.UTF_8);
                } catch (Exception ignored) {
                    // 落到下面统一抛错
                }
            }
            throw new IllegalStateException("SM2 解密失败：密文格式不正确或密钥不匹配", first);
        }
    }

    private static byte[] doDecrypt(byte[] input) throws Exception {
        SM2Engine engine = new SM2Engine(SM2Engine.Mode.C1C3C2);
        // 解密只需要私钥本身；ParametersWithRandom 只用于加密阶段
        engine.init(false, privateKey);
        return engine.processBlock(input, 0, input.length);
    }

    private static AsymmetricCipherKeyPair generateKeyPair() {
        ECKeyPairGenerator generator = new ECKeyPairGenerator();
        generator.init(new ECKeyGenerationParameters(DOMAIN, RANDOM));
        return generator.generateKeyPair();
    }

    private static String encodePoint(ECPoint point) {
        return Sm3Util.toHex(point.getEncoded(false));
    }

    private static ECPrivateKeyParameters requireInit() {
        ECPrivateKeyParameters current = privateKey;
        if (current == null) {
            throw new IllegalStateException("Sm2Util 尚未初始化");
        }
        return current;
    }
}
