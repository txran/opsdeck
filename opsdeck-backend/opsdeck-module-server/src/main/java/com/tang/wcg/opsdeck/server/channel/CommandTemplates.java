package com.tang.wcg.opsdeck.server.channel;

import com.tang.wcg.opsdeck.common.util.PathUtil;

/**
 * SSH 通道的命令模板（技术设计 7.1、7.6、7.8）。
 * <p>
 * 模板本身是固定文本；所有动态值都来自 {@link RemoteCommand}（构造时已过格式白名单），并统一用单引号包裹。
 * 兼容 CentOS 7、麒麟、统信：只用到 sh、coreutils、procps、ss、df、awk、grep、base64。
 */
public final class CommandTemplates {

    private CommandTemplates() {
    }

    public static String render(RemoteCommand command) {
        return switch (command) {
            case RemoteCommand.DirWriteTest cmd -> dirWriteTest(cmd);
            case RemoteCommand.PortCheck cmd -> portCheck(cmd);
            case RemoteCommand.DiskFreeMb cmd -> diskFreeMb(cmd);
            case RemoteCommand.ProcCheck cmd -> procCheck(cmd);
            case RemoteCommand.ProcCheckMulti cmd -> procCheckMulti(cmd);
            case RemoteCommand.JdkScan cmd -> jdkScan(cmd);
            case RemoteCommand.MetricSample ignored -> metricSample();
            case RemoteCommand.SystemInfo ignored -> systemInfo();
            case RemoteCommand.HomeDir ignored -> homeDir();
            case RemoteCommand.DirList cmd -> dirList(cmd);
            case RemoteCommand.DirCreate cmd -> dirCreate(cmd);
            case RemoteCommand.WriteFile cmd -> writeFile(cmd);
            case RemoteCommand.StartInstance cmd -> startInstance(cmd);
            case RemoteCommand.StopInstance cmd -> stopInstance(cmd);
            case RemoteCommand.BackupJar cmd -> backupJar(cmd);
            case RemoteCommand.RestoreJar cmd -> restoreJar(cmd);
            case RemoteCommand.LogTail cmd -> logTail(cmd);
            case RemoteCommand.MoveFile cmd -> moveFile(cmd);
            case RemoteCommand.Md5 cmd -> md5(cmd);
            case RemoteCommand.DeleteFile cmd -> deleteFile(cmd);
        };
    }

    private static String dirWriteTest(RemoteCommand.DirWriteTest cmd) {
        String dir = PathUtil.shellQuote(PathUtil.normalizeDir(cmd.dir()));
        return "mkdir -p " + dir + " && cd " + dir
                + " && touch .opsdeck_write_test && rm -f .opsdeck_write_test && echo OK";
    }

    private static String portCheck(RemoteCommand.PortCheck cmd) {
        // 监听地址形如 0.0.0.0:8080、[::]:8080、127.0.0.1:8080，统一按冒号后的端口匹配
        return "ss -ltn | awk '{print $4}' | grep -qE '[:.]" + cmd.port() + "[[:space:]]*$'"
                + " && echo OCCUPIED || echo FREE";
    }

    /**
     * 剩余空间（MB）。安装目录可能尚未创建，先逐级向上找到存在的目录再 df，避免 df 报错拿不到值。
     */
    private static String diskFreeMb(RemoteCommand.DiskFreeMb cmd) {
        return "d=" + PathUtil.shellQuote(cmd.path()) + "; "
                + "while [ ! -d \"$d\" ] && [ \"$d\" != \"/\" ]; do d=$(dirname \"$d\"); done; "
                + "df -Pm \"$d\" 2>/dev/null | awk 'NR==2 {print $4}'";
    }

    private static String procCheck(RemoteCommand.ProcCheck cmd) {
        String dir = PathUtil.normalizeDir(cmd.installDir());
        return "d=" + PathUtil.shellQuote(dir) + "; " + procCheckSnippet();
    }

