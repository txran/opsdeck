package com.tang.wcg.omp.server.agent;

/**
 * 注册响应。token 只在注册时返回一次，Agent 必须保存；平台上只存密文，不再明文回显。
 *
 * @param agentId               Agent 唯一标识，同时作为服务器记录的关联键
 * @param token                 访问令牌，之后所有接口放在请求头 X-Agent-Token
 * @param heartbeatIntervalSec  心跳间隔
 * @param pollHangSec           长轮询挂起时长
 */
public record AgentRegisterResponse(String agentId, String token, int heartbeatIntervalSec, int pollHangSec) {
}
