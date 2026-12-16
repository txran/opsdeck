package com.tang.wcg.omp.web.system;

import com.tang.wcg.omp.common.result.Result;
import com.tang.wcg.omp.system.dept.DeptCreateRequest;
import com.tang.wcg.omp.system.dept.DeptUpdateRequest;
import com.tang.wcg.omp.system.dept.DeptVO;
import com.tang.wcg.omp.system.dept.DepartmentService;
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
 * 部门管理，仅超级管理员可操作。
 */
@RestController
@RequestMapping("/api/system/dept")
@RequiredArgsConstructor
@PreAuthorize("hasRole('SUPER_ADMIN')")
public class DeptController {

    private final DepartmentService departmentService;
    private final UserService userService;
    private final SessionInvalidationService sessionInvalidationService;

    @GetMapping("/tree")
    public Result<List<DeptVO>> tree() {
        return Result.ok(departmentService.tree());
    }

    @PostMapping("/create")
    public Result<String> create(@Valid @RequestBody DeptCreateRequest request) {
        return Result.ok(String.valueOf(departmentService.create(request)));
    }

    @PostMapping("/update")
    public Result<Void> update(@Valid @RequestBody DeptUpdateRequest request) {
        departmentService.update(request);
        return Result.ok();
    }

    @PostMapping("/delete")
    public Result<Void> delete(@RequestParam Long id) {
        departmentService.delete(id);
        return Result.ok();
    }

    @PostMapping("/setStatus")
    public Result<Void> setStatus(@RequestParam Long id, @RequestParam boolean enabled) {
        departmentService.setStatus(id, enabled);
        if (!enabled) {
            sessionInvalidationService.invalidateUsernames(
                    userService.usernamesOfDepartments(departmentService.subtreeIds(id)));
        }
        return Result.ok();
    }
}