package com.tang.wcg.opsdeck.system.user;

import com.tang.wcg.opsdeck.system.EnabledStatus;
import lombok.Getter;
import lombok.Setter;

import java.time.LocalDateTime;

/**
 * 用户列表项，不含密码摘要。
 */
@Getter
@Setter
public class UserVO {

    private Long id;
    private String username;
    private String displayName;
    private EnabledStatus status;
    private Boolean mustChangePassword;
    private LocalDateTime lastLoginTime;
}