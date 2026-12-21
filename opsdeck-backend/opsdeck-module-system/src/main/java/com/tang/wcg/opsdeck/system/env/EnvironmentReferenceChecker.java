package com.tang.wcg.opsdeck.system.env;

/**
 * 环境业务引用检查。由 server/app 模块实现，避免 system 模块反向依赖业务模块。
 */
public interface EnvironmentReferenceChecker {

    boolean hasEnvironmentReferences(Long environmentId);
}