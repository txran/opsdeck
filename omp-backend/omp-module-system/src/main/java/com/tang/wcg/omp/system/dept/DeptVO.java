package com.tang.wcg.omp.system.dept;

import com.tang.wcg.omp.system.EnabledStatus;
import lombok.Getter;
import lombok.Setter;

import java.util.ArrayList;
import java.util.List;

/**
 * 部门树节点。
 */
@Getter
@Setter
public class DeptVO {

    private Long id;
    private Long parentId;
    private String deptCode;
    private String deptName;
    private Integer sort;
    private EnabledStatus status;
    private List<DeptVO> children = new ArrayList<>();
}