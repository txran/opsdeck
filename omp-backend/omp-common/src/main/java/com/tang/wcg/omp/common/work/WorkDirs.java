package com.tang.wcg.omp.common.work;

import jakarta.annotation.PostConstruct;
import lombok.Getter;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;

/**
 * 平台自身的目录约定（技术设计 7.3，ADR-013 之后「.work 两处都建」已确认）：
 * <pre>
 * {平台 jar 所在目录}/
 * ├── omp-boot.jar
 * └── .work/
 *     ├── storage/apps/{服务编码}/{版本号}/app.jar    上传的 jar 制品
 *     ├── agent/omp-agent-{版本}-linux-{x64|arm64}.tar.gz
 *     ├── ssh/known_hosts                          服务器主机密钥记录
 *     ├── logs/                                    平台日志
 *     └── tmp/                                     临时文件
 * </pre>
 * 启动时创建这些目录并检查可写，不可写则拒绝启动并给出明确提示（技术设计 T-10）。
 */
@Slf4j
@Getter
@Component
public class WorkDirs {

    private final Path homeDir;
    private final Path workDir;
    private final Path storageDir;
    private final Path appsDir;
    private final Path agentDir;
    private final Path sshDir;
    private final Path logDir;
    private final Path tmpDir;

    public WorkDirs() {
        String home = OmpHome.current();
        if (home == null || home.isBlank()) {
            throw new IllegalStateException("未设置系统属性 " + OmpHome.HOME_PROPERTY
                    + "，请在启动类的 main 方法里先调用 OmpHome.init()");
        }
        this.homeDir = Paths.get(home).toAbsolutePath().normalize();
        this.workDir = homeDir.resolve(OmpHome.WORK_DIR_NAME);
        this.storageDir = workDir.resolve("storage");
        this.appsDir = storageDir.resolve("apps");
        this.agentDir = workDir.resolve("agent");
        this.sshDir = workDir.resolve("ssh");
        this.logDir = workDir.resolve("logs");
        this.tmpDir = workDir.resolve("tmp");
    }

    @PostConstruct
    void init() {
        for (Path dir : new Path[]{workDir, appsDir, agentDir, sshDir, logDir, tmpDir}) {
            try {
                Files.createDirectories(dir);
            } catch (IOException e) {
                throw new UncheckedIOException("无法创建工作目录 " + dir + "：" + e.getMessage(), e);
            }
        }
        checkWritable(workDir);
        checkWritable(tmpDir);
        log.info("OMP 工作目录：{}", workDir);
    }

    private static void checkWritable(Path dir) {
        Path probe = null;
        try {
            probe = Files.createTempFile(dir, ".write-check-", ".tmp");
        } catch (IOException e) {
            throw new IllegalStateException("工作目录不可写：" + dir
                    + "。请确认运行平台的系统用户对该目录有写权限（技术设计 T-10）。", e);
        } finally {
            if (probe != null) {
                try {
                    Files.deleteIfExists(probe);
                } catch (IOException ignored) {
                    // 探测文件删除失败不影响启动
                }
            }
        }
    }

    /** 服务器主机密钥记录文件 */
    public Path knownHostsFile() {
        return sshDir.resolve("known_hosts");
    }
}
