package com.tang.wcg.opsdeck.web.agent;

import com.tang.wcg.opsdeck.common.result.Result;
import com.tang.wcg.opsdeck.server.agent.AgentAnnounceRequest;
import com.tang.wcg.opsdeck.server.agent.AgentHttpClient;
import com.tang.wcg.opsdeck.server.agent.AgentRegisterRequest;
import com.tang.wcg.opsdeck.server.agent.AgentRegisterResponse;
import com.tang.wcg.opsdeck.server.agent.AgentService;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Agent 调用平台的接口（技术设计 8.3）。只有注册与 announce；其余操作由平台主动调 Agent。
 */
@RestController
@RequestMapping("/api/agent/v1")
@RequiredArgsConstructor
public class AgentController {

    public static final String TOKEN_HEADER = AgentHttpClient.TOKEN_HEADER;

    private final AgentService agentService;

    /** 注册：注册码一次性，成功后返回令牌 */
    @PostMapping("/register")
    public Result<AgentRegisterResponse> register(@Valid @RequestBody AgentRegisterRequest request,
                                                  HttpServletRequest servletRequest) {
        return Result.ok(agentService.register(request, servletRequest.getRemoteAddr()));
    }

    /** 启动 / IP 变化时上报地址；用令牌鉴权 */
    @PostMapping("/announce")
    public Result<Void> announce(@RequestHeader(TOKEN_HEADER) String token,
                                 @RequestBody AgentAnnounceRequest request) {
        agentService.announce(token, request);
        return Result.ok();
    }
}
