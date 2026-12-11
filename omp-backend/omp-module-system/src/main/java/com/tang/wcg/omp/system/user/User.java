package com.tang.wcg.omp.system.user;

import com.baomidou.mybatisplus.annotation.TableName;
import com.tang.wcg.omp.common.mybatis.BaseEntity;
import com.tang.wcg.omp.system.EnabledStatus;
import lombok.Getter;
import lombok.Setter;

import java.time.LocalDateTime;

/**
 * 用户（表 omp_user）。密码只存 PBKDF2-HMAC-SM3 摘要。
 */
@Getter
@Setter
@TableName("omp_user")
public class User extends BaseEntity {

    private String username;
    private String displayName;
    private String passwordHash;
    private EnabledStatus status;

    /** 1 = 下次登录强制改密 */
    private Boolean mustChangePassword;

    private LocalDateTime lastLoginTime;
}