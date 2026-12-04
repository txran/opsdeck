package com.tang.wcg.omp.web.deploy;

import com.tang.wcg.omp.application.deploy.DeployCreateRequest;
import com.tang.wcg.omp.application.deploy.DeployPrecheckRequest;
import com.tang.wcg.omp.application.deploy.DeployPrecheckResult;
import com.tang.wcg.omp.application.deploy.DeployQuery;
import com.tang.wcg.omp.application.deploy.DeployService;
import com.tang.wcg.omp.application.deploy.DeployTaskVO;
import com.tang.wcg.omp.common.result.PageResult;
import com.tang.wcg.omp.common.result.Result;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 部署任务接口（技术设计 8.4）。
 */
@RestController
@RequestMapping("/api/deploys")
@RequiredArgsConstructor
public class DeployController {

    private final DeployService deployService;

    /** 预检：通过后才能提交，页面在部署弹窗里实时展示结果 */
    @PostMapping("/precheck")
    public Result<DeployPrecheckResult> precheck(@Valid @RequestBody DeployPrecheckRequest request) {
        return Result.ok(deployService.precheck(request));
    }

    @PostMapping
    public Result<String> create(@Valid @RequestBody DeployCreateRequest request) {
        return Result.ok(String.valueOf(deployService.create(request)));
    }

    @GetMapping
    public Result<PageResult<DeployTaskVO>> page(@Valid DeployQuery query) {
        return Result.ok(deployService.page(query));
    }

    /** 任务详情：含逐实例的步骤与日志，前端每 2 秒轮询 */
    @GetMapping("/{id}")
    public Result<DeployTaskVO> detail(@PathVariable Long id) {
        return Result.ok(deployService.detail(id));
    }

    /** 重试失败的任务项 */
    @PostMapping("/{id}/retry")
    public Result<String> retry(@PathVariable Long id) {
        return Result.ok(String.valueOf(deployService.retry(id)));
    }
}
