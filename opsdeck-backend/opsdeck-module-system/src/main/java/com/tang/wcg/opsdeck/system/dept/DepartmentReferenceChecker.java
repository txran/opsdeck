package com.tang.wcg.opsdeck.system.dept;

/**
 * 部门业务引用检查。部门服务不直接依赖服务器/服务模块，
 * 由 server/app 模块实现本接口，Spring 注入后统一判断。
 */
public interface DepartmentReferenceChecker {

    /** 该部门（含子树）是否还存在业务数据引用 */
    boolean hasDepartmentReferences(Long departmentId);
}