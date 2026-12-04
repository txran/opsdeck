package com.tang.wcg.omp.web.release;

import com.tang.wcg.omp.application.app.AppService;
import com.tang.wcg.omp.application.release.ReleaseRecord;
import com.tang.wcg.omp.application.release.ReleaseRecordService;
import com.tang.wcg.omp.common.result.Result;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * 发布记录接口（技术设计 8.4 GET /api/apps/{id}/releases）。
 */
@RestController
@RequestMapping("/api/apps/{appId}/releases")
@RequiredArgsConstructor
public class ReleaseController {

    private final ReleaseRecordService releaseService;
    private final AppService appService;

    @GetMapping
    public Result<List<ReleaseRecord>> list(@PathVariable Long appId,
                                            @RequestParam(defaultValue = "100") int limit) {
        appService.getByIdOrThrow(appId);
        return Result.ok(releaseService.listByApp(appId, limit));
    }
}
