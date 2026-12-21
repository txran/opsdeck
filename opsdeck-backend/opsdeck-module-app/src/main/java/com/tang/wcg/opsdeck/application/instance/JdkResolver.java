package com.tang.wcg.opsdeck.application.instance;

import com.tang.wcg.opsdeck.application.AppErrorCode;
import com.tang.wcg.opsdeck.common.exception.BizException;
import com.tang.wcg.opsdeck.common.util.PathUtil;
import com.tang.wcg.opsdeck.server.manage.Server;
import org.springframework.stereotype.Component;

/**
 * 解析实例实际使用的 JDK（PRD FR-04、EX-20、EX-21）。
 * <p>
 * 优先用实例自己的选择，其次用服务器的默认 JDK；两者都没有就拒绝。
 * 选择的路径必须是该服务器四列之一，避免填了任意路径后被拼进启动命令。
 * 实例与服务器上都统一存 JAVA_HOME；传入 .../bin/java 时先剥成 JAVA_HOME。
 */
@Component
public class JdkResolver {

    public String resolve(Server server, String preferredJdkHome) {
        String preferred = PathUtil.javaHome(preferredJdkHome);
        if (!preferred.isBlank()) {
            for (int major : new int[]{8, 11, 17, 21}) {
                if (preferred.equals(server.jdkHome(major))) {
                    return preferred;
                }
            }
            throw BizException.paramError("该 JDK 路径未在服务器上扫描到：" + preferred
                    + "，请重新扫描后再选");
        }
        String defaultHome = server.defaultJdkHome();
        if (defaultHome != null && !defaultHome.isBlank()) {
            return defaultHome;
        }
        throw new BizException(AppErrorCode.DEFAULT_JDK_MISSING,
                AppErrorCode.DEFAULT_JDK_MISSING.format(server.getServerName()));
    }
}
