package com.tang.wcg.opsdeck.system.dept;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.tang.wcg.opsdeck.common.exception.BizException;
import com.tang.wcg.opsdeck.system.EnabledStatus;
import com.tang.wcg.opsdeck.system.SystemErrorCode;
import com.tang.wcg.opsdeck.system.env.Environment;
import com.tang.wcg.opsdeck.system.env.EnvironmentMapper;
import com.tang.wcg.opsdeck.system.scope.UserScope;
import com.tang.wcg.opsdeck.system.scope.UserScopeMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 部门管理。部门树、父部门覆盖子树、创建部门自动生成 dev 环境。
 */
@Service
@RequiredArgsConstructor
public class DepartmentService {

    private final DepartmentMapper deptMapper;
    private final EnvironmentMapper envMapper;
    private final UserScopeMapper userScopeMapper;
    private final List<DepartmentReferenceChecker> referenceCheckers;

    @Transactional
    public Long create(DeptCreateRequest request) {
        String code = request.deptCode().trim();
        String name = request.deptName().trim();
        if (exists(deptMapper.selectCount(Wrappers.<Department>lambdaQuery()
                .eq(Department::getDeptCode, code)))) {
            throw new BizException(SystemErrorCode.DEPT_CODE_EXISTS);
        }
        if (exists(deptMapper.selectCount(Wrappers.<Department>lambdaQuery()
                .eq(Department::getDeptName, name)))) {
            throw BizException.paramError("部门名称已存在");
        }
        if (request.parentId() != null) {
            getByIdOrThrow(request.parentId());
        }

        Department dept = new Department();
        dept.setParentId(request.parentId());
        dept.setDeptCode(code);
        dept.setDeptName(name);
        dept.setSort(request.sort() == null ? 0 : request.sort());
        dept.setStatus(EnabledStatus.ENABLED);
        deptMapper.insert(dept);

        Environment dev = new Environment();
        dev.setDepartmentId(dept.getId());
        dev.setEnvCode("dev");
        dev.setEnvName("dev");
        dev.setSort(0);
        dev.setStatus(EnabledStatus.ENABLED);
        envMapper.insert(dev);
        return dept.getId();
    }

    public void update(DeptUpdateRequest request) {
        Department dept = getByIdOrThrow(request.id());
        String name = request.deptName().trim();
        Long duplicated = deptMapper.selectCount(Wrappers.<Department>lambdaQuery()
                .eq(Department::getDeptName, name)
                .ne(Department::getId, request.id()));
        if (exists(duplicated)) {
            throw BizException.paramError("部门名称已存在");
        }
        dept.setDeptName(name);
        dept.setSort(request.sort() == null ? 0 : request.sort());
        deptMapper.updateById(dept);
    }

    @Transactional
    public void delete(Long id) {
        Department dept = getByIdOrThrow(id);
        if (dept.getParentId() == null) {
            throw BizException.paramError("顶级部门不能删除");
        }
        if (exists(deptMapper.selectCount(Wrappers.<Department>lambdaQuery()
                .eq(Department::getParentId, id)))) {
            throw new BizException(SystemErrorCode.DEPT_HAS_REFERENCES);
        }
        if (exists(envMapper.selectCount(Wrappers.<Environment>lambdaQuery()
                .eq(Environment::getDepartmentId, id)))) {
            throw new BizException(SystemErrorCode.DEPT_HAS_REFERENCES);
        }
        if (exists(userScopeMapper.selectCount(Wrappers.<UserScope>lambdaQuery()
                .eq(UserScope::getDepartmentId, id)))) {
            throw new BizException(SystemErrorCode.DEPT_HAS_REFERENCES);
        }
        for (DepartmentReferenceChecker checker : referenceCheckers) {
            if (checker.hasDepartmentReferences(id)) {
                throw new BizException(SystemErrorCode.DEPT_HAS_REFERENCES);
            }
        }
        deptMapper.deleteById(id);
    }

    public void setStatus(Long id, boolean enabled) {
        Department dept = getByIdOrThrow(id);
        if (dept.getParentId() == null && !enabled) {
            throw BizException.paramError("顶级部门不能禁用");
        }
        dept.setStatus(enabled ? EnabledStatus.ENABLED : EnabledStatus.DISABLED);
        deptMapper.updateById(dept);
    }

    public Department getByIdOrThrow(Long id) {
        Department dept = id == null ? null : deptMapper.selectById(id);
        if (dept == null) {
            throw BizException.paramError("部门不存在");
        }
        return dept;
    }

    public List<Department> listAll() {
        return deptMapper.selectList(Wrappers.<Department>lambdaQuery()
                .orderByAsc(Department::getSort)
                .orderByAsc(Department::getId));
    }

    public List<DeptVO> tree() {
        List<Department> all = listAll();
        Map<Long, DeptVO> nodes = new HashMap<>();
        for (Department dept : all) {
            nodes.put(dept.getId(), toVO(dept));
        }
        List<DeptVO> roots = new ArrayList<>();
        for (Department dept : all) {
            DeptVO node = nodes.get(dept.getId());
            if (dept.getParentId() == null) {
                roots.add(node);
            } else {
                DeptVO parent = nodes.get(dept.getParentId());
                if (parent != null) {
                    parent.getChildren().add(node);
                }
            }
        }
        return roots;
    }

    private DeptVO toVO(Department dept) {
        DeptVO vo = new DeptVO();
        vo.setId(dept.getId());
        vo.setParentId(dept.getParentId());
        vo.setDeptCode(dept.getDeptCode());
        vo.setDeptName(dept.getDeptName());
        vo.setSort(dept.getSort());
        vo.setStatus(dept.getStatus());
        return vo;
    }

    /** 当前部门及其所有后代 ID */
    public Set<Long> subtreeIds(Long departmentId) {
        if (departmentId == null) {
            return Set.of();
        }
        List<Department> all = listAll();
        Map<Long, List<Long>> children = new HashMap<>();
        for (Department dept : all) {
            children.computeIfAbsent(dept.getParentId(), key -> new ArrayList<>()).add(dept.getId());
        }
        Set<Long> result = new HashSet<>();
        ArrayDeque<Long> queue = new ArrayDeque<>();
        queue.add(departmentId);
        while (!queue.isEmpty()) {
            Long current = queue.poll();
            if (!result.add(current)) {
                continue;
            }
            queue.addAll(children.getOrDefault(current, List.of()));
        }
        return result;
    }

    private boolean exists(Long count) {
        return count != null && count > 0;
    }
}