    /** 单条进程判断片段：pid 文件存在、进程活着、命令行里含该安装目录 */
    private static String procCheckSnippet() {
        return "pid=$(cat \"$d/.work/app.pid\" 2>/dev/null); "
                + "if [ -n \"$pid\" ] && kill -0 \"$pid\" 2>/dev/null"
                + " && tr '\\0' ' ' < \"/proc/$pid/cmdline\" 2>/dev/null | grep -qF \"$d/\"; "
                + "then echo RUNNING; else echo STOPPED; fi";
    }

    private static String procCheckMulti(RemoteCommand.ProcCheckMulti cmd) {
        StringBuilder sb = new StringBuilder();
        for (String dir : cmd.installDirs()) {
            String normalized = PathUtil.normalizeDir(dir);
            sb.append("d=").append(PathUtil.shellQuote(normalized)).append("; ")
                    .append("pid=$(cat \"$d/.work/app.pid\" 2>/dev/null); ")
                    .append("if [ -n \"$pid\" ] && kill -0 \"$pid\" 2>/dev/null")
                    .append(" && tr '\\0' ' ' < \"/proc/$pid/cmdline\" 2>/dev/null | grep -qF \"$d/\"; ")
                    .append("then echo \"$d|RUNNING\"; else echo \"$d|STOPPED\"; fi; ");
        }
        return sb.toString();
    }

    /**
     * 低优先级全盘遍历，排除伪文件系统与网络挂载点；结果增量输出，超时中断时已找到的不丢。
     * <p>
     * 输出格式为「真实路径|版本首行」，与 Agent 模式保持一致，平台侧只解析一种格式。
     * 限制最多 30 个候选：逐个执行 java -version 有成本，而服务器上正常不会装这么多 JDK。
     */
    private static String jdkScan(RemoteCommand.JdkScan cmd) {
        return "nice -n 19 find / \\( -fstype proc -o -fstype sysfs -o -fstype devtmpfs -o -fstype devpts"
                + " -o -fstype tmpfs -o -fstype nfs -o -fstype cifs \\) -prune"
                + " -o \\( -type f -o -type l \\) -name java -path '*/bin/java' -print 2>/dev/null"
                + " | head -30"
                + " | while IFS= read -r p; do"
                + " rp=$(readlink -f \"$p\" 2>/dev/null || echo \"$p\");"
                + " ver=$(\"$rp\" -version 2>&1 | head -1);"
                + " echo \"$rp|$ver\";"
                + " done";
    }

    private static String metricSample() {
        return "head -1 /proc/stat; sleep 1; head -1 /proc/stat; echo __MEM__;"
                + " free -m | awk 'NR==2 {print $2, $3}'; echo __DISK__; df -Pm -x tmpfs -x devtmpfs -x squashfs -x efivarfs;"
                + " echo __LOAD__; cat /proc/loadavg";
    }

    /** 主机信息：优先 /etc/os-release 的 PRETTY_NAME，取不到退回 uname -sr */
    private static String systemInfo() {
        return "arch=$(uname -m 2>/dev/null); "
                + "os=$([ -r /etc/os-release ] && (. /etc/os-release 2>/dev/null; echo \"$PRETTY_NAME\")); "
                + "[ -n \"$os\" ] || os=$(uname -sr 2>/dev/null); "
                + "cores=$(nproc 2>/dev/null || grep -c '^processor' /proc/cpuinfo 2>/dev/null); "
                + "printf '%s|%s|%s\\n' \"$arch\" \"$os\" \"$cores\"";
    }

    /** 登录用户主目录：优先 $HOME，取不到按用户名从 passwd 查 */
    private static String homeDir() {
        return "h=${HOME:-$(getent passwd \"$(id -un)\" 2>/dev/null | cut -d: -f6)}; printf '%s\\n' \"$h\"";
    }

