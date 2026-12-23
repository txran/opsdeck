package com.tang.wcg.opsdeck.web.deploy;

import com.tang.wcg.opsdeck.application.deploy.DeployCreateRequest;
import com.tang.wcg.opsdeck.application.deploy.DeployPrecheckRequest;
import com.tang.wcg.opsdeck.application.deploy.DeployPrecheckResult;
import com.tang.wcg.opsdeck.application.deploy.DeployQuery;
import com.tang.wcg.opsdeck.application.deploy.DeployService;
import com.tang.wcg.opsdeck.application.deploy.DeployTaskVO;
import com.tang.wcg.opsdeck.application.deploy.PortAllocationRequest;
import com.tang.wcg.opsdeck.application.deploy.PortAllocationResult;
import com.tang.wcg.opsdeck.common.result.PageResult;
import com.tang.wcg.opsdeck.common.result.Result;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * 部署接口（技术设计 8.4）。路径固定、参数走 query/body。
 */
@RestController
@RequestMapping("/api/deploy")
@RequiredArgsConstructor
@PreAuthorize("hasAuthority('deploy:query')")
public class DeployController {

    private final DeployService deployService;

    @PostMapping("/precheck")
    @PreAuthorize("hasAuthority('deploy:create')")
    public Result<DeployPrecheckResult> precheck(@Valid @RequestBody DeployPrecheckRequest request) {
        return Result.ok(deployService.precheck(request));
    }

    @PostMapping("/allocate-ports")
    @PreAuthorize("hasAuthority('deploy:create')")
    public Result<PortAllocationResult> allocatePorts(@Valid @RequestBody PortAllocationRequest request) {
        return Result.ok(deployService.allocatePorts(request));
    }

    @PostMapping("/create")
    @PreAuthorize("hasAuthority('deploy:create')")
    public Result<String> create(@Valid @RequestBody DeployCreateRequest request) {
        return Result.ok(String.valueOf(deployService.create(request)));
    }

    @GetMapping("/page")
    public Result<PageResult<DeployTaskVO>> page(@Valid DeployQuery query) {
        return Result.ok(deployService.page(query));
    }

    @GetMapping("/detail")
    public Result<DeployTaskVO> detail(@RequestParam Long deployId) {
        return Result.ok(deployService.detail(deployId));
    }

    @PostMapping("/retry")
    @PreAuthorize("hasAuthority('deploy:retry')")
    public Result<String> retry(@RequestParam Long deployId) {
        return Result.ok(String.valueOf(deployService.retry(deployId)));
    }
}
