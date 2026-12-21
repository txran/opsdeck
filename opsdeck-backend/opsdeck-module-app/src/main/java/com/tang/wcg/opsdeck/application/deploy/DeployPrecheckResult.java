package com.tang.wcg.opsdeck.application.deploy;

import java.util.List;

/**
 * 部署预检结果（技术设计 7.4）。
 * <p>
 * 预检全部通过才能提交；warnings 不阻塞提交，但要在页面上提示。
 *
 * @param jarSize 目标 jar 大小，前端展示磁盘占用参考
 */
public record DeployPrecheckResult(boolean passed, long jarSize, List<ItemResult> items) {

    /**
     * 单个目标的检查结果。
     *
     * @param serverName 服务器名称，便于页面直接显示
     */
    public record ItemResult(String serverId, String serverName, Integer port, boolean ok,
                             List<String> errors, List<String> warnings) {
    }
}
