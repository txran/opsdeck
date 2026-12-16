package com.tang.wcg.omp.web.config;

import lombok.RequiredArgsConstructor;
import org.springframework.session.FindByIndexNameSessionRepository;
import org.springframework.session.Session;
import org.springframework.stereotype.Service;

import java.util.Collection;

/**
 * 用户/角色/部门/环境变更后清理现有会话，避免旧权限继续生效。
 */
@Service
@RequiredArgsConstructor
public class SessionInvalidationService {

    private final FindByIndexNameSessionRepository<? extends Session> sessions;

    public void invalidateUsername(String username) {
        if (username == null || username.isBlank()) {
            return;
        }
        sessions.findByPrincipalName(username).keySet().forEach(sessions::deleteById);
    }

    public void invalidateUsernames(Collection<String> usernames) {
        if (usernames == null) {
            return;
        }
        usernames.forEach(this::invalidateUsername);
    }
}