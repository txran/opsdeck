package com.tang.wcg.opsdeck.server.agent;

/**
 * 注册响应。token 只在注册时返回一次，Agent 必须保存；平台上只存 SM4 密文，不回显。
 */
public record AgentRegisterResponse(String agentId, String token) {
}
