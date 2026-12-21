package com.tang.wcg.opsdeck.system.dept;

import com.baomidou.mybatisplus.annotation.TableName;
import com.tang.wcg.opsdeck.common.mybatis.BaseEntity;
import com.tang.wcg.opsdeck.system.EnabledStatus;
import lombok.Getter;
import lombok.Setter;

/**
 * 部门（表 opsdeck_department）。树形结构，顶级为“总部”。
 */
@Getter
@Setter
@TableName("opsdeck_department")
public class Department extends BaseEntity {

    /** 父部门；顶级为 null */
    private Long parentId;

    /** 部门编码，创建后不可改 */
    private String deptCode;

    private String deptName;

    private Integer sort;

    private EnabledStatus status;
}