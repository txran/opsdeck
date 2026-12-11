package com.tang.wcg.omp.system.permission;

import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * 代码定义的权限目录。启动时由 {@link PermissionInitializer} 同步到 omp_permission。
 * <p>
 * 节点顺序必须父节点在前；parentCode 为 null 表示顶级。
 */
public final class PermissionCatalog {

    private PermissionCatalog() {
    }

    public record PermissionDef(
            String code,
            String name,
            PermissionType type,
            String parentCode,
            String routePath,
            String component,
            String icon,
            int sort
    ) {
    }

    private static final List<PermissionDef> DEFINITIONS = List.of(
            def("menu:dashboard", "看板", PermissionType.MENU, null, "/dashboard", "dashboard/DashboardView", "Odometer", 10),

            def("menu:server", "服务器", PermissionType.MENU, null, "/servers", "server/ServerListView", "Monitor", 20),
            def("server:query", "查询服务器", PermissionType.BUTTON, "menu:server", null, null, null, 1),
            def("server:create", "新增服务器", PermissionType.BUTTON, "menu:server", null, null, null, 2),
            def("server:update", "编辑服务器", PermissionType.BUTTON, "menu:server", null, null, null, 3),
            def("server:delete", "删除服务器", PermissionType.BUTTON, "menu:server", null, null, null, 4),
            def("server:agent:install", "安装 Agent", PermissionType.BUTTON, "menu:server", null, null, null, 5),
            def("server:adopt", "纳管实例", PermissionType.BUTTON, "menu:server", null, null, null, 6),

            def("menu:service", "服务", PermissionType.MENU, null, "/apps", "app/AppListView", "Box", 30),
            def("service:query", "查询服务", PermissionType.BUTTON, "menu:service", null, null, null, 1),
            def("service:create", "新建服务", PermissionType.BUTTON, "menu:service", null, null, null, 2),
            def("service:update", "编辑服务", PermissionType.BUTTON, "menu:service", null, null, null, 3),
            def("service:delete", "删除服务", PermissionType.BUTTON, "menu:service", null, null, null, 4),
            def("version:upload", "上传版本", PermissionType.BUTTON, "menu:service", null, null, null, 5),
            def("version:enable", "启用版本", PermissionType.BUTTON, "menu:service", null, null, null, 6),
            def("version:disable", "禁用版本", PermissionType.BUTTON, "menu:service", null, null, null, 7),
            def("version:download", "下载版本", PermissionType.BUTTON, "menu:service", null, null, null, 8),
            def("version:clean", "清理版本文件", PermissionType.BUTTON, "menu:service", null, null, null, 9),
            def("instance:query", "查询实例", PermissionType.BUTTON, "menu:service", null, null, null, 10),
            def("instance:update", "编辑实例配置", PermissionType.BUTTON, "menu:service", null, null, null, 11),
            def("instance:start", "启动实例", PermissionType.BUTTON, "menu:service", null, null, null, 12),
            def("instance:stop", "停止实例", PermissionType.BUTTON, "menu:service", null, null, null, 13),
            def("deploy:create", "部署", PermissionType.BUTTON, "menu:service", null, null, null, 14),
            def("deploy:rollback", "回滚", PermissionType.BUTTON, "menu:service", null, null, null, 15),
            def("deploy:query", "查询部署任务", PermissionType.BUTTON, "menu:service", null, null, null, 16),
            def("deploy:retry", "重试部署", PermissionType.BUTTON, "menu:service", null, null, null, 17),
            def("release:query", "查询发布记录", PermissionType.BUTTON, "menu:service", null, null, null, 18),

            def("menu:system", "系统管理", PermissionType.DIR, null, null, null, "Setting", 90),
            def("menu:system:config", "系统配置", PermissionType.MENU, "menu:system", "/settings", "settings/SettingsView", "Tools", 1),
            def("menu:system:user", "用户管理", PermissionType.MENU, "menu:system", "/system/users", "system/UserView", "User", 2),
            def("menu:system:role", "角色管理", PermissionType.MENU, "menu:system", "/system/roles", "system/RoleView", "UserFilled", 3),
            def("menu:system:permission", "权限管理", PermissionType.MENU, "menu:system", "/system/permissions", "system/PermissionView", "Lock", 4),
            def("menu:system:dept", "部门管理", PermissionType.MENU, "menu:system", "/system/departments", "system/DepartmentView", "OfficeBuilding", 5),
            def("menu:system:env", "环境管理", PermissionType.MENU, "menu:system", "/system/environments", "system/EnvironmentView", "Place", 6),
            def("menu:system:audit", "操作台账", PermissionType.MENU, "menu:system", "/system/audit", "system/AuditView", "Document", 7),
            def("system:audit:query", "查询操作台账", PermissionType.BUTTON, "menu:system:audit", null, null, null, 1)
    );

    public static List<PermissionDef> definitions() {
        return DEFINITIONS;
    }

    public static Set<String> allCodes() {
        Set<String> codes = new LinkedHashSet<>();
        for (PermissionDef def : DEFINITIONS) {
            codes.add(def.code());
        }
        return Set.copyOf(codes);
    }

    private static PermissionDef def(String code, String name, PermissionType type, String parentCode,
                                     String routePath, String component, String icon, int sort) {
        return new PermissionDef(code, name, type, parentCode, routePath, component, icon, sort);
    }
}