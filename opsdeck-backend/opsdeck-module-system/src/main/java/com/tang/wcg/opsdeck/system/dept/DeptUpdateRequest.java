package com.tang.wcg.opsdeck.system.dept;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/**
 * 编辑部门。编码创建后不可改。
 */
public record DeptUpdateRequest(
        @NotNull Long id,
        @NotBlank @Size(max = 128) String deptName,
        Integer sort
) {
}