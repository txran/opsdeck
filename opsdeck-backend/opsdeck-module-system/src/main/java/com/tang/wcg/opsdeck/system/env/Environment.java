package com.tang.wcg.opsdeck.system.env;

import com.baomidou.mybatisplus.annotation.TableName;
import com.tang.wcg.opsdeck.common.mybatis.BaseEntity;
import com.tang.wcg.opsdeck.system.EnabledStatus;
import lombok.Getter;
import lombok.Setter;

/**
 * 环境（表 opsdeck_environment）。归属一个部门；父部门可选择子树内环境。
 */
@Getter
@Setter
@TableName("opsdeck_environment")
public class Environment extends BaseEntity {

    private Long departmentId;

    /** 环境编码，部门内唯一 */
    private String envCode;

    /** 环境名称，部门内唯一 */
    private String envName;

    private Integer sort;

    private EnabledStatus status;
}