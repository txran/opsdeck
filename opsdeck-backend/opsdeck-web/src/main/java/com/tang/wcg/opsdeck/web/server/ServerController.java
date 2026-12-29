package com.tang.wcg.opsdeck.web.server;

import com.tang.wcg.opsdeck.common.result.PageResult;
import com.tang.wcg.opsdeck.common.result.Result;
import com.tang.wcg.opsdeck.server.agent.AgentService;
import com.tang.wcg.opsdeck.server.jdk.JdkScanService;
import com.tang.wcg.opsdeck.server.manage.ServerCreateRequest;
import com.tang.wcg.opsdeck.server.manage.ServerDetailVO;
import com.tang.wcg.opsdeck.server.manage.ServerDirRequest;
import com.tang.wcg.opsdeck.server.manage.ServerDirService;
import com.tang.wcg.opsdeck.server.manage.ServerListVO;
import com.tang.wcg.opsdeck.server.manage.ServerPageQuery;
import com.tang.wcg.opsdeck.server.manage.ServerService;
import com.tang.wcg.opsdeck.server.manage.ServerTestConnectionRequest;
import com.tang.wcg.opsdeck.server.manage.ServerUpdateRequest;
import com.tang.wcg.opsdeck.server.metric.MetricService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * 服务器模块接口（技术设计 8.2）。
 * <p>
 * 路径固定为 /api/server/{动作}，参数走 query 或 body，不出现 @PathVariable。
 */
@RestController
@RequestMapping("/api/server")
@RequiredArgsConstructor
@PreAuthorize("hasAuthority('server:query')")
public class ServerController {

    private final ServerService serverService;
    private final ServerDirService serverDirService;
    private final AgentService agentService;
    private final JdkScanService jdkScanService;
    private final MetricService metricService;

    @PostMapping("/create")
    @PreAuthorize("hasAuthority('server:create')")
    public Result<String> create(@Valid @RequestBody ServerCreateRequest request) {
        return Result.ok(String.valueOf(serverService.create(request)));
    }

    @PostMapping("/update")
    @PreAuthorize("hasAuthority('server:update')")
    public Result<Void> update(@RequestParam Long id, @Valid @RequestBody ServerUpdateRequest request) {
        serverService.update(id, request);
        return Result.ok();
    }

    @PostMapping("/delete")
    @PreAuthorize("hasAuthority('server:delete')")
    public Result<Void> delete(@RequestParam Long id) {
        serverService.delete(id);
        return Result.ok();
    }

    @GetMapping("/page")
    public Result<PageResult<ServerListVO>> page(@Valid ServerPageQuery query) {
        return Result.ok(serverService.page(query));
    }

    /** 下拉用：全部服务器（id、名称、类型、状态） */
    @GetMapping("/list")
    public Result<List<ServerListVO>> list() {
        return Result.ok(serverService.list());
    }

    @GetMapping("/detail")
    public Result<ServerDetailVO> detail(@RequestParam Long id) {
        return Result.ok(serverService.detail(id));
    }

    @PostMapping("/testConnection")
    @PreAuthorize("hasAuthority('server:update')")
    public Result<Void> testConnection(@Valid @RequestBody ServerTestConnectionRequest request) {
        serverService.testConnection(request);
        return Result.ok();
    }

    /** 浏览服务器登录用户主目录下的文件与文件夹（选择实例安装目录） */
    @PostMapping("/browseDir")
    @PreAuthorize("hasAuthority('server:update')")
    public Result<ServerDirService.DirListing> browseDir(@RequestBody ServerDirRequest request) {
        return Result.ok(serverDirService.browse(request));
    }

    /** 在服务器登录用户主目录下新建文件夹 */
    @PostMapping("/createDir")
    @PreAuthorize("hasAuthority('server:update')")
    public Result<String> createDir(@RequestBody ServerDirRequest request) {
        return Result.ok(serverDirService.createDir(request));
    }

    @PostMapping("/createRegisterCode")
    @PreAuthorize("hasAuthority('server:agent:install')")
    public Result<String> createRegisterCode() {
        return Result.ok(agentService.createRegisterCode());
    }

    @PostMapping("/resetToken")
    @PreAuthorize("hasAuthority('server:update')")
    public Result<Void> resetToken(@RequestParam Long id) {
        serverService.getByIdInScopeOrThrow(id);
        agentService.resetToken(id);
        return Result.ok();
    }

    @PostMapping("/scanJdk")
    @PreAuthorize("hasAuthority('server:agent:install')")
    public Result<JdkScanService.ScanState> scanJdk(@RequestParam Long id) {
        serverService.getByIdInScopeOrThrow(id);
        return Result.ok(jdkScanService.scan(id));
    }

    @GetMapping("/scanJdkResult")
    public Result<JdkScanService.ScanState> scanJdkResult(@RequestParam Long id) {
        serverService.getByIdInScopeOrThrow(id);
        return Result.ok(jdkScanService.state(id));
    }

    @GetMapping("/jdkList")
    public Result<List<JdkScanService.JdkView>> jdkList(@RequestParam Long id) {
        serverService.getByIdInScopeOrThrow(id);
        return Result.ok(jdkScanService.list(id));
    }

    @PostMapping("/setDefaultJdk")
    @PreAuthorize("hasAuthority('server:update')")
    public Result<Void> setDefaultJdk(@RequestParam Long id, @RequestParam int defaultJdkMajor) {
        serverService.getByIdInScopeOrThrow(id);
        jdkScanService.setDefault(id, defaultJdkMajor);
        return Result.ok();
    }

    @GetMapping("/metrics")
    public Result<List<MetricService.MetricPoint>> metrics(@RequestParam Long id,
                                                           @RequestParam(defaultValue = "1h") String range) {
        serverService.getByIdInScopeOrThrow(id);
        return Result.ok(metricService.series(id, range));
    }
}
