package com.tang.wcg.opsdeck.server.metric;

import com.tang.wcg.opsdeck.server.channel.ExecResult;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;

/**
 * 磁盘指标应忽略 /proc、/sys、/dev 与小于 100MB 的微小挂载点，
 * 否则 1MB 的高占用挂载会被当成「最满磁盘」。
 */
class MetricParserDiskTest {

    @Test
    void ignoresTinyAndPseudoMounts() {
        String stdout = """
                cpu  1 0 1 100 0 0 0 0
                cpu  2 0 2 150 0 0 0 0
                __MEM__
                4096 1024
                __DISK__
                /dev/sda1 102400 40000 62400 40% /
                /dev/sda2 1024 256 768 25% /boot
                /dev/sr0 1 1 1 50% /mnt/cdrom
                efivarfs 0 0 0 0% /sys/firmware/efi/efivars
                __LOAD__
                0.10 0.20 0.30 1/100 123
                """;
        MetricSample sample = MetricParser.parse(new ExecResult(0, stdout, "", false));

        assertNotNull(sample);
        // / 与 /boot 合计：总量 103424MB，已用 40256MB → 38.92%
        assertEquals(0, sample.diskUsage().compareTo(new java.math.BigDecimal("38.92")));
        assertEquals(103424L, sample.diskTotalMb());
        assertEquals(40256L, sample.diskUsedMb());
    }
}
