package com.tang.wcg.opsdeck.application.instance;

/**
 * 编辑实例的启动配置（PRD FR-09）。
 * <p>
 * JDK 也允许逐实例切换：取值必须是该服务器上已扫描到的 JDK 路径，由服务层校验。
 */
public record InstanceConfigRequest(
        String jdkPath,
        String startCmd,
        String jvmArgs,
        String progArgs,
        String envJson
) {
}
