package com.tang.wcg.opsdeck.system.scope;

import com.baomidou.mybatisplus.annotation.TableName;
import com.tang.wcg.opsdeck.common.mybatis.BaseEntity;
import lombok.Getter;
import lombok.Setter;

/**
 * 用户授权范围（表 opsdeck_user_scope）：一个（部门, 环境）对。
 */
@Getter
@Setter
@TableName("opsdeck_user_scope")
public class UserScope extends BaseEntity {

    private Long userId;
    private Long departmentId;
    private Long environmentId;
}