package com.tang.wcg.opsdeck.server.channel;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

class HostMetaTest {

    @Test
    void parses_ssh_system_info_line() {
        HostMeta meta = HostMeta.parse(new ExecResult(0, "x86_64|CentOS Linux 7 (Core)|8\n", "", false));

        assertEquals("x86_64", meta.cpuArch());
        assertEquals("CentOS Linux 7 (Core)", meta.osName());
        assertEquals(8, meta.cpuCores());
    }

    @Test
    void normalizes_arch_aliases() {
        assertEquals("aarch64", HostMeta.parse(new ExecResult(0, "arm64|Kylin|4\n", "", false)).cpuArch());
    }

    @Test
    void returns_null_on_failure_or_bad_output() {
        assertNull(HostMeta.parse(new ExecResult(1, "", "err", false)));
        assertNull(HostMeta.parse(new ExecResult(0, "garbage", "", false)));
    }
}
