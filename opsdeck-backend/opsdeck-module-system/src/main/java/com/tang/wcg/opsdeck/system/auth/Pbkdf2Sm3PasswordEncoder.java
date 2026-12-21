package com.tang.wcg.opsdeck.system.auth;

import org.bouncycastle.crypto.digests.SM3Digest;
import org.bouncycastle.crypto.generators.PKCS5S2ParametersGenerator;
import org.bouncycastle.crypto.params.KeyParameter;
import org.springframework.security.crypto.password.PasswordEncoder;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.util.Base64;

/**
 * PBKDF2-HMAC-SM3 密码编码器。
 *
 * <p>存储格式：{@code {pbkdf2-sm3}$迭代次数$Base64(盐)$Base64(摘要)}。
 * 盐为每次编码随机生成的 16 字节；摘要为 32 字节。解析失败一律返回 false，
 * 不向上抛异常，避免脏数据把登录流程打成 500。</p>
 */
public class Pbkdf2Sm3PasswordEncoder implements PasswordEncoder {

    private static final String PREFIX = "{pbkdf2-sm3}";
    private static final int ITERATIONS = 100_000;
    private static final int SALT_BYTES = 16;
    private static final int KEY_BITS = 256;

    private final SecureRandom random = new SecureRandom();

    @Override
    public String encode(CharSequence rawPassword) {
        byte[] salt = new byte[SALT_BYTES];
        random.nextBytes(salt);
        byte[] hash = derive(rawPassword, salt, ITERATIONS);
        return PREFIX + "$" + ITERATIONS + "$" + base64(salt) + "$" + base64(hash);
    }

    @Override
    public boolean matches(CharSequence rawPassword, String encodedPassword) {
        if (rawPassword == null || encodedPassword == null || !encodedPassword.startsWith(PREFIX)) {
            return false;
        }
        try {
            String body = encodedPassword.substring(PREFIX.length());
            if (!body.startsWith("$")) {
                return false;
            }
            String[] parts = body.substring(1).split("\\$");
            if (parts.length != 3) {
                return false;
            }
            int iterations = Integer.parseInt(parts[0]);
            byte[] salt = Base64.getDecoder().decode(parts[1]);
            byte[] expected = Base64.getDecoder().decode(parts[2]);
            byte[] actual = derive(rawPassword, salt, iterations);
            return MessageDigest.isEqual(actual, expected);
        } catch (RuntimeException e) {
            return false;
        }
    }

    private byte[] derive(CharSequence rawPassword, byte[] salt, int iterations) {
        PKCS5S2ParametersGenerator generator = new PKCS5S2ParametersGenerator(new SM3Digest());
        generator.init(rawPassword.toString().getBytes(StandardCharsets.UTF_8), salt, iterations);
        KeyParameter key = (KeyParameter) generator.generateDerivedParameters(KEY_BITS);
        return key.getKey();
    }

    private String base64(byte[] value) {
        return Base64.getEncoder().encodeToString(value);
    }
}