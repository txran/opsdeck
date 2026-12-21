package com.tang.wcg.opsdeck.web.service;

import com.tang.wcg.opsdeck.application.app.AppCreateRequest;
import com.tang.wcg.opsdeck.application.app.AppQuery;
import com.tang.wcg.opsdeck.application.app.AppService;
import com.tang.wcg.opsdeck.application.app.AppUpdateRequest;
import com.tang.wcg.opsdeck.application.app.AppVO;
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

import java.util.List;

/**
 * 服务定义接口（技术设计 8.4）。
 * <p>
 * 路径固定为 /api/service/{动作}；类名用 ServiceController，实体类仍是 App*（表设计第十二章）。
 */
@RestController
@RequestMapping("/api/service")
@RequiredArgsConstructor
@PreAuthorize("hasAuthority('service:query')")
public class ServiceController {

    private final AppService appService;

    @PostMapping("/create")
    @PreAuthorize("hasAuthority('service:create')")
    public Result<String> create(@Valid @RequestBody AppCreateRequest request) {
        return Result.ok(String.valueOf(appService.create(request)));
    }

    @PostMapping("/update")
    @PreAuthorize("hasAuthority('service:update')")
    public Result<Void> update(@RequestParam Long id, @Valid @RequestBody AppUpdateRequest request) {
        appService.update(id, request);
        return Result.ok();
    }

    @PostMapping("/delete")
    @PreAuthorize("hasAuthority('service:delete')")
    public Result<Void> delete(@RequestParam Long id) {
        appService.delete(id);
        return Result.ok();
    }

    @GetMapping("/page")
    public Result<PageResult<AppVO>> page(@Valid AppQuery query) {
        return Result.ok(appService.page(query));
    }

    /** 下拉用：全部服务 */
    @GetMapping("/list")
    public Result<List<AppVO>> list() {
        AppQuery query = new AppQuery();
        query.setPageSize(200);
        return Result.ok(appService.page(query).getList());
    }

    @GetMapping("/detail")
    public Result<AppVO> detail(@RequestParam Long serviceId) {
        return Result.ok(appService.detail(serviceId));
    }
}
