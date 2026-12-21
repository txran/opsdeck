package com.tang.wcg.opsdeck.server.manage;

/**
 * 服务器新增/注册完成事件，用于在事务提交后触发一次 JDK 扫描（PRD FR-01、FR-02）。
 * <p>
 * 用事件解耦：Agent 注册由 AgentService 发布，SSH 新增由 ServerService 发布，
 * 扫描逻辑只在 JdkScanService 一处，避免 AgentService 与 JdkScanService 相互依赖。
 */
public record ServerRegisteredEvent(Long serverId) {
}
