package com.tang.wcg.omp.web.instance;

import com.tang.wcg.omp.application.deploy.DeployService;
import com.tang.wcg.omp.application.instance.AppInstanceVO;
import com.tang.wcg.omp.application.instance.InstanceAdoptRequest;
import com.tang.wcg.omp.application.instance.InstanceConfigRequest;
import com.tang.wcg.omp.application.instance.InstanceQuery;
import com.tang.wcg.omp.application.instance.InstanceService;
import com.tang.wcg.omp.application.version.AppVersion;
import com.tang.wcg.omp.common.result.PageResult;
import com.tang.wcg.omp.common.result.Result;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.nio.charset.StandardCharsets;
import java.util.List;

/**
 * 实例接口（技术设计 8.4）。
 */
@RestController
@RequestMapping("/api/instances")
@RequiredArgsConstructor
public class InstanceController {

    private final InstanceService instanceService;
    private final DeployService deployService;

    @GetMapping
    public Result<PageResult<AppInstanceVO>> page(@Valid InstanceQuery query) {
        return Result.ok(instanceService.page(query));
    }

    @GetMapping("/{id}")
    public Result<AppInstanceVO> detail(@PathVariable Long id) {
        return Result.ok(instanceService.detail(id));
    }

    /** 编辑实例的启动配置，JDK 也可逐实例切换 */
    @PutMapping("/{id}/config")
    public Result<Void> updateConfig(@PathVariable Long id, @RequestBody InstanceConfigRequest request) {
        instanceService.updateConfig(id, request);
        return Result.ok();
    }

    /** 在线查看日志尾部 */
    @GetMapping("/{id}/log")
    public Result<String> log(@PathVariable Long id, @RequestParam(defaultValue = "500") int lines) {
        return Result.ok(instanceService.log(id, Math.min(5000, Math.max(1, lines))));
    }

    /** 下载完整日志：直接以文本附件返回，不落盘 */
    @GetMapping("/{id}/log/download")
    public ResponseEntity<byte[]> downloadLog(@PathVariable Long id) {
        AppInstanceVO instance = instanceService.detail(id);
        String text = instanceService.log(id, 5000);
        String fileName = instance.getServiceCode() + "-" + instance.getPort() + ".log";
        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"" + fileName + "\"")
                .contentType(MediaType.TEXT_PLAIN)
                .body(text.getBytes(StandardCharsets.UTF_8));
    }

    @PostMapping("/{id}/start")
    public Result<Void> start(@PathVariable Long id) {
        instanceService.start(id);
        return Result.ok();
    }

    @PostMapping("/{id}/stop")
    public Result<Void> stop(@PathVariable Long id) {
        instanceService.stop(id);
        return Result.ok();
    }

    @PostMapping("/{id}/restart")
    public Result<Void> restart(@PathVariable Long id) {
        instanceService.restart(id);
        return Result.ok();
    }

    /** 批量启停：action=START/STOP/RESTART */
    @PostMapping("/batch")
    public Result<InstanceService.BatchResult> batch(@RequestBody BatchRequest request) {
        return Result.ok(instanceService.batch(request.action(), request.instanceIds()));
    }

    /** 纳管服务器上已有的实例 */
    @PostMapping("/adopt")
    public Result<String> adopt(@Valid @RequestBody InstanceAdoptRequest request) {
        return Result.ok(String.valueOf(instanceService.adopt(request)));
    }

    /** 可回滚的历史版本：该服务的其他版本，按上传时间倒序 */
    @GetMapping("/{id}/rollback-targets")
    public Result<List<AppVersion>> rollbackTargets(@PathVariable Long id) {
        return Result.ok(instanceService.rollbackTargets(id));
    }

    /** 回滚到指定版本：走与部署相同的流程，失败会自动恢复原版本 */
    @PostMapping("/{id}/rollback")
    public Result<String> rollback(@PathVariable Long id, @RequestBody RollbackRequest request) {
        return Result.ok(String.valueOf(deployService.rollback(id, request.versionId())));
    }

    /** 批量操作入参 */
    public record BatchRequest(String action, List<Long> instanceIds) {
    }

    /** 回滚入参 */
    public record RollbackRequest(Long versionId) {
    }
}
