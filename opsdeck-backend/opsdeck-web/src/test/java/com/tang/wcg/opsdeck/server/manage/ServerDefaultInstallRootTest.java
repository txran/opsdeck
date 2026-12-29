package com.tang.wcg.opsdeck.server.manage;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

/**
 * 默认实例安装目录：服务器登录用户主目录下的 .opsdeck。
 */
class ServerDefaultInstallRootTest {

    @Test
    void usesOpsdeckDirUnderHome() {
        assertEquals("/root/.opsdeck", ServerService.defaultInstallRoot("/root"));
        assertEquals("/home/app/.opsdeck", ServerService.defaultInstallRoot("/home/app/"));
    }

    @Test
    void rejectsMissingOrUnsafeHome() {
        assertNull(ServerService.defaultInstallRoot(null));
        assertNull(ServerService.defaultInstallRoot(""));
        assertNull(ServerService.defaultInstallRoot("relative/home"));
        assertNull(ServerService.defaultInstallRoot("/home/../root"));
        assertNull(ServerService.defaultInstallRoot("~/.opsdeck"));
    }
}