    private static String dirList(RemoteCommand.DirList cmd) {
        String dir = PathUtil.shellQuote(PathUtil.normalizeDir(cmd.path()));
        return "cd " + dir + " && ls -1A | while IFS= read -r n; do "
                + "if [ -d \"$n\" ]; then printf 'D\\t%s\\n' \"$n\"; else printf 'F\\t%s\\n' \"$n\"; fi; done";
    }

    private static String dirCreate(RemoteCommand.DirCreate cmd) {
        String dir = PathUtil.shellQuote(PathUtil.normalizeDir(cmd.path()));
        return "mkdir " + dir + " && echo OK";
    }

    private static String writeFile(RemoteCommand.WriteFile cmd) {
        String path = PathUtil.shellQuote(cmd.path());
        String chmod = cmd.executable() ? " && chmod 750 " + path : "";
        return "mkdir -p \"$(dirname " + path + ")\" && printf '%s' "
                + PathUtil.shellQuote(cmd.contentBase64()) + " | base64 -d > " + path
                + chmod + " && echo OK";
    }

    private static String startInstance(RemoteCommand.StartInstance cmd) {
        String dir = PathUtil.shellQuote(PathUtil.normalizeDir(cmd.installDir()));
        return "d=" + dir + "; cd \"$d\" && sh .work/start.sh; sleep 1; cat \"$d/.work/app.pid\" 2>/dev/null";
    }

    private static String stopInstance(RemoteCommand.StopInstance cmd) {
        String dir = PathUtil.shellQuote(PathUtil.normalizeDir(cmd.installDir()));
        int grace = cmd.graceSec();
        return "d=" + dir + "; pid=$(cat \"$d/.work/app.pid\" 2>/dev/null); "
                + "if [ -z \"$pid\" ] || ! kill -0 \"$pid\" 2>/dev/null; then echo STOPPED; "
                + "else kill \"$pid\" 2>/dev/null; i=0; "
                + "while [ $i -lt " + grace + " ] && kill -0 \"$pid\" 2>/dev/null; do sleep 1; i=$((i+1)); done; "
                + "if kill -0 \"$pid\" 2>/dev/null; then kill -9 \"$pid\" 2>/dev/null; echo FORCED; "
                + "else echo STOPPED; fi; fi; rm -f \"$d/.work/app.pid\"";
    }

    private static String backupJar(RemoteCommand.BackupJar cmd) {
        String dir = PathUtil.shellQuote(PathUtil.normalizeDir(cmd.installDir()));
        return "d=" + dir + "; if [ -f \"$d/app.jar\" ]; then mkdir -p \"$d/.work/backup\""
                + " && cp -f \"$d/app.jar\" \"$d/.work/backup/app.jar\" && echo OK; else echo SKIP; fi";
    }

    private static String restoreJar(RemoteCommand.RestoreJar cmd) {
        String dir = PathUtil.shellQuote(PathUtil.normalizeDir(cmd.installDir()));
        return "d=" + dir + "; if [ -f \"$d/.work/backup/app.jar\" ]; then"
                + " cp -f \"$d/.work/backup/app.jar\" \"$d/app.jar\" && echo OK; else echo MISSING; fi";
    }

    private static String logTail(RemoteCommand.LogTail cmd) {
        return "tail -n " + cmd.lines() + " " + PathUtil.shellQuote(
                PathUtil.normalizeDir(cmd.installDir()) + "/.work/logs/stdout.log") + " 2>/dev/null";
    }

    private static String moveFile(RemoteCommand.MoveFile cmd) {
        String from = PathUtil.shellQuote(cmd.from());
        String to = PathUtil.shellQuote(cmd.to());
        return "mkdir -p \"$(dirname " + to + ")\" && mv -f " + from + " " + to + " && echo OK";
    }

    private static String md5(RemoteCommand.Md5 cmd) {
        return "md5sum " + PathUtil.shellQuote(cmd.path()) + " 2>/dev/null | awk '{print $1}'";
    }

    private static String deleteFile(RemoteCommand.DeleteFile cmd) {
        return "rm -f " + PathUtil.shellQuote(cmd.path()) + " && echo OK";
    }
}
