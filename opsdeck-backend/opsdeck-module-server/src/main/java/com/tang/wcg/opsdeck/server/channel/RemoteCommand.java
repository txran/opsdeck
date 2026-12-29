package com.tang.wcg.opsdeck.server.channel;

import com.tang.wcg.opsdeck.common.exception.BizException;
import com.tang.wcg.opsdeck.common.util.PathUtil;

import java.util.List;

/**
 * 远程命令：上层只传「命令类型 + 参数」，不传任意命令串（ADR-003）。
 * <p>
 * SSH 通道用 {@link CommandTemplates} 把它渲染成 shell 命令；Agent 通道把类型与参数序列化后交给白名单内的任务处理器。
 * 动态值在构造时即校验格式，不合法直接抛参数错误。
 */
public sealed interface RemoteCommand {

    /** 创建目录（不存在则逐级创建）并测试可写，输出 OK 表示成功 */
    record DirWriteTest(String dir) implements RemoteCommand {
        public DirWriteTest {
            if (!PathUtil.isSafeAbsolutePath(dir)) {
                throw BizException.paramError("目录必须是安全的绝对路径：" + dir);
            }
        }
    }

    /** 端口是否被监听，输出 OCCUPIED 或 FREE */
    record PortCheck(int port) implements RemoteCommand {
        public PortCheck {
            if (port < 1 || port > 65535) {
                throw BizException.paramError("端口必须在 1 到 65535 之间：" + port);
            }
        }
    }

    /** 路径所在文件系统的剩余空间（MB） */
    record DiskFreeMb(String path) implements RemoteCommand {
        public DiskFreeMb {
            if (!PathUtil.isSafeAbsolutePath(path)) {
                throw BizException.paramError("路径必须是安全的绝对路径：" + path);
            }
        }
    }

    /** 实例进程是否存活，输出 RUNNING 或 STOPPED。同时核对命令行包含安装目录，防止进程号被复用（T-02） */
    record ProcCheck(String installDir) implements RemoteCommand {
        public ProcCheck {
            if (!PathUtil.isSafeAbsolutePath(installDir)) {
                throw BizException.paramError("安装目录必须是安全的绝对路径：" + installDir);
            }
        }
    }

    /**
     * 一次检查一台服务器上多个实例的进程，输出每行「安装目录|RUNNING」或「安装目录|STOPPED」。
     * 状态巡检用它，避免每台服务器上跑 N 条命令（技术设计 7.7）。
     */
    record ProcCheckMulti(List<String> installDirs) implements RemoteCommand {
        public ProcCheckMulti {
            if (installDirs == null || installDirs.isEmpty()) {
                throw BizException.paramError("批量检查的安装目录不能为空");
            }
            if (installDirs.size() > 500) {
                throw BizException.paramError("单次批量检查的实例数不能超过 500");
            }
            for (String dir : installDirs) {
                if (!PathUtil.isSafeAbsolutePath(dir)) {
                    throw BizException.paramError("安装目录必须是安全的绝对路径：" + dir);
                }
            }
        }
    }

    /** JDK 扫描（PRD FR-04）。timeoutSec 是服务器侧的整体超时，平台侧另有上限 */
    record JdkScan(long timeoutSec) implements RemoteCommand {
        public JdkScan {
            if (timeoutSec < 1 || timeoutSec > 600) {
                throw BizException.paramError("扫描超时必须在 1 到 600 秒之间：" + timeoutSec);
            }
        }
    }

    /** 指标采样：CPU 间隔 1 秒两次采样，外加内存、磁盘、负载（技术设计 7.6） */
    record MetricSample() implements RemoteCommand {
    }

    /** 主机信息：架构、操作系统名称、CPU 核数；输出一行 `arch|os|cores` */
    record SystemInfo() implements RemoteCommand {
    }

    /** 当前登录用户的主目录（~ 的真实绝对路径），输出一行路径 */
    record HomeDir() implements RemoteCommand {
    }

    /** 列出目录下的直接子项，每行 `D\t名称` 或 `F\t名称` */
    record DirList(String path) implements RemoteCommand {
        public DirList {
            if (!PathUtil.isSafeAbsolutePath(path)) {
                throw BizException.paramError("目录必须是安全的绝对路径：" + path);
            }
        }
    }

