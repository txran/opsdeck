package com.tang.wcg.opsdeck.server.manage;

import java.util.Optional;

/**
 * 删除服务器前的占用检查（PRD FR-03、EX-15：存在运行中或部署中实例的服务器禁止删除）。
 * <p>
 * 依赖方向是 opsdeck-module-app → opsdeck-module-server，服务器模块不能直接查实例表，
 * 所以由服务模块提供一个实现并注册为 Bean，服务器模块遍历所有实现。
 * 返回值是给用户看的阻止原因，例如「该服务器上还有 3 个运行中的实例：order-svc:8080 …」。
 */
public interface ServerDeleteChecker {

    Optional<String> blockReason(Long serverId);
}
