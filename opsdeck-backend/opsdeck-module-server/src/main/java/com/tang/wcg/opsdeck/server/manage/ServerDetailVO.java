package com.tang.wcg.opsdeck.server.manage;

import lombok.Data;
import lombok.EqualsAndHashCode;

import java.time.LocalDateTime;

/**
 * 服务器详情。凭证只返回「是否已设置」，不返回密文或明文。
 */
@Data
@EqualsAndHashCode(callSuper = true)
public class ServerDetailVO extends ServerListVO {

    private String sshUser;
    private Boolean hasAuthSecret;
    private Boolean hasKeyPassphrase;
    private String agentId;
    private Integer failCount;
    private LocalDateTime lastHeartbeatTime;
    private Integer cpuCores;
    private String jdk8Home;
    private String jdk11Home;
    private String jdk17Home;
    private String jdk21Home;
    private Boolean hasRepoRoot;
    private LocalDateTime updateTime;
}
