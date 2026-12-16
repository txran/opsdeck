package com.tang.wcg.omp.web.system;

import com.baomidou.mybatisplus.core.metadata.IPage;
import com.tang.wcg.omp.common.result.PageResult;
import com.tang.wcg.omp.common.result.Result;
import com.tang.wcg.omp.system.role.Role;
import com.tang.wcg.omp.system.role.RoleCreateRequest;
import com.tang.wcg.omp.system.role.RoleDetailVO;
import com.tang.wcg.omp.system.role.RolePermissionUpdateRequest;
import com.tang.wcg.omp.system.role.RoleService;
import com.tang.wcg.omp.system.role.RoleUpdateRequest;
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
 * 角色管理，仅超级管理员可操作。
 */
@RestController
@RequestMapping("/api/system/role")
@RequiredArgsConstructor
@PreAuthorize("hasRole('SUPER_ADMIN')")
public class RoleController {

    private final RoleService roleService;
    private final UserService userService;
    private final SessionInvalidationService sessionInvalidationService;

    @GetMapping("/page")
    public Result<PageResult<Role>> page(@RequestParam(required = false) String keyword,
                                         @RequestParam(defaultValue = "1") int pageNum,
                                         @RequestParam(defaultValue = "10") int pageSize) {
        IPage<Role> page = roleService.page(keyword, pageNum, pageSize);
        return Result.ok(PageResult.of(page, page.getRecords()));
    }

    @GetMapping("/list")
    public Result<List<Role>> list() {
        return Result.ok(roleService.listAll());
    }

    @GetMapping("/detail")
    public Result<RoleDetailVO> detail(@RequestParam Long id) {
        return Result.ok(new RoleDetailVO(
                roleService.getByIdOrThrow(id), roleService.permissionIdsOf(id)));
    }

    @PostMapping("/create")
    public Result<String> create(@Valid @RequestBody RoleCreateRequest request) {
        return Result.ok(String.valueOf(roleService.create(request).getId()));
    }

    @PostMapping("/update")
    public Result<Void> update(@Valid @RequestBody RoleUpdateRequest request) {
        roleService.update(request);
        return Result.ok();
    }

    @PostMapping("/delete")
    public Result<Void> delete(@RequestParam Long id) {
        roleService.delete(id);
        return Result.ok();
    }

    @PostMapping("/setStatus")
    public Result<Void> setStatus(@RequestParam Long id, @RequestParam boolean enabled) {
        roleService.setStatus(id, enabled);
        if (!enabled) {
            sessionInvalidationService.invalidateUsernames(userService.usernamesOfRole(id));
        }
        return Result.ok();
    }

    @PostMapping("/permission/update")
    public Result<Void> updatePermissions(@Valid @RequestBody RolePermissionUpdateRequest request) {
        roleService.updatePermissions(request);
        sessionInvalidationService.invalidateUsernames(userService.usernamesOfRole(request.roleId()));
        return Result.ok();
    }
}