package com.tang.wcg.opsdeck.common.work;

import java.io.File;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.Locale;

/**
 * 解析平台 jar 所在目录（技术设计 7.3「平台自身的目录」）。
 * <p>
 * 约定：平台运行时产生的文件都放在 jar 所在目录下的 .work 隐藏文件夹里，jar 所在目录保持干净。
 * 必须在 Spring 启动之前调用，因为日志配置也要用到这个路径。
 */
public final class OpsdeckHome {

    /** 平台工作根目录（jar 所在目录），系统属性名 */
    public static final String HOME_PROPERTY = "opsdeck.home";

    /** 隐藏工作目录名 */
    public static final String WORK_DIR_NAME = ".work";

    private OpsdeckHome() {
    }

    /**
     * 以 java -jar opsdeck-web.jar 方式启动时，返回 jar 所在目录；否则返回 null。
     * 从 IDE 或 mvn spring-boot:run 启动时 classpath 不是单个 jar，交给 {@link #current()} 兜底。
     */
    public static String resolveJarDir() {
        String classPath = System.getProperty("java.class.path");
        if (classPath == null || classPath.indexOf(File.pathSeparator) >= 0) {
            return null;
        }
        String lower = classPath.toLowerCase(Locale.ROOT);
        if (!lower.endsWith(".jar")) {
            return null;
        }
        Path jar = Paths.get(classPath).toAbsolutePath().normalize();
        return jar.getParent() == null ? null : jar.getParent().toString();
    }

    /** 当前工作根目录；未设置时返回 null。 */
    public static String current() {
        return System.getProperty(HOME_PROPERTY);
    }

    /** 设置工作根目录。 */
    public static void init() {
        if (current() != null) {
            return;
        }
        String jarDir = resolveJarDir();
        if (jarDir == null) {
            // 开发态：从 IDE 或 mvn spring-boot:run 启动，落到系统临时目录，避免污染工程目录
            String devHome = Paths.get(System.getProperty("java.io.tmpdir"), "opsdeck-dev").toString();
            System.setProperty(HOME_PROPERTY, devHome);
        } else {
            System.setProperty(HOME_PROPERTY, jarDir);
        }
    }
}
