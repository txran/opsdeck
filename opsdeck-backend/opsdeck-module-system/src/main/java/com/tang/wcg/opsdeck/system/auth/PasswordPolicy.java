package com.tang.wcg.opsdeck.system.auth;

import com.tang.wcg.opsdeck.common.exception.BizException;
import com.tang.wcg.opsdeck.common.util.Sm2Util;

/**
 * 口令策略：SM2 密文传输 + 复杂度校验（至少 10 位，含大小写/数字/特殊字符中至少 3 类）。
 */
public final class PasswordPolicy {

    private PasswordPolicy() {
    }

    /** 解密前端提交的 SM2 口令并校验复杂度；非 SM2 密文直接拒绝 */
    public static String decodeCipher(String cipher) {
        if (cipher == null || cipher.isBlank() || !Sm2Util.isEnvelope(cipher)) {
            throw BizException.paramError("口令必须使用 SM2 加密传输");
        }
        String password = Sm2Util.unwrap(cipher);
        validate(password);
        return password;
    }

    public static void validate(String password) {
        if (password == null || password.length() < 10) {
            throw BizException.paramError("密码至少 10 位");
        }
        int classes = 0;
        if (password.matches(".*[a-z].*")) {
            classes++;
        }
        if (password.matches(".*[A-Z].*")) {
            classes++;
        }
        if (password.matches(".*[0-9].*")) {
            classes++;
        }
        if (password.matches(".*[^a-zA-Z0-9].*")) {
            classes++;
        }
        if (classes < 3) {
            throw BizException.paramError("密码需包含大小写字母、数字、特殊字符中的至少 3 类");
        }
    }
}