    /** 新建单层文件夹，父目录必须已存在，输出 OK */
    record DirCreate(String path) implements RemoteCommand {
        public DirCreate {
            if (!PathUtil.isSafeAbsolutePath(path)) {
                throw BizException.paramError("目录必须是安全的绝对路径：" + path);
            }
        }
    }

    /**
     * 写入文本文件（启动脚本、环境变量脚本）。内容用 Base64 传输，避免引号、换行在不同 shell 下的转义问题。
     *
     * @param executable 是否加执行权限
     */
    record WriteFile(String path, String contentBase64, boolean executable) implements RemoteCommand {
        public WriteFile {
            if (!PathUtil.isSafeAbsolutePath(path)) {
                throw BizException.paramError("文件路径必须是安全的绝对路径：" + path);
            }
        }
    }

    /** 执行 .work/start.sh 并读回进程号，输出 pid */
    record StartInstance(String installDir) implements RemoteCommand {
        public StartInstance {
            if (!PathUtil.isSafeAbsolutePath(installDir)) {
                throw BizException.paramError("安装目录必须是安全的绝对路径：" + installDir);
            }
        }
    }

    /**
     * 优雅停机：先发终止信号，等待 graceSec 秒，超时强制结束。
     * 输出 STOPPED 或 FORCED（后者表示已强制结束，结果里要提示用户）。
     */
    record StopInstance(String installDir, int graceSec) implements RemoteCommand {
        public StopInstance {
            if (!PathUtil.isSafeAbsolutePath(installDir)) {
                throw BizException.paramError("安装目录必须是安全的绝对路径：" + installDir);
            }
            if (graceSec < 1 || graceSec > 300) {
                throw BizException.paramError("停机等待时间必须在 1 到 300 秒之间：" + graceSec);
            }
        }
    }

    /** 备份当前 app.jar 到 .work/backup，输出 OK；没有可备份的文件时输出 SKIP */
    record BackupJar(String installDir) implements RemoteCommand {
        public BackupJar {
            if (!PathUtil.isSafeAbsolutePath(installDir)) {
                throw BizException.paramError("安装目录必须是安全的绝对路径：" + installDir);
            }
        }
    }

    /** 用 .work/backup/app.jar 恢复，输出 OK；备份不存在时输出 MISSING */
    record RestoreJar(String installDir) implements RemoteCommand {
        public RestoreJar {
            if (!PathUtil.isSafeAbsolutePath(installDir)) {
                throw BizException.paramError("安装目录必须是安全的绝对路径：" + installDir);
            }
        }
    }

    /** 读取日志尾部若干行 */
    record LogTail(String installDir, int lines) implements RemoteCommand {
        public LogTail {
            if (!PathUtil.isSafeAbsolutePath(installDir)) {
                throw BizException.paramError("安装目录必须是安全的绝对路径：" + installDir);
            }
            if (lines < 1 || lines > 5000) {
                throw BizException.paramError("行数必须在 1 到 5000 之间：" + lines);
            }
        }
    }

    /** 移动或重命名文件，用于「传完再替换」，避免传输中断把正在用的 jar 写坏 */
    record MoveFile(String from, String to) implements RemoteCommand {
        public MoveFile {
            if (!PathUtil.isSafeAbsolutePath(from) || !PathUtil.isSafeAbsolutePath(to)) {
                throw BizException.paramError("文件路径必须是安全的绝对路径");
            }
        }
    }

    /** 计算文件 MD5，传输后校验（技术设计 7.4 TransferStep） */
    record Md5(String path) implements RemoteCommand {
        public Md5 {
            if (!PathUtil.isSafeAbsolutePath(path)) {
                throw BizException.paramError("文件路径必须是安全的绝对路径：" + path);
            }
        }
    }

    /** 删除文件（版本库「清理文件」；只在 SSH 通道使用，Agent 白名单没有删除类型） */
    record DeleteFile(String path) implements RemoteCommand {
        public DeleteFile {
            if (!PathUtil.isSafeAbsolutePath(path)) {
                throw BizException.paramError("文件路径必须是安全的绝对路径：" + path);
            }
        }
    }
}
