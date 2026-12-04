package com.tang.wcg.omp.server.manage;

import com.fasterxml.jackson.databind.annotation.JsonSerialize;
import com.fasterxml.jackson.databind.ser.std.ToStringSerializer;
import lombok.Data;
import lombok.EqualsAndHashCode;

import java.time.LocalDateTime;

/**
 * 服务器详情。凭证只返回「是否已设置」，不返回密文或明文。
 */
@Data
@EqualsAndHashCode(callSuper = true)
public class ServerDetailVO extends ServerListVO {

    private Integer sshPort;
    private String sshUser;
    private Boolean hasAuthSecret;
    private Boolean hasKeyPassphrase;
    private String agentId;
    private String agentVersion;
    @JsonSerialize(using = ToStringSerializer.class)
    private Long defaultJdkId;
    private Integer failCount;
    private LocalDateTime lastHeartbeatTime;
    private Integer cpuCores;
    private Long memTotalMb;
    private Long diskTotalMb;
    private String remark;
    private LocalDateTime updateTime;
}
