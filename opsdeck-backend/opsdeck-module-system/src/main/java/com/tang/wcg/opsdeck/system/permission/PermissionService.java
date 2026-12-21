package com.tang.wcg.opsdeck.system.permission;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.tang.wcg.opsdeck.common.exception.BizException;
import com.tang.wcg.opsdeck.system.SystemErrorCode;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 权限树查询与显示字段维护。结构由代码同步，页面只改名称/排序/图标。
 */
@Service
@RequiredArgsConstructor
public class PermissionService {

    private final PermissionMapper permissionMapper;

    public List<PermissionVO> tree() {
        List<Permission> all = listAll();
        Map<Long, PermissionVO> nodes = new HashMap<>();
        for (Permission permission : all) {
            nodes.put(permission.getId(), toVO(permission));
        }
        List<PermissionVO> roots = new ArrayList<>();
        for (Permission permission : all) {
            PermissionVO node = nodes.get(permission.getId());
            if (permission.getParentId() == null) {
                roots.add(node);
            } else {
                PermissionVO parent = nodes.get(permission.getParentId());
                if (parent != null) {
                    parent.getChildren().add(node);
                }
            }
        }
        return roots;
    }

    public List<MenuVO> menuTree(boolean superAdmin, Set<String> codes) {
        List<Permission> all = listAll();
        Map<Long, List<Permission>> children = new HashMap<>();
        for (Permission permission : all) {
            children.computeIfAbsent(permission.getParentId(), key -> new ArrayList<>()).add(permission);
        }
        return buildMenus(null, children, superAdmin, codes);
    }

    public Set<String> codesOf(Long userId) {
        return new LinkedHashSet<>(permissionMapper.selectCodesByUserId(userId));
    }

    public void updateDisplay(PermissionUpdateRequest request) {
        Permission permission = permissionMapper.selectById(request.id());
        if (permission == null) {
            throw new BizException(SystemErrorCode.PERMISSION_NOT_EDITABLE);
        }
        permission.setPermName(request.permName().trim());
        permission.setSort(request.sort() == null ? permission.getSort() : request.sort());
        permission.setIcon(request.icon());
        permissionMapper.updateById(permission);
    }

    private List<MenuVO> buildMenus(Long parentId, Map<Long, List<Permission>> children,
                                    boolean superAdmin, Set<String> codes) {
        List<MenuVO> result = new ArrayList<>();
        for (Permission permission : children.getOrDefault(parentId, List.of())) {
            if (permission.getPermType() == PermissionType.BUTTON || !Boolean.TRUE.equals(permission.getVisible())) {
                continue;
            }
            if (permission.getPermType() == PermissionType.MENU) {
                if (superAdmin || codes.contains(permission.getPermCode())) {
                    result.add(toMenu(permission));
                }
                continue;
            }
            List<MenuVO> sub = buildMenus(permission.getId(), children, superAdmin, codes);
            if (superAdmin || !sub.isEmpty()) {
                MenuVO menu = toMenu(permission);
                menu.setChildren(sub);
                result.add(menu);
            }
        }
        result.sort(Comparator.comparing(MenuVO::getSort, Comparator.nullsLast(Integer::compareTo)));
        return result;
    }

    private List<Permission> listAll() {
        return permissionMapper.selectList(Wrappers.<Permission>lambdaQuery()
                .orderByAsc(Permission::getSort)
                .orderByAsc(Permission::getId));
    }

    private PermissionVO toVO(Permission permission) {
        PermissionVO vo = new PermissionVO();
        vo.setId(permission.getId());
        vo.setParentId(permission.getParentId());
        vo.setPermCode(permission.getPermCode());
        vo.setPermName(permission.getPermName());
        vo.setPermType(permission.getPermType());
        vo.setRoutePath(permission.getRoutePath());
        vo.setComponent(permission.getComponent());
        vo.setIcon(permission.getIcon());
        vo.setSort(permission.getSort());
        vo.setVisible(permission.getVisible());
        return vo;
    }

    private MenuVO toMenu(Permission permission) {
        MenuVO menu = new MenuVO();
        menu.setCode(permission.getPermCode());
        menu.setName(permission.getPermName());
        menu.setType(permission.getPermType());
        menu.setRoutePath(permission.getRoutePath());
        menu.setIcon(permission.getIcon());
        menu.setSort(permission.getSort());
        return menu;
    }
}