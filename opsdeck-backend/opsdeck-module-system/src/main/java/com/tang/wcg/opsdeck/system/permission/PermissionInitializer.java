package com.tang.wcg.opsdeck.system.permission;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import lombok.RequiredArgsConstructor;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.core.annotation.Order;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.util.HashMap;
import java.util.Map;
import java.util.Set;

/**
 * 启动时同步权限目录：缺失节点插入，已存在节点只更新结构字段。
 * 不覆盖页面可编辑的 perm_name / sort / icon / visible。
 */
@Component
@Order(10)
@RequiredArgsConstructor
public class PermissionInitializer implements ApplicationRunner {

    private final PermissionMapper permissionMapper;

    @Override
    @Transactional
    public void run(ApplicationArguments args) {
        Map<String, Permission> byCode = new HashMap<>();
        for (Permission permission : permissionMapper.selectList(Wrappers.<Permission>lambdaQuery())) {
            byCode.put(permission.getPermCode(), permission);
        }

        for (PermissionCatalog.PermissionDef def : PermissionCatalog.definitions()) {
            Permission existing = byCode.get(def.code());
            Long parentId = null;
            if (def.parentCode() != null) {
                Permission parent = byCode.get(def.parentCode());
                if (parent == null) {
                    throw new IllegalStateException("权限目录父节点未定义：" + def.parentCode());
                }
                parentId = parent.getId();
            }
            if (existing == null) {
                Permission permission = new Permission();
                permission.setParentId(parentId);
                permission.setPermCode(def.code());
                permission.setPermName(def.name());
                permission.setPermType(def.type());
                permission.setRoutePath(def.routePath());
                permission.setComponent(def.component());
                permission.setIcon(def.icon());
                permission.setSort(def.sort());
                permission.setVisible(true);
                permission.setBuiltIn(true);
                try {
                    permissionMapper.insert(permission);
                    byCode.put(def.code(), permission);
                } catch (DuplicateKeyException e) {
                    // 多实例同时首启：另一个实例已插入，转为更新结构
                    Permission concurrent = permissionMapper.selectOne(Wrappers.<Permission>lambdaQuery()
                            .eq(Permission::getPermCode, def.code())
                            .last("LIMIT 1"));
                    if (concurrent == null) {
                        throw e;
                    }
                    applyStructure(concurrent, parentId, def);
                    permissionMapper.updateById(concurrent);
                    byCode.put(def.code(), concurrent);
                }
            } else {
                applyStructure(existing, parentId, def);
                permissionMapper.updateById(existing);
            }
        }

        // 权限目录已移除的内置菜单（例如合并后的旧环境管理菜单）清理掉
        Set<String> definedCodes = PermissionCatalog.allCodes();
        for (Permission permission : byCode.values()) {
            if (Boolean.TRUE.equals(permission.getBuiltIn())
                    && !definedCodes.contains(permission.getPermCode())) {
                permissionMapper.deleteById(permission.getId());
            }
        }
    }

    private void applyStructure(Permission permission, Long parentId,
                                PermissionCatalog.PermissionDef def) {
        permission.setParentId(parentId);
        permission.setPermType(def.type());
        permission.setRoutePath(def.routePath());
        permission.setComponent(def.component());
        permission.setBuiltIn(true);
    }
}