package com.tang.wcg.opsdeck.system.user;

import com.baomidou.mybatisplus.annotation.TableName;
import com.tang.wcg.opsdeck.common.mybatis.BaseEntity;
import com.tang.wcg.opsdeck.system.EnabledStatus;
import lombok.Getter;
import lombok.Setter;

import java.time.LocalDateTime;

/**
 * 用户（表 opsdeck_user）。密码只存 PBKDF2-HMAC-SM3 摘要。
 */
@Getter
@Setter
@TableName("opsdeck_user")
public class User extends BaseEntity {

    private String username;
    private String displayName;
    private String passwordHash;
    private EnabledStatus status;

    /** 1 = 下次登录强制改密 */
    private Boolean mustChangePassword;

    private LocalDateTime lastLoginTime;
}