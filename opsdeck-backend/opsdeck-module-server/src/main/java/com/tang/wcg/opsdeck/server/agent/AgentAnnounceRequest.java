package com.tang.wcg.opsdeck.server.agent;

/**
 * Agent 启动 / IP 变化时上报当前地址（技术设计 7.2）。
 */
public record AgentAnnounceRequest(String hostIp, Integer port) {
}
