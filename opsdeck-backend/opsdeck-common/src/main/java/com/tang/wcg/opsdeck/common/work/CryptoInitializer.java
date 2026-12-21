package com.tang.wcg.opsdeck.common.work;

import com.tang.wcg.opsdeck.common.config.OpsdeckProperties;
import com.tang.wcg.opsdeck.common.util.CryptoUtil;
import com.tang.wcg.opsdeck.common.util.Sm2Util;
import jakarta.annotation.PostConstruct;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

/**
 * 启动时校验密钥并初始化国密组件：
 * <ul>
 *   <li>SM4 落库密钥：由 OPSDECK_CRYPTO_KEY 经 SM3 派生，缺失或过短直接拒绝启动</li>
 *   <li>SM2 传输密钥对：未配置时临时生成，仅适用于开发环境</li>
 * </ul>
 * 拒绝启动而不是退化成明文存储——凭证一旦以明文落库，事后发现也无法收回。
 */
@Component
public class CryptoInitializer {

    private static final Logger log = LoggerFactory.getLogger(CryptoInitializer.class);

    /** 主密钥最短长度 */
    public static final int MIN_KEY_LENGTH = 16;

    private final OpsdeckProperties properties;

    public CryptoInitializer(OpsdeckProperties properties) {
        this.properties = properties;
    }

    @PostConstruct
    void init() {
        String key = properties.getCrypto().getKey();
        if (key == null || key.isBlank()) {
            throw new IllegalStateException(
                    "未配置凭证加密密钥：请设置环境变量 OPSDECK_CRYPTO_KEY（至少 " + MIN_KEY_LENGTH + " 个字符）。"
                            + "密钥一旦使用不可更改，否则已保存的 SSH 密码、私钥与 Agent 令牌将无法解密。");
        }
        if (key.length() < MIN_KEY_LENGTH) {
            throw new IllegalStateException("凭证加密密钥过短：OPSDECK_CRYPTO_KEY 至少 " + MIN_KEY_LENGTH + " 个字符。");
        }
        CryptoUtil.init(key);

        boolean configured = Sm2Util.init(
                properties.getCrypto().getSm2PrivateKey(),
                properties.getCrypto().getSm2PublicKey());
        if (configured) {
            log.info("凭证加密就绪：SM4-GCM（密钥经 SM3 派生）+ SM2 传输加密（密钥来自配置）");
        } else {
            log.warn("凭证加密就绪：SM4-GCM（密钥经 SM3 派生）+ SM2 传输加密（启动时临时生成密钥对，重启后公钥变化）。"
                    + "生产环境请配置 OPSDECK_SM2_PRIVATE_KEY 固定密钥对，当前公钥：{}", Sm2Util.publicKeyHex());
        }
    }
}
