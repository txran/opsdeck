package com.tang.wcg.opsdeck.web.service;

import com.tang.wcg.opsdeck.application.app.AppService;
import com.tang.wcg.opsdeck.application.release.ReleaseRecord;
import com.tang.wcg.opsdeck.application.release.ReleaseRecordService;
import com.tang.wcg.opsdeck.common.result.PageResult;
import com.tang.wcg.opsdeck.common.result.Result;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * 发布记录接口（技术设计 8.4）。
 */
@RestController
@RequestMapping("/api/service/release")
@RequiredArgsConstructor
@PreAuthorize("hasAuthority('release:query')")
public class ReleaseController {

    private final ReleaseRecordService releaseService;
    private final AppService appService;

    @GetMapping("/page")
    public Result<PageResult<ReleaseRecord>> page(@RequestParam Long serviceId,
                                                  @RequestParam(defaultValue = "1") int pageNum,
                                                  @RequestParam(defaultValue = "100") int pageSize) {
        appService.getByIdOrThrow(serviceId);
        return Result.ok(releaseService.page(serviceId, pageNum, pageSize));
    }
}
