package com.tang.wcg.omp.web.system;

import com.tang.wcg.omp.common.result.Result;
import com.tang.wcg.omp.system.env.EnvCreateRequest;
import com.tang.wcg.omp.system.env.EnvUpdateRequest;
import com.tang.wcg.omp.system.env.Environment;
import com.tang.wcg.omp.system.env.EnvironmentService;
import com.tang.wcg.omp.system.user.UserService;
import com.tang.wcg.omp.web.config.SessionInvalidationService;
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
 * 环境管理，仅超级管理员可操作。左侧部门树由 /api/system/dept/tree 提供。
 */
@RestController
@RequestMapping("/api/system/env")
@RequiredArgsConstructor
@PreAuthorize("hasRole('SUPER_ADMIN')")
public class EnvController {

    private final EnvironmentService environmentService;
    private final UserService userService;
    private final SessionInvalidationService sessionInvalidationService;

    @GetMapping("/list")
    public Result<List<Environment>> list(@RequestParam Long departmentId) {
        return Result.ok(environmentService.listByDepartment(departmentId));
    }

    @PostMapping("/create")
    public Result<String> create(@Valid @RequestBody EnvCreateRequest request) {
        return Result.ok(String.valueOf(environmentService.create(request).getId()));
    }

    @PostMapping("/update")
    public Result<Void> update(@Valid @RequestBody EnvUpdateRequest request) {
        environmentService.update(request);
        return Result.ok();
    }

    @PostMapping("/delete")
    public Result<Void> delete(@RequestParam Long id) {
        environmentService.delete(id);
        return Result.ok();
    }

    @PostMapping("/setStatus")
    public Result<Void> setStatus(@RequestParam Long id, @RequestParam boolean enabled) {
        environmentService.setStatus(id, enabled);
        if (!enabled) {
            sessionInvalidationService.invalidateUsernames(
                    userService.usernamesOfEnvironment(id));
        }
        return Result.ok();
    }
}