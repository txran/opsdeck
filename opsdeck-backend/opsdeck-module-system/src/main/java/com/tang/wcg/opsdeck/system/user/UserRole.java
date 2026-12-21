package com.tang.wcg.opsdeck.system.user;

import com.baomidou.mybatisplus.annotation.TableName;
import com.tang.wcg.opsdeck.common.mybatis.BaseEntity;
import lombok.Getter;
import lombok.Setter;

/**
 * 用户角色关系（表 opsdeck_user_role）。
 */
@Getter
@Setter
@TableName("opsdeck_user_role")
public class UserRole extends BaseEntity {

    private Long userId;
    private Long roleId;
}