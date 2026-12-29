package com.tang.wcg.opsdeck.server.manage;

import lombok.Data;

/**
 * 浏览服务器主目录 / 新建文件夹（服务器表单选择实例安装目录）。
 * <p>
 * 二选一：serverId（已保存服务器，Agent 或编辑时复用保存的凭证）或 SSH 连接信息（表单刚测试通过的凭证）。
 * path 对 browseDir 是待浏览目录，对 createDir 是父目录；为空时默认主目录。
 */
@Data
public class ServerDirRequest {

    private Long serverId;

    private String hostIp;
    private Integer accessPort;
    private String sshUser;
    private AccessType accessType;
    private String authSecret;
    private String keyPassphrase;

    private String path;
    private String name;
}
