package com.tang.wcg.opsdeck.system.auth;

import com.tang.wcg.opsdeck.common.util.Sm2Util;
import com.tang.wcg.opsdeck.common.util.Sm3Util;
import org.bouncycastle.asn1.gm.GMNamedCurves;
import org.bouncycastle.asn1.x9.X9ECParameters;
import org.bouncycastle.crypto.engines.SM2Engine;
import org.bouncycastle.crypto.params.ECDomainParameters;
import org.bouncycastle.crypto.params.ECPublicKeyParameters;
import org.bouncycastle.crypto.params.ParametersWithRandom;

import java.nio.charset.StandardCharsets;
import java.security.SecureRandom;

/** 测试用：用平台当前 SM2 公钥加密口令，生成前端同格式的 {@code SM2:} 密文 */
public final class Sm2TestCipher {

    private Sm2TestCipher() {
    }

    public static String encrypt(String plain) {
        if (!Sm2Util.isConfigured()) {
            Sm2Util.init("", "");
        }
        X9ECParameters x9 = GMNamedCurves.getByName("sm2p256v1");
        ECDomainParameters domain = new ECDomainParameters(x9.getCurve(), x9.getG(), x9.getN(), x9.getH());
        ECPublicKeyParameters publicKey = new ECPublicKeyParameters(
                x9.getCurve().decodePoint(Sm3Util.fromHex(Sm2Util.publicKeyHex())), domain);
        SM2Engine engine = new SM2Engine(SM2Engine.Mode.C1C3C2);
        engine.init(true, new ParametersWithRandom(publicKey, new SecureRandom()));
        try {
            byte[] cipher = engine.processBlock(
                    plain.getBytes(StandardCharsets.UTF_8), 0, plain.getBytes(StandardCharsets.UTF_8).length);
            return Sm2Util.ENVELOPE_PREFIX + Sm3Util.toHex(cipher);
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }
}
