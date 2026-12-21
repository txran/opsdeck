package com.tang.wcg.opsdeck.system.auth;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/**
 * 登录第一步。passwordCipher 为 SM2 密文（可附带 SM2: 前缀），带时间戳与随机数防重放。
 */
public record LoginRequest(
        @NotBlank @Size(max = 64) String username,
        @NotBlank String passwordCipher,
        @NotNull Long timestamp,
        @NotBlank @Size(max = 64) String nonce
) {
}