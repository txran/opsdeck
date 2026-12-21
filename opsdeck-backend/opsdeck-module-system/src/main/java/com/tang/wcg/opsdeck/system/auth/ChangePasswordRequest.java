package com.tang.wcg.opsdeck.system.auth;

import jakarta.validation.constraints.NotBlank;

/**
 * 修改密码。旧密码、新密码都用 SM2 公钥加密后提交。
 */
public record ChangePasswordRequest(
        @NotBlank String oldPasswordCipher,
        @NotBlank String newPasswordCipher
) {
}