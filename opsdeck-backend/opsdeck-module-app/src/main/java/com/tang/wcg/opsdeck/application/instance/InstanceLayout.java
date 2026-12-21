package com.tang.wcg.opsdeck.application.instance;

import com.tang.wcg.opsdeck.application.app.App;
import com.tang.wcg.opsdeck.application.AppErrorCode;
import com.tang.wcg.opsdeck.common.exception.BizException;
import com.tang.wcg.opsdeck.common.util.PathUtil;
import com.tang.wcg.opsdeck.server.manage.Server;

/**
 * 实例在服务器上的目录布局（技术设计 7.3、ADR-013）。
 * <pre>
 * {服务器 install_root}/{服务编码}/{端口}/      ← jar 所在目录，只放 app.jar
 * └── .work/                                    ← 平台创建，所有生成文件都放这里
 *     ├── start.sh  env.sh  app.pid
 *     ├── backup/app.jar
 *     ├── logs/stdout.log
 *     └── tmp/
 * </pre>
 */
public final class InstanceLayout {

    private InstanceLayout() {
    }

    /** 完整安装目录；服务器未配置安装目录时直接拒绝（EX-22） */
    public static String installDir(Server server, App app, int port) {
        if (!server.hasInstallRoot()) {
            throw new BizException(AppErrorCode.INSTANCE_NOT_FOUND,
                    com.tang.wcg.opsdeck.server.manage.ServerErrorCode.INSTALL_ROOT_MISSING.format(server.getServerName()));
        }
        return PathUtil.normalizeDir(server.getInstallRoot()) + "/" + app.getServiceCode() + "/" + port;
    }

    public static String workDir(String installDir) {
        return installDir + "/.work";
    }

    public static String jarFile(String installDir) {
        return installDir + "/app.jar";
    }

    public static String startScript(String installDir) {
        return workDir(installDir) + "/start.sh";
    }

    public static String envScript(String installDir) {
        return workDir(installDir) + "/env.sh";
    }

    public static String pidFile(String installDir) {
        return workDir(installDir) + "/app.pid";
    }

    public static String logFile(String installDir) {
        return workDir(installDir) + "/logs/stdout.log";
    }

    public static String backupJar(String installDir) {
        return workDir(installDir) + "/backup/app.jar";
    }

    public static String tmpJar(String installDir) {
        return workDir(installDir) + "/tmp/app.jar.new";
    }
}
