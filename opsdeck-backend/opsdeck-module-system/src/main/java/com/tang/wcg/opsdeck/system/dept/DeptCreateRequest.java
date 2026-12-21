package com.tang.wcg.opsdeck.system.dept;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/**
 * 新建部门。部门创建时自动生成 dev 环境，不需要单独传环境参数。
 */
public record DeptCreateRequest(
        @NotBlank @Size(max = 128) String deptName,
        @NotBlank @Size(max = 64) String deptCode,
        Long parentId,
        Integer sort
) {
}