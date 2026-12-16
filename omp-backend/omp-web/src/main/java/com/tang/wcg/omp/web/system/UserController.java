package com.tang.wcg.omp.web.system;

import com.baomidou.mybatisplus.core.metadata.IPage;
import com.tang.wcg.omp.common.result.PageResult;
import com.tang.wcg.omp.common.result.Result;
import com.tang.wcg.omp.system.auth.UserPrincipal;
import com.tang.wcg.omp.system.user.User;
import com.tang.wcg.omp.system.user.UserCreateRequest;
import com.tang.wcg.omp.system.user.UserDetailVO;
import com.tang.wcg.omp.system.user.UserResetPasswordRequest;
import com.tang.wcg.omp.system.user.UserService;
import com.tang.wcg.omp.web.config.SessionInvalidationService;
import com.tang.wcg.omp.system.user.UserUpdateRequest;
import com.tang.wcg.omp.system.user.UserVO;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * 用户管理，仅超级管理员可操作。
 */
@RestController
@RequestMapping("/api/system/user")
@RequiredArgsConstructor
@PreAuthorize("hasRole('SUPER_ADMIN')")
public class UserController {

    private final UserService userService;
    private final SessionInvalidationService sessionInvalidationService;

    @GetMapping("/page")
    public Result<PageResult<UserVO>> page(@RequestParam(required = false) String keyword,
                                           @RequestParam(defaultValue = "1") int pageNum,
                                           @RequestParam(defaultValue = "10") int pageSize) {
        IPage<User> page = userService.page(keyword, pageNum, pageSize);
        List<UserVO> list = page.getRecords().stream().map(userService::toVO).toList();
        return Result.ok(PageResult.of(page, list));
    }

    @GetMapping("/detail")
    public Result<UserDetailVO> detail(@RequestParam Long id) {
        return Result.ok(userService.detail(id));
    }

    @PostMapping("/create")
    public Result<String> create(@Valid @RequestBody UserCreateRequest request) {
        return Result.ok(String.valueOf(userService.create(request)));
    }

    @PostMapping("/update")
    public Result<Void> update(@Valid @RequestBody UserUpdateRequest request) {
        userService.update(request);
        sessionInvalidationService.invalidateUsername(
                userService.getByIdOrThrow(request.id()).getUsername());
        return Result.ok();
    }

    @PostMapping("/delete")
    public Result<Void> delete(@RequestParam Long id,
                               @AuthenticationPrincipal UserPrincipal principal) {
        String username = userService.getByIdOrThrow(id).getUsername();
        userService.delete(id, principal.getUserId());
        sessionInvalidationService.invalidateUsername(username);
        return Result.ok();
    }

    @PostMapping("/setStatus")
    public Result<Void> setStatus(@RequestParam Long id, @RequestParam boolean enabled,
                                  @AuthenticationPrincipal UserPrincipal principal) {
        User user = userService.getByIdOrThrow(id);
        userService.setStatus(id, enabled, principal.getUserId());
        if (!enabled) {
            sessionInvalidationService.invalidateUsername(user.getUsername());
        }
        return Result.ok();
    }

    @PostMapping("/resetPassword")
    public Result<Void> resetPassword(@Valid @RequestBody UserResetPasswordRequest request) {
        User user = userService.getByIdOrThrow(request.id());
        userService.resetPassword(request.id(), request.passwordCipher());
        sessionInvalidationService.invalidateUsername(user.getUsername());
        return Result.ok();
    }
}