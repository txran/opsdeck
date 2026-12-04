package com.tang.wcg.omp.web.server;

import com.tang.wcg.omp.common.result.PageResult;
import com.tang.wcg.omp.common.result.Result;
import com.tang.wcg.omp.server.agent.AgentService;
import com.tang.wcg.omp.server.jdk.JdkScanService;
import com.tang.wcg.omp.server.jdk.ServerJdk;
import com.tang.wcg.omp.server.manage.ServerCreateRequest;
import com.tang.wcg.omp.server.manage.ServerDetailVO;
import com.tang.wcg.omp.server.manage.ServerListVO;
import com.tang.wcg.omp.server.manage.ServerPageQuery;
import com.tang.wcg.omp.server.manage.ServerService;
import com.tang.wcg.omp.server.manage.ServerTestConnectionRequest;
import com.tang.wcg.omp.server.manage.ServerUpdateRequest;
import com.tang.wcg.omp.server.metric.MetricService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * 服务器管理接口（技术设计 8.2）。Controller 只做参数校验、调用、返回，业务逻辑在 omp-module-server 的 Service。
 */
@RestController
@RequestMapping("/api/servers")
@RequiredArgsConstructor
public class ServerController {

    private final ServerService serverService;
    private final AgentService agentService;
    private final JdkScanService jdkScanService;
    private final MetricService metricService;

    /** 新增（SSH 模式） */
    @PostMapping
    public Result<String> create(@Valid @RequestBody ServerCreateRequest request) {
        return Result.ok(String.valueOf(serverService.create(request)));
    }

    /** 编辑，密码或私钥留空表示不改 */
    @PutMapping("/{id}")
    public Result<Void> update(@PathVariable Long id, @Valid @RequestBody ServerUpdateRequest request) {
        serverService.update(id, request);
        return Result.ok();
    }

    /** 删除 */
    @DeleteMapping("/{id}")
    public Result<Void> delete(@PathVariable Long id) {
        serverService.delete(id);
        return Result.ok();
    }

    /** 分页查询（名称、IP、接入方式、状态、分组） */
    @GetMapping
    public Result<PageResult<ServerListVO>> page(@Valid ServerPageQuery query) {
        return Result.ok(serverService.page(query));
    }

    /** 详情 */
    @GetMapping("/{id}")
    public Result<ServerDetailVO> detail(@PathVariable Long id) {
        return Result.ok(serverService.detail(id));
    }

    /** 测试连接（未保存的表单也可测） */
    @PostMapping("/test-connection")
    public Result<Void> testConnection(@Valid @RequestBody ServerTestConnectionRequest request) {
        serverService.testConnection(request);
        return Result.ok();
    }

    /** 生成 Agent 注册码，一次性、24 小时有效 */
    @PostMapping("/register-code")
    public Result<String> registerCode() {
        return Result.ok(agentService.createRegisterCode());
    }

    /** 重置 Agent 令牌，旧令牌立即失效；新令牌只返回这一次 */
    @PostMapping("/{id}/reset-token")
    public Result<String> resetToken(@PathVariable Long id) {
        return Result.ok(agentService.resetToken(id));
    }

    /** 触发 JDK 扫描（后台执行，用下面的 GET 查进度） */
    @PostMapping("/{id}/jdk/scan")
    public Result<JdkScanService.ScanState> scanJdk(@PathVariable Long id) {
        return Result.ok(jdkScanService.scan(id));
    }

    /** 查询扫描进度与结果 */
    @GetMapping("/{id}/jdk/scan")
    public Result<JdkScanService.ScanState> scanState(@PathVariable Long id) {
        return Result.ok(jdkScanService.state(id));
    }

    /** 该服务器已扫描到的 JDK */
    @GetMapping("/{id}/jdks")
    public Result<List<ServerJdk>> jdks(@PathVariable Long id) {
        return Result.ok(jdkScanService.list(id));
    }

    /** 设为默认 JDK */
    @PostMapping("/{id}/jdks/{jdkId}/default")
    public Result<Void> setDefaultJdk(@PathVariable Long id, @PathVariable Long jdkId) {
        jdkScanService.setDefault(id, jdkId);
        return Result.ok();
    }

    /** 指标曲线：range=1h（默认）/24h/7d */
    @GetMapping("/{id}/metrics")
    public Result<List<MetricService.MetricPoint>> metrics(@PathVariable Long id,
                                                           @RequestParam(defaultValue = "1h") String range) {
        return Result.ok(metricService.series(id, range));
    }
}
