package com.tang.wcg.omp.web.version;

import com.tang.wcg.omp.application.version.AppVersionService;
import com.tang.wcg.omp.application.version.AppVersionVO;
import com.tang.wcg.omp.common.result.Result;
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
import org.springframework.web.multipart.MultipartFile;

import java.util.List;

/**
 * 服务版本接口（技术设计 8.4）。上传入口在服务级，PRD FR-08。
 */
@RestController
@RequestMapping("/api/apps/{appId}/versions")
@RequiredArgsConstructor
public class VersionController {

    private final AppVersionService versionService;

    /** 上传 jar（multipart），版本号与变更说明作为表单字段 */
    @PostMapping
    public Result<String> upload(@PathVariable Long appId,
                               @RequestParam("file") MultipartFile file,
                               @RequestParam("versionNo") String versionNo,
                               @RequestParam(value = "changeNote", required = false) String changeNote) {
        return Result.ok(String.valueOf(versionService.upload(appId, file, versionNo, changeNote)));
    }

    @GetMapping
    public Result<List<AppVersionVO>> list(@PathVariable Long appId) {
        return Result.ok(versionService.list(appId));
    }

    /** 启用或禁用版本：禁用后不能用于新部署，不影响已运行的实例 */
    @PutMapping("/{versionId}/enabled")
    public Result<Void> setEnabled(@PathVariable Long appId,
                                   @PathVariable Long versionId,
                                   @RequestBody EnabledRequest request) {
        versionService.setEnabled(appId, versionId, Boolean.TRUE.equals(request.enabled()));
        return Result.ok();
    }

    @DeleteMapping("/{versionId}")
    public Result<Void> delete(@PathVariable Long appId, @PathVariable Long versionId) {
        versionService.delete(appId, versionId);
        return Result.ok();
    }

    /** 启用状态入参 */
    public record EnabledRequest(Boolean enabled) {
    }
}
