package com.tang.wcg.opsdeck.web.instance;

import com.tang.wcg.opsdeck.application.deploy.DeployService;
import com.tang.wcg.opsdeck.application.instance.AppInstanceVO;
import com.tang.wcg.opsdeck.application.instance.InstanceAdoptRequest;
import com.tang.wcg.opsdeck.application.instance.InstanceConfigRequest;
import com.tang.wcg.opsdeck.application.instance.InstanceQuery;
import com.tang.wcg.opsdeck.application.instance.InstanceService;
import com.tang.wcg.opsdeck.application.version.AppVersion;
import com.tang.wcg.opsdeck.common.result.PageResult;
import com.tang.wcg.opsdeck.common.result.Result;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.nio.charset.StandardCharsets;
import java.util.List;

/**
 * 实例接口（技术设计 8.4）。路径固定、参数走 query/body，不出现路径变量。
 */
@RestController
@RequestMapping("/api/instance")
@RequiredArgsConstructor
@PreAuthorize("hasAuthority('instance:query')")
public class InstanceController {

    private final InstanceService instanceService;
    private final DeployService deployService;

    @GetMapping("/page")
    public Result<PageResult<AppInstanceVO>> page(@Valid InstanceQuery query) {
        return Result.ok(instanceService.page(query));
    }

    /** 某服务或某服务器下的实例（二选一） */
    @GetMapping("/list")
    public Result<List<AppInstanceVO>> list(@RequestParam(required = false) Long serviceId,
                                            @RequestParam(required = false) Long serverId) {
        if (serviceId != null) {
            return Result.ok(instanceService.listByService(serviceId));
        }
        if (serverId != null) {
            return Result.ok(instanceService.listByServer(serverId));
        }
        return Result.ok(List.of());
    }

    @GetMapping("/detail")
    public Result<AppInstanceVO> detail(@RequestParam Long instanceId) {
        return Result.ok(instanceService.detail(instanceId));
    }

    @PostMapping("/updateConfig")
    @PreAuthorize("hasAuthority('instance:update')")
    public Result<Void> updateConfig(@RequestParam Long instanceId,
                                     @RequestBody InstanceConfigRequest request) {
        instanceService.updateConfig(instanceId, request);
        return Result.ok();
    }

    @GetMapping("/log")
    public Result<String> log(@RequestParam Long instanceId,
                              @RequestParam(defaultValue = "500") int lines) {
        return Result.ok(instanceService.log(instanceId, Math.min(5000, Math.max(1, lines))));
    }

    @GetMapping("/logDownload")
    public ResponseEntity<byte[]> downloadLog(@RequestParam Long instanceId) {
        AppInstanceVO instance = instanceService.detail(instanceId);
        String text = instanceService.log(instanceId, 5000);
        String fileName = instance.getServiceCode() + "-" + instance.getPort() + ".log";
        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"" + fileName + "\"")
                .contentType(MediaType.TEXT_PLAIN)
                .body(text.getBytes(StandardCharsets.UTF_8));
    }

    @PostMapping("/start")
    @PreAuthorize("hasAuthority('instance:start')")
    public Result<Void> start(@RequestParam Long instanceId) {
        instanceService.start(instanceId);
        return Result.ok();
    }

    @PostMapping("/stop")
    @PreAuthorize("hasAuthority('instance:stop')")
    public Result<Void> stop(@RequestParam Long instanceId) {
        instanceService.stop(instanceId);
        return Result.ok();
    }

    @PostMapping("/restart")
    @PreAuthorize("hasAuthority('instance:start') or hasAuthority('instance:stop')")
    public Result<Void> restart(@RequestParam Long instanceId) {
        instanceService.restart(instanceId);
        return Result.ok();
    }

    @PostMapping("/batchStartStop")
    @PreAuthorize("hasAuthority('instance:start') or hasAuthority('instance:stop')")
    public Result<InstanceService.BatchResult> batch(@RequestBody BatchRequest request) {
        return Result.ok(instanceService.batch(request.action(), request.instanceIds()));
    }

    @PostMapping("/adopt")
    @PreAuthorize("hasAuthority('server:adopt')")
    public Result<String> adopt(@Valid @RequestBody InstanceAdoptRequest request) {
        return Result.ok(String.valueOf(instanceService.adopt(request)));
    }

    @GetMapping("/rollbackTargets")
    public Result<List<AppVersion>> rollbackTargets(@RequestParam Long instanceId) {
        return Result.ok(instanceService.rollbackTargets(instanceId));
    }

    @PostMapping("/rollback")
    @PreAuthorize("hasAuthority('deploy:rollback')")
    public Result<String> rollback(@RequestBody RollbackRequest request) {
        return Result.ok(String.valueOf(deployService.rollback(request.instanceId(), request.versionId())));
    }

    public record BatchRequest(String action, List<Long> instanceIds) {
    }

    public record RollbackRequest(Long instanceId, Long versionId) {
    }
}
