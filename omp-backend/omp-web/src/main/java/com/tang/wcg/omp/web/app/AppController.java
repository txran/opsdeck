package com.tang.wcg.omp.web.app;

import com.tang.wcg.omp.application.app.AppCreateRequest;
import com.tang.wcg.omp.application.app.AppQuery;
import com.tang.wcg.omp.application.app.AppService;
import com.tang.wcg.omp.application.app.AppUpdateRequest;
import com.tang.wcg.omp.application.app.AppVO;
import com.tang.wcg.omp.common.result.PageResult;
import com.tang.wcg.omp.common.result.Result;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 服务定义接口（技术设计 8.4）。
 */
@RestController
@RequestMapping("/api/apps")
@RequiredArgsConstructor
public class AppController {

    private final AppService appService;

    @PostMapping
    public Result<String> create(@Valid @RequestBody AppCreateRequest request) {
        // 雪花 ID 超出 JS 安全整数范围，统一按字符串返回
        return Result.ok(String.valueOf(appService.create(request)));
    }

    @PutMapping("/{id}")
    public Result<Void> update(@PathVariable Long id, @Valid @RequestBody AppUpdateRequest request) {
        appService.update(id, request);
        return Result.ok();
    }

    @DeleteMapping("/{id}")
    public Result<Void> delete(@PathVariable Long id) {
        appService.delete(id);
        return Result.ok();
    }

    @GetMapping
    public Result<PageResult<AppVO>> page(@Valid AppQuery query) {
        return Result.ok(appService.page(query));
    }

    @GetMapping("/{id}")
    public Result<AppVO> detail(@PathVariable Long id) {
        return Result.ok(appService.detail(id));
    }
}
