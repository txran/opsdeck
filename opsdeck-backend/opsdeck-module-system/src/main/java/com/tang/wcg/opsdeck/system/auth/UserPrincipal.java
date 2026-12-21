package com.tang.wcg.opsdeck.system.auth;

import lombok.Getter;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.userdetails.UserDetails;

import java.io.Serial;
import java.io.Serializable;
import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.Set;

/**
 * 登录用户与当前上下文。保存到 Spring Session（Redis），必须可序列化。
 */
@Getter
public class UserPrincipal implements UserDetails, Serializable {

    @Serial
    private static final long serialVersionUID = 1L;

    private final Long userId;
    private final String username;
    private final String displayName;

    /** 当前上下文：部门 + 环境 */
    private final Long departmentId;
    private final Long environmentId;

    /** 当前部门子树（含自身） */
    private final Set<Long> departmentIds;

    private final boolean superAdmin;
    private final boolean mustChangePassword;

    /** 权限码；超级管理员包含全部权限码与 ROLE_SUPER_ADMIN */
    private final Set<String> permissions;

    public UserPrincipal(Long userId, String username, String displayName,
                         Long departmentId, Long environmentId, Set<Long> departmentIds,
                         boolean superAdmin, boolean mustChangePassword, Set<String> permissions) {
        this.userId = userId;
        this.username = username;
        this.displayName = displayName;
        this.departmentId = departmentId;
        this.environmentId = environmentId;
        this.departmentIds = Set.copyOf(departmentIds);
        this.superAdmin = superAdmin;
        this.mustChangePassword = mustChangePassword;
        this.permissions = Set.copyOf(permissions);
    }

    @Override
    public Collection<? extends GrantedAuthority> getAuthorities() {
        Set<GrantedAuthority> authorities = new LinkedHashSet<>();
        for (String permission : permissions) {
            authorities.add(new SimpleGrantedAuthority(permission));
        }
        return authorities;
    }

    @Override
    public String getPassword() {
        return null;
    }

    @Override
    public String getUsername() {
        return username;
    }

    @Override
    public boolean isAccountNonExpired() {
        return true;
    }

    @Override
    public boolean isAccountNonLocked() {
        return true;
    }

    @Override
    public boolean isCredentialsNonExpired() {
        return true;
    }

    @Override
    public boolean isEnabled() {
        return true;
    }
}