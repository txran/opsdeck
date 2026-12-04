package com.tang.wcg.omp.web.agent;

import com.tang.wcg.omp.common.result.Result;
import com.tang.wcg.omp.server.agent.AgentHeartbeatRequest;
import com.tang.wcg.omp.server.agent.AgentHeartbeatResponse;
import com.tang.wcg.omp.server.agent.AgentRegisterRequest;
import com.tang.wcg.omp.server.agent.AgentRegisterResponse;
import com.tang.wcg.omp.server.agent.AgentService;
import com.tang.wcg.omp.server.agent.AgentTaskResultRequest;
import com.tang.wcg.omp.server.agent.AgentTaskView;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Agent 调用平台的接口（技术设计 8.3）。除注册外都用 X-Agent-Token 鉴权。
 * <p>
 * 这些接口不在页面使用，返回结构与其他接口保持一致，便于 Agent 统一处理。
 */
@RestController
@RequestMapping("/api/agent/v1")
@RequiredArgsConstructor
public class AgentController {

    public static final String TOKEN_HEADER = "X-Agent-Token";

    private final AgentService agentService;

    /** 注册：注册码一次性，成功后返回令牌与心跳参数 */
    @PostMapping("/register")
    public Result<AgentRegisterResponse> register(@Valid @RequestBody AgentRegisterRequest request) {
        return Result.ok(agentService.register(request));
    }

    /** 心跳：上报指标与进程存活结果，返回待监控进程清单 */
    @PostMapping("/heartbeat")
    public Result<AgentHeartbeatResponse> heartbeat(@RequestHeader(TOKEN_HEADER) String token,
                                                    @RequestBody AgentHeartbeatRequest request) {
        return Result.ok(agentService.heartbeat(token, request));
    }

    /** 长轮询领任务；没有任务时 data 为空，Agent 立即重新发起 */
    @GetMapping("/tasks/poll")
    public Result<AgentTaskView> poll(@RequestHeader(TOKEN_HEADER) String token) {
        return Result.ok(agentService.poll(token));
    }

    /** 回传任务结果 */
    @PostMapping("/tasks/{id}/result")
    public Result<Void> submitResult(@RequestHeader(TOKEN_HEADER) String token,
                                     @PathVariable Long id,
                                     @RequestBody AgentTaskResultRequest request) {
        agentService.submitResult(token, id, request);
        return Result.ok();
    }
}
