package com.tang.wcg.opsdeck.system.auth;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.tang.wcg.opsdeck.system.EnabledStatus;
import com.tang.wcg.opsdeck.system.dept.Department;
import com.tang.wcg.opsdeck.system.dept.DepartmentMapper;
import com.tang.wcg.opsdeck.system.env.Environment;
import com.tang.wcg.opsdeck.system.env.EnvironmentMapper;
import com.tang.wcg.opsdeck.system.role.Role;
import com.tang.wcg.opsdeck.system.role.RoleMapper;
import com.tang.wcg.opsdeck.system.scope.UserScope;
import com.tang.wcg.opsdeck.system.scope.UserScopeMapper;
import com.tang.wcg.opsdeck.system.user.User;
import com.tang.wcg.opsdeck.system.user.UserMapper;
import com.tang.wcg.opsdeck.system.user.UserRole;
import com.tang.wcg.opsdeck.system.user.UserRoleMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.core.annotation.Order;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.util.UUID;

/**
 * 首次启动初始化 admin：绑定 SUPER_ADMIN 与（总部, dev），首次登录强制改密。
 * 已存在用户时不做任何事。
 */
@Slf4j
@Component
@Order(20)
@RequiredArgsConstructor
public class AdminBootstrap implements ApplicationRunner {

    private static final String ADMIN_USERNAME = "admin";

    private final UserMapper userMapper;
    private final UserRoleMapper userRoleMapper;
    private final UserScopeMapper userScopeMapper;
    private final RoleMapper roleMapper;
    private final DepartmentMapper departmentMapper;
    private final EnvironmentMapper environmentMapper;
    private final PasswordEncoder passwordEncoder;

    @Value("${opsdeck.auth.bootstrap-password:}")
    private String bootstrapPassword;

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void run(ApplicationArguments args) {
        Department dept = departmentMapper.selectById(1L);
        Environment env = environmentMapper.selectById(1L);
        if (dept == null || env == null) {
            throw new IllegalStateException(
                    "权限初始化失败：请先执行 upgrade/20261211-01-permission-management.sql，"
                            + "确保存在总部(1)与 dev(1)环境");
        }

        User user = userMapper.selectOne(Wrappers.<User>lambdaQuery()
                .eq(User::getUsername, ADMIN_USERNAME)
                .last("LIMIT 1"));
        boolean created = false;
        if (user == null) {
            String password = bootstrapPassword;
            boolean generated = password == null || password.isBlank();
            if (generated) {
                password = UUID.randomUUID().toString().replace("-", "").substring(0, 12);
            }
            user = new User();
            user.setUsername(ADMIN_USERNAME);
            user.setDisplayName("超级管理员");
            user.setPasswordHash(passwordEncoder.encode(password));
            user.setStatus(EnabledStatus.ENABLED);
            user.setMustChangePassword(true);
            userMapper.insert(user);
            created = true;
            if (generated) {
                log.warn("已创建初始管理员 admin，初始密码：{}（首次登录必须修改）", password);
            } else {
                log.warn("已创建初始管理员 admin，密码来自 OPSDECK_BOOTSTRAP_PASSWORD（首次登录必须修改）");
            }
        }

        Role role = roleMapper.selectOne(Wrappers.<Role>lambdaQuery()
                .eq(Role::getRoleCode, "SUPER_ADMIN")
                .last("LIMIT 1"));
        if (role == null) {
            role = new Role();
            role.setRoleCode("SUPER_ADMIN");
            role.setRoleName("超级管理员");
            role.setBuiltIn(true);
            role.setSort(0);
            role.setStatus(EnabledStatus.ENABLED);
            roleMapper.insert(role);
        }

        Long roleCount = userRoleMapper.selectCount(Wrappers.<UserRole>lambdaQuery()
                .eq(UserRole::getUserId, user.getId())
                .eq(UserRole::getRoleId, role.getId()));
        if (roleCount == null || roleCount == 0) {
            UserRole userRole = new UserRole();
            userRole.setUserId(user.getId());
            userRole.setRoleId(role.getId());
            userRoleMapper.insert(userRole);
        }

        Long scopeCount = userScopeMapper.selectCount(Wrappers.<UserScope>lambdaQuery()
                .eq(UserScope::getUserId, user.getId())
                .eq(UserScope::getDepartmentId, 1L)
                .eq(UserScope::getEnvironmentId, 1L));
        if (scopeCount == null || scopeCount == 0) {
            UserScope scope = new UserScope();
            scope.setUserId(user.getId());
            scope.setDepartmentId(1L);
            scope.setEnvironmentId(1L);
            userScopeMapper.insert(scope);
        }

        if (!created) {
            log.info("初始管理员 admin 已存在，已校验角色与授权范围");
        }
    }
